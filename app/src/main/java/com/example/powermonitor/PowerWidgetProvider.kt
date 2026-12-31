package com.example.powermonitor

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.util.Locale

/**
 * วิดเจ็ตหน้าจอหลัก แสดงกระแส แรงดัน อุณหภูมิ กำลังไฟ และแบต %
 * อัปเดตทุก 2 วินาทีเมื่อเปิด "แสดงค่าในแถบแจ้งเตือน" (service ทำงานอยู่),
 * ทุก 5 วินาทีขณะเปิดแอป, นอกนั้นระบบอัปเดตเองประมาณทุก 30 นาที
 */
class PowerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val r = readFromPrefs(context)
        for (id in appWidgetIds) manager.updateAppWidget(id, buildViews(context, id, r))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        WidgetStyle.clear(context, appWidgetIds)
    }

    companion object {
        internal fun readFromPrefs(context: Context): BatteryReading {
            val prefs = context.getSharedPreferences(Prefs.NAME, Context.MODE_PRIVATE)
            return readBattery(
                context,
                prefs.getBoolean(Prefs.KEY_UNIT_MA, false),
                prefs.getBoolean(Prefs.KEY_INVERT, false)
            )
        }

        /** อัปเดตทุกวิดเจ็ตที่วางอยู่ ทั้งแบบใหญ่และแบบ 1 ช่อง (ไม่ทำอะไรถ้ายังไม่มีวิดเจ็ต) */
        fun updateAll(context: Context, reading: BatteryReading? = null) {
            val manager = AppWidgetManager.getInstance(context)
            val bigIds = manager.getAppWidgetIds(ComponentName(context, PowerWidgetProvider::class.java))
            val miniIds = manager.getAppWidgetIds(ComponentName(context, PowerMiniWidgetProvider::class.java))
            if (bigIds.isEmpty() && miniIds.isEmpty()) return
            val r = reading ?: readFromPrefs(context)
            for (id in bigIds) manager.updateAppWidget(id, buildViews(context, id, r))
            if (miniIds.isNotEmpty()) PowerMiniWidgetProvider.update(context, manager, miniIds, r)
        }

        private fun fmt(v: Float?, digits: Int): String =
            v?.let { String.format(Locale.US, "%,.${digits}f", it) } ?: "--"

        private fun buildViews(context: Context, id: Int, r: BatteryReading): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_power)
            views.setInt(R.id.widget_bg, "setImageAlpha", WidgetStyle.alpha255(context, id))
            val sign = r.signedMA?.let { if (it > 0f) " +" else if (it < 0f) " −" else "" } ?: ""
            val hot = (r.temperatureC ?: 0f) >= 45f

            views.setTextViewText(R.id.w_status, r.status)
            views.setTextViewText(R.id.w_current, "${fmt(r.currentA, 2)} A")
            views.setTextViewText(R.id.w_ma, "${fmt(r.currentMA, 0)} mA$sign")
            views.setTextViewText(R.id.w_volt, "${fmt(r.voltageV, 2)} V")
            views.setTextViewText(R.id.w_temp, "${fmt(r.temperatureC, 1)} °C")
            views.setTextViewText(R.id.w_power, "${fmt(r.powerW, 1)} W")
            views.setTextViewText(R.id.w_level, r.level?.let { "$it%" } ?: "--")
            views.setTextColor(R.id.w_temp, if (hot) 0xFFFF6B5E.toInt() else 0xFF65B9FF.toInt())

            val open = PendingIntent.getActivity(
                context, 10 + id, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, open)
            return views
        }
    }
}
