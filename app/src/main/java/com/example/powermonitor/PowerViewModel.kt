package com.example.powermonitor

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class PowerViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context = app.applicationContext
    private val prefs = ctx.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
    private val fileMutex = Mutex()
    private var lastSavedBucket = 0L

    /** ค่าดิบของเครื่องเป็น mA (true) หรือ µA (false, มาตรฐาน Android) */
    var currentInMa by mutableStateOf(prefs.getBoolean(Prefs.KEY_UNIT_MA, false))
        private set

    /** สลับเครื่องหมายกระแส สำหรับเครื่องที่รายงาน +/− กลับด้าน */
    var invertSign by mutableStateOf(prefs.getBoolean(Prefs.KEY_INVERT, false))
        private set

    /** แสดงค่าในแถบแจ้งเตือน (Foreground Service) */
    var notifEnabled by mutableStateOf(prefs.getBoolean(Prefs.KEY_NOTIF, false))
        private set

    /** ค่าที่แสดงเป็นตัวเลขในแถบสถานะ */
    var statusItem by mutableStateOf(StatusItem.fromName(prefs.getString(Prefs.KEY_STATUS_ITEM, null)))
        private set

    var reading by mutableStateOf(readBattery(ctx, currentInMa, invertSign))
        private set

    /** true เมื่อเขียนไฟล์ประวัติไม่สำเร็จ */
    var saveError by mutableStateOf(false)
        private set

    val samples = mutableStateListOf<BatteryReading>()
    val history = mutableStateListOf<String>()

    // โหลดประวัติจากไฟล์ครั้งเดียวตอนเริ่ม แล้วค่อยเริ่มบันทึกใหม่ (กันบรรทัดซ้ำ)
    private val loadJob = viewModelScope.launch {
        val lines = withContext(Dispatchers.IO) {
            fileMutex.withLock {
                runCatching {
                    val file = ctx.getFileStreamPath(FILE_NAME)
                    if (file.exists()) {
                        file.readLines().drop(1).filter { it.isNotBlank() }.takeLast(MAX_HISTORY_ITEMS)
                    } else {
                        emptyList()
                    }
                }.getOrDefault(emptyList())
            }
        }
        history.addAll(lines.reversed())
    }

    /** เรียกจาก repeatOnLifecycle(STARTED): วนอ่านทุก 1 วินาที และหยุดเองเมื่อแอปไม่อยู่หน้าจอ */
    suspend fun runSampling() {
        loadJob.join()
        while (true) {
            // ผู้ใช้อาจกด "ปิด" จากปุ่มในแถบแจ้งเตือน
            val notifPref = prefs.getBoolean(Prefs.KEY_NOTIF, false)
            if (notifPref != notifEnabled) notifEnabled = notifPref

            val now = readBattery(ctx, currentInMa, invertSign)
            reading = now
            samples.add(now)
            if (samples.size > MAX_SAMPLES) samples.removeAt(0)

            val bucket = now.timestamp / 5000L
            if (bucket != lastSavedBucket) {
                lastSavedBucket = bucket
                val line = now.toCsvLine()
                history.add(0, line)
                if (history.size > MAX_HISTORY_ITEMS) history.removeAt(history.lastIndex)
                PowerWidgetProvider.updateAll(ctx, now)
                val ok = withContext(Dispatchers.IO) {
                    fileMutex.withLock { runCatching { appendLine(line) }.isSuccess }
                }
                saveError = !ok
            }
            delay(1000)
        }
    }

    fun updateCurrentInMa(value: Boolean) {
        currentInMa = value
        prefs.edit().putBoolean(Prefs.KEY_UNIT_MA, value).apply()
        onSettingChanged()
    }

    fun updateInvertSign(value: Boolean) {
        invertSign = value
        prefs.edit().putBoolean(Prefs.KEY_INVERT, value).apply()
        onSettingChanged()
    }

    /** true = วาดตัวเลขเป็นไอคอน, false = ใช้ไอคอนสายฟ้ามาตรฐาน (ไว้ตรวจปัญหาการแสดงผลของเครื่อง) */
    var numericIcon by mutableStateOf(prefs.getBoolean(Prefs.KEY_NUMERIC_ICON, true))
        private set

    fun updateNumericIcon(value: Boolean) {
        numericIcon = value
        prefs.edit().putBoolean(Prefs.KEY_NUMERIC_ICON, value).apply()
    }

    /** ค่าที่สองข้างค่าแรก (null = ไม่แสดง) */
    var statusItem2 by mutableStateOf(StatusItem.fromNameOrNull(prefs.getString(Prefs.KEY_STATUS_ITEM2, null)))
        private set

    fun updateStatusItem2(item: StatusItem?) {
        statusItem2 = item
        prefs.edit().putString(Prefs.KEY_STATUS_ITEM2, item?.name).apply()
    }

    fun updateStatusItem(item: StatusItem) {
        statusItem = item
        prefs.edit().putString(Prefs.KEY_STATUS_ITEM, item.name).apply()
    }

    fun updateNotifEnabled(value: Boolean) {
        notifEnabled = value
        prefs.edit().putBoolean(Prefs.KEY_NOTIF, value).apply()
        if (value) PowerNotificationService.start(ctx) else PowerNotificationService.stop(ctx)
    }

    private fun onSettingChanged() {
        samples.clear() // ตัวอย่างเก่าคำนวณด้วยหน่วย/เครื่องหมายเดิม
        reading = readBattery(ctx, currentInMa, invertSign)
    }

    suspend fun clearHistory(): Boolean {
        val ok = withContext(Dispatchers.IO) {
            fileMutex.withLock {
                runCatching {
                    val file = ctx.getFileStreamPath(FILE_NAME)
                    !file.exists() || file.delete()
                }.getOrDefault(false)
            }
        }
        if (ok) {
            history.clear()
            saveError = false
        }
        return ok
    }

    suspend fun exportTo(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        fileMutex.withLock {
            runCatching {
                val file = ctx.getFileStreamPath(FILE_NAME)
                if (!file.exists() || file.length() == 0L) {
                    false
                } else {
                    val out = ctx.contentResolver.openOutputStream(uri)
                    if (out == null) {
                        false
                    } else {
                        out.use { o -> file.inputStream().use { it.copyTo(o) } }
                        true
                    }
                }
            }.getOrDefault(false)
        }
    }

    // เรียกภายใน fileMutex เท่านั้น
    private fun appendLine(line: String) {
        val file = ctx.getFileStreamPath(FILE_NAME)
        if (file.exists() && file.length() > MAX_FILE_BYTES) trimFile(file)
        val needHeader = !file.exists() || file.length() == 0L
        ctx.openFileOutput(FILE_NAME, Context.MODE_APPEND).bufferedWriter().use { w ->
            if (needHeader) {
                w.append(CSV_HEADER)
                w.append('\n')
            }
            w.append(line)
            w.append('\n')
        }
    }

    // ไฟล์ใหญ่เกินกำหนด: เก็บเฉพาะบรรทัดล่าสุด
    private fun trimFile(file: File) {
        val body = file.readLines().drop(1).takeLast(KEEP_LINES_AFTER_TRIM)
        file.writeText((listOf(CSV_HEADER) + body).joinToString("\n") + "\n")
    }

    companion object {
        private const val FILE_NAME = "power_history_v2.csv"
        private const val MAX_SAMPLES = 60
        private const val MAX_HISTORY_ITEMS = 100
        private const val MAX_FILE_BYTES = 3L * 1024 * 1024
        private const val KEEP_LINES_AFTER_TRIM = 10_000
    }
}
