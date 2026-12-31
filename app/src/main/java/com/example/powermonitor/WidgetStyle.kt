package com.example.powermonitor

import android.content.Context

/** การตั้งค่าหน้าตาของวิดเจ็ตแต่ละตัว (เก็บแยกตาม appWidgetId) */
object WidgetStyle {
    private const val PREFS = "widget_style"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(id: Int) = "opacity_$id"

    /** ความทึบของพื้นหลัง 0–100 (100 = ทึบ, 0 = โปร่งใสทั้งหมด) */
    fun getOpacity(context: Context, id: Int): Int = prefs(context).getInt(key(id), 100)

    fun setOpacity(context: Context, id: Int, percent: Int) {
        prefs(context).edit().putInt(key(id), percent.coerceIn(0, 100)).apply()
    }

    fun alpha255(context: Context, id: Int): Int = getOpacity(context, id) * 255 / 100

    fun clear(context: Context, ids: IntArray) {
        val e = prefs(context).edit()
        ids.forEach { e.remove(key(it)) }
        e.apply()
    }
}
