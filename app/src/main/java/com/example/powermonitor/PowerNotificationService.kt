package com.example.powermonitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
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

    private var tick = 0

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
        // ล้างของเก่าจากเวอร์ชันที่เคยใช้แจ้งเตือนอันที่สอง (ทำให้ระบบรวมกองแล้วไอคอนเพี้ยน)
        nm.cancel(NOTIF_ID_2)
        nm.deleteNotificationChannel(CHANNEL_ID_2)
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
                if (++tick % 2 == 0) PowerWidgetProvider.updateAll(applicationContext, r)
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

    private var cacheKey: String? = null
    private var cacheIcon: IconCompat? = null

    private fun primaryItem(): StatusItem =
        StatusItem.fromName(prefs.getString(Prefs.KEY_STATUS_ITEM, null))

    private fun secondItem(): StatusItem? {
        val second = StatusItem.fromNameOrNull(prefs.getString(Prefs.KEY_STATUS_ITEM2, null))
        return if (second == primaryItem()) null else second
    }

    private fun numericEnabled(): Boolean = prefs.getBoolean(Prefs.KEY_NUMERIC_ICON, true)

    private val boltIcon: IconCompat by lazy {
        IconCompat.createWithResource(this, R.drawable.ic_stat_power)
    }

    private fun f(v: Float?, d: Int): String =
        v?.let { String.format(Locale.US, "%.${d}f", it) } ?: "--"

    /** ตัวเลขล้วน ไม่มีหน่วย */
    private fun shortValue(r: BatteryReading, item: StatusItem): String = when (item) {
        StatusItem.CURRENT_MA -> f(r.currentMA, 0)
        StatusItem.CURRENT_A -> f(r.currentA, 2)
        StatusItem.TEMPERATURE -> f(r.temperatureC, 1)
        StatusItem.VOLTAGE -> f(r.voltageV, 2)
        StatusItem.POWER -> f(r.powerW, 1)
        StatusItem.LEVEL -> r.level?.toString() ?: "--"
    }

    private fun unitOf(r: BatteryReading, item: StatusItem): String {
        val sign = r.signedMA?.let { if (it > 0f) "+" else if (it < 0f) "-" else "" } ?: ""
        return when (item) {
            StatusItem.CURRENT_MA -> "mA$sign"
            StatusItem.CURRENT_A -> "A$sign"
            StatusItem.TEMPERATURE -> "°C"
            StatusItem.VOLTAGE -> "V"
            StatusItem.POWER -> "W"
            StatusItem.LEVEL -> "%"
        }
    }

    /**
     * ไอคอนแถบสถานะ (ดวงเดียวเท่านั้น — แจ้งเตือนหลายอันจากแอปเดียวกันจะถูกรวมกองและไอคอนเพี้ยน)
     * - ไม่เลือกค่าที่ 2: บรรทัดบน = ค่า, บรรทัดล่าง = หน่วย
     * - เลือกค่าที่ 2: บรรทัดบน = ค่าที่ 1, บรรทัดล่าง = ค่าที่ 2 (ตัวเลขล้วน)
     */
    @Synchronized
    private fun statusIcon(r: BatteryReading): IconCompat {
        if (!numericEnabled()) return boltIcon
        val first = primaryItem()
        val second = secondItem()
        val top = shortValue(r, first)
        val bottom = if (second != null) shortValue(r, second) else unitOf(r, first)
        val twoValues = second != null
        val key = "$top|$bottom|$twoValues"
        val cached = cacheIcon
        if (key == cacheKey && cached != null) return cached
        val icon = IconCompat.createWithBitmap(renderIcon(top, bottom, twoValues))
        cacheKey = key
        cacheIcon = icon
        return icon
    }

    // ไอคอนแถบสถานะต้องเป็นสีขาวบนพื้นโปร่งใส (ระบบจะย้อมสีให้เอง)
    private fun renderIcon(top: String, bottom: String, twoValues: Boolean): Bitmap {
        // ขนาดจริงของช่องไอคอนแถบสถานะ ≈ 24dp
        val size = (24f * resources.displayMetrics.density).toInt().coerceIn(48, 128)
        val k = size / 96f
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        val maxW = size - 6f * k
        fun draw(text: String, baseline: Float, maxSize: Float, minSize: Float) {
            paint.textSize = maxSize * k
            while (paint.measureText(text) > maxW && paint.textSize > minSize * k) paint.textSize -= 2f * k
            canvas.drawText(text, size / 2f, baseline * k, paint)
        }
        if (twoValues) {
            draw(top, 46f, 46f, 20f)
            draw(bottom, 92f, 46f, 20f)
        } else {
            draw(top, 58f, 66f, 24f)
            draw(bottom, 92f, 32f, 18f)
        }
        return bmp
    }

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
            .setSmallIcon(statusIcon(r))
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
        private const val CHANNEL_ID_2 = "power_monitor_second"
        private const val NOTIF_ID = 1001
        private const val NOTIF_ID_2 = 1002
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
