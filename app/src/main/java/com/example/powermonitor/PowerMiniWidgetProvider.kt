package com.example.powermonitor

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.util.Locale

/**
 * วิดเจ็ตขนาด 1 ช่อง แสดงค่าเดียวที่ผู้ใช้เลือก (ตั้งค่าแยกตามวิดเจ็ตแต่ละตัว)
 * วางหลายตัวได้ เช่น ตัวหนึ่งอุณหภูมิ อีกตัวแรงดัน
 */
class PowerMiniWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        update(context, manager, appWidgetIds, PowerWidgetProvider.readFromPrefs(context))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val editor = prefs(context).edit()
        appWidgetIds.forEach { editor.remove(keyFor(it)) }
        editor.apply()
        WidgetStyle.clear(context, appWidgetIds)
    }

    private data class Cell(val label: String, val value: String, val unit: String, val color: Int)

    companion object {
        private const val PREFS_NAME = "mini_widgets"
        private val GREEN = 0xFF55E69A.toInt()
        private val BLUE = 0xFF65B9FF.toInt()
        private val AMBER = 0xFFF5C66B.toInt()
        private val RED = 0xFFFF6B5E.toInt()

        private fun prefs(context: Context) =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        private fun keyFor(id: Int) = "item_$id"

        fun saveItem(context: Context, appWidgetId: Int, item: StatusItem) {
            prefs(context).edit().putString(keyFor(appWidgetId), item.name).apply()
        }

        fun loadItem(context: Context, appWidgetId: Int): StatusItem =
            StatusItem.fromName(prefs(context).getString(keyFor(appWidgetId), null))

        fun update(context: Context, manager: AppWidgetManager, ids: IntArray, r: BatteryReading) {
            for (id in ids) manager.updateAppWidget(id, buildViews(context, id, r))
        }

        private fun f(v: Float?, d: Int): String =
            v?.let { String.format(Locale.US, "%.${d}f", it) } ?: "--"

        private fun buildViews(context: Context, id: Int, r: BatteryReading): RemoteViews {
            val sign = r.signedMA?.let { if (it > 0f) "+" else if (it < 0f) "-" else "" } ?: ""
            val hot = (r.temperatureC ?: 0f) >= 45f
            val cell = when (loadItem(context, id)) {
                StatusItem.CURRENT_MA -> Cell("กระแส", f(r.currentMA, 0), "mA$sign", GREEN)
                StatusItem.CURRENT_A -> Cell("กระแส", f(r.currentA, 2), "A$sign", GREEN)
                StatusItem.TEMPERATURE -> Cell("อุณหภูมิ", f(r.temperatureC, 1), "°C", if (hot) RED else BLUE)
                StatusItem.VOLTAGE -> Cell("แรงดัน", f(r.voltageV, 2), "V", BLUE)
                StatusItem.POWER -> Cell("กำลังไฟ", f(r.powerW, 1), "W", AMBER)
                StatusItem.LEVEL -> Cell("แบตเตอรี่", r.level?.toString() ?: "--", "%", GREEN)
            }

            val views = RemoteViews(context.packageName, R.layout.widget_mini)
            views.setInt(R.id.mini_bg, "setImageAlpha", WidgetStyle.alpha255(context, id))
            views.setTextViewText(R.id.m_label, cell.label)
            views.setTextViewText(R.id.m_value, cell.value)
            views.setTextColor(R.id.m_value, cell.color)
            views.setTextViewText(R.id.m_unit, cell.unit)

            val open = PendingIntent.getActivity(
                context, 1000 + id, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.mini_root, open)
            return views
        }
    }
}
