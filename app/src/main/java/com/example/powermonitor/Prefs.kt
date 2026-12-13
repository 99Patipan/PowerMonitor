package com.example.powermonitor

/** คีย์ SharedPreferences ที่แอปและ Service ใช้ร่วมกัน */
object Prefs {
    const val NAME = "settings"
    const val KEY_UNIT_MA = "unit_ma"
    const val KEY_INVERT = "invert_sign"
    const val KEY_NOTIF = "notif_enabled"
    const val KEY_STATUS_ITEM = "status_item"
    const val KEY_STATUS_ITEM2 = "status_item2"
    const val KEY_NUMERIC_ICON = "numeric_icon"
}

/** ค่าที่จะวาดเป็นไอคอนตัวเลขในแถบสถานะ (ข้างนาฬิกา) */
enum class StatusItem(val label: String) {
    CURRENT_MA("กระแส (mA)"),
    CURRENT_A("กระแส (A)"),
    TEMPERATURE("อุณหภูมิ (°C)"),
    VOLTAGE("แรงดัน (V)"),
    POWER("กำลังไฟ (W)"),
    LEVEL("แบตเตอรี่ (%)");

    companion object {
        fun fromName(name: String?): StatusItem =
            entries.firstOrNull { it.name == name } ?: CURRENT_MA

        /** null = ไม่แสดง */
        fun fromNameOrNull(name: String?): StatusItem? =
            entries.firstOrNull { it.name == name }
    }
}
