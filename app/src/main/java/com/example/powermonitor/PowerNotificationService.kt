package com.example.powermonitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * แสดงกระแส/แรงดัน/อุณหภูมิในแถบแจ้งเตือนแบบถาวร (คล้ายแอป Ampere)
 * อัปเดตทุก 1 วินาที มีปุ่มรีเซ็ต min/max และปุ่มปิด
 */
class PowerNotificationService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private val prefs by lazy { getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE) }

    @Volatile private var minMa: Float? = null
    @Volatile private var maxMa: Float? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID, "Power Monitor", NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "แสดงกระแส แรงดัน และอุณหภูมิแบตเตอรี่แบบเรียลไทม์"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                prefs.edit().putBoolean(Prefs.KEY_NOTIF, false).apply()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESET -> {
                minMa = null
                maxMa = null
            }
            else -> {
                // ระบบสั่งรีสตาร์ท service (intent เป็น null) แต่ผู้ใช้ปิดฟีเจอร์ไว้แล้ว
                if (intent == null && !prefs.getBoolean(Prefs.KEY_NOTIF, false)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        val first = readNow()
        updateMinMax(first)
        val notification = buildNotification(first)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        startLoopIfNeeded()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startLoopIfNeeded() {
        if (loopJob?.isActive == true) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        loopJob = scope.launch {
            while (isActive) {
                delay(1000)
                val r = readNow()
                updateMinMax(r)
                nm.notify(NOTIF_ID, buildNotification(r))
            }
        }
    }

    private fun readNow(): BatteryReading = readBattery(
        this,
        prefs.getBoolean(Prefs.KEY_UNIT_MA, false),
        prefs.getBoolean(Prefs.KEY_INVERT, false)
    )

    private fun updateMinMax(r: BatteryReading) {
        val v = r.signedMA ?: return
        minMa = minMa?.let { minOf(it, v) } ?: v
        maxMa = maxMa?.let { maxOf(it, v) } ?: v
    }

    private fun num(v: Float?, digits: Int): String =
        v?.let { String.format(Locale.US, "%,.${digits}f", it) } ?: "----"

    private fun buildNotification(r: BatteryReading): Notification {
        val title = "${r.status} • ${num(r.signedMA, 0)} mA"
        val line1 = "min: ${num(minMa, 0)}  max: ${num(maxMa, 0)}  Volt.: ${num(r.voltageV, 2)} V"
        val line2 = "Temp.: ${num(r.temperatureC, 1)} °C  •  ${r.level?.let { "$it%" } ?: "--"}  •  ${num(r.powerW, 1)} W"

        val openApp = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val resetPi = PendingIntent.getService(
            this, 2, Intent(this, PowerNotificationService::class.java).setAction(ACTION_RESET),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this, 3, Intent(this, PowerNotificationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_power)
            .setContentTitle(title)
            .setContentText(line1)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$line1\n$line2"))
            .setContentIntent(openApp)
            .addAction(0, "รีเซ็ต min/max", resetPi)
            .addAction(0, "ปิด", stopPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "power_monitor_live"
        private const val NOTIF_ID = 1001
        private const val ACTION_START = "com.example.powermonitor.START"
        private const val ACTION_STOP = "com.example.powermonitor.STOP"
        private const val ACTION_RESET = "com.example.powermonitor.RESET"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PowerNotificationService::class.java).setAction(ACTION_START)
                )
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PowerNotificationService::class.java))
        }
    }
}
