package com.example.powermonitor

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * หน้าตั้งค่าวิดเจ็ต (เปิดอัตโนมัติตอนวางวิดเจ็ต)
 * - วิดเจ็ต 1 ช่อง: เลือกค่าที่จะแสดง + ความทึบพื้นหลัง
 * - วิดเจ็ตใหญ่: ความทึบพื้นหลัง
 */
class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED) // ถ้าผู้ใช้ย้อนกลับ ระบบจะไม่วางวิดเจ็ต

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
        val isMini = info?.provider?.className != PowerWidgetProvider::class.java.name
        val initialOpacity = WidgetStyle.getOpacity(this, appWidgetId).toFloat()

        setContent {
            var opacity by rememberSaveable { mutableStateOf(initialOpacity) }
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF55E69A))) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF101820))
                        .systemBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "ตั้งค่าวิดเจ็ต",
                        color = Color(0xFFF4F7FA), fontSize = 20.sp, fontWeight = FontWeight.Bold
                    )
                    Text(
                        "ความทึบของพื้นหลัง: ${opacity.roundToInt()}%",
                        color = Color(0xFFF4F7FA), fontSize = 15.sp
                    )
                    Slider(
                        value = opacity,
                        onValueChange = { opacity = it },
                        valueRange = 0f..100f,
                        steps = 19
                    )
                    Text(
                        "100% = พื้นหลังทึบ • 0% = โปร่งใสทั้งหมด (เหลือแต่ตัวอักษร)",
                        color = Color(0xFF9BAEBE), fontSize = 12.sp
                    )

                    if (isMini) {
                        Text(
                            "เลือกค่าที่จะแสดง (แตะเพื่อยืนยัน)",
                            color = Color(0xFFF4F7FA), fontSize = 15.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        StatusItem.entries.forEach { item ->
                            Button(
                                onClick = { finishWith(opacity, item) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF1C2A35),
                                    contentColor = Color(0xFFF4F7FA)
                                )
                            ) { Text(item.label, fontSize = 16.sp, modifier = Modifier.padding(6.dp)) }
                        }
                    } else {
                        Button(
                            onClick = { finishWith(opacity, null) },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        ) { Text("ตกลง", fontSize = 16.sp, modifier = Modifier.padding(6.dp)) }
                    }
                }
            }
        }
    }

    private fun finishWith(opacity: Float, item: StatusItem?) {
        WidgetStyle.setOpacity(this, appWidgetId, opacity.roundToInt())
        if (item != null) PowerMiniWidgetProvider.saveItem(this, appWidgetId, item)
        PowerWidgetProvider.updateAll(this)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}
