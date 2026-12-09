package com.example.powermonitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.util.Locale
import kotlin.math.abs

data class BatteryReading(
    /** ค่าดิบจาก BATTERY_PROPERTY_CURRENT_NOW (มาตรฐานคือ µA แต่บางเครื่องรายงานเป็น mA) */
    val rawCurrent: Int?,
    val currentInMa: Boolean,
    val invertSign: Boolean,
    val voltageV: Float?,
    val temperatureC: Float?,
    val level: Int?,
    val status: String,
    val isCharging: Boolean,
    val plugged: String,
    val health: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    /** กระแสมีเครื่องหมาย หน่วย mA (มาตรฐาน Android: + = ไหลเข้าแบต, − = ไหลออก) */
    val signedMA: Float?
        get() = rawCurrent?.let { raw ->
            val ma = if (currentInMa) raw.toFloat() else raw / 1000f
            if (invertSign) -ma else ma
        }

    val currentMA: Float? get() = signedMA?.let { abs(it) }
    val currentA: Float? get() = currentMA?.let { it / 1000f }

    val powerW: Float?
        get() {
            val a = currentA
            val v = voltageV
            return if (a != null && v != null) a * v else null
        }

    val directionLabel: String?
        get() = signedMA?.let {
            when {
                it > 0f -> "ไหลเข้าแบตเตอรี่ (+)"
                it < 0f -> "ไหลออกจากแบตเตอรี่ (−)"
                else -> "ไม่มีกระแส"
            }
        }
}

const val CSV_HEADER =
    "timestamp,current_A,current_mA,current_signed_mA,voltage_V,power_W," +
        "temperature_C,battery_percent,status,plugged"

private fun f(v: Float?, digits: Int): String =
    v?.let { String.format(Locale.US, "%.${digits}f", it) } ?: ""

fun BatteryReading.toCsvLine(): String = listOf(
    timestamp.toString(),
    f(currentA, 4),
    f(currentMA, 1),
    f(signedMA, 1),
    f(voltageV, 3),
    f(powerW, 3),
    f(temperatureC, 1),
    level?.toString().orEmpty(),
    status,
    plugged
).joinToString(",")

fun readBattery(context: Context, currentInMa: Boolean, invertSign: Boolean): BatteryReading {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    val current = runCatching {
        manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
    }.getOrNull()?.takeIf { it != Int.MIN_VALUE }

    val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val voltage = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        ?.takeIf { it > 0 }?.div(1000f)
    val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        ?.takeIf { it >= 0 }?.div(10f)
    val level = intent?.let {
        val raw = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (raw >= 0 && scale > 0) (raw * 100 / scale) else null
    }

    val statusCode = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val status = when (statusCode) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "กำลังชาร์จ"
        BatteryManager.BATTERY_STATUS_FULL -> "เต็มแล้ว"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "กำลังใช้แบตเตอรี่"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "ไม่ได้ชาร์จ"
        else -> "ไม่ทราบสถานะ"
    }

    val p = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    val plugged = if (p == 0) {
        "ไม่ได้เสียบ"
    } else {
        buildList {
            if ((p and BatteryManager.BATTERY_PLUGGED_AC) != 0) add("AC")
            if ((p and BatteryManager.BATTERY_PLUGGED_USB) != 0) add("USB")
            if ((p and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) add("ไร้สาย")
        }.ifEmpty { listOf("อื่น ๆ") }.joinToString("+")
    }

    val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) ?: -1) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "ดี"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "ร้อนเกิน"
        BatteryManager.BATTERY_HEALTH_DEAD -> "เสื่อม"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "แรงดันเกิน"
        BatteryManager.BATTERY_HEALTH_COLD -> "เย็นเกิน"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "ผิดปกติ"
        else -> "ไม่ทราบ"
    }

    return BatteryReading(
        rawCurrent = current,
        currentInMa = currentInMa,
        invertSign = invertSign,
        voltageV = voltage,
        temperatureC = temp,
        level = level,
        status = status,
        isCharging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING,
        plugged = plugged,
        health = health
    )
}
