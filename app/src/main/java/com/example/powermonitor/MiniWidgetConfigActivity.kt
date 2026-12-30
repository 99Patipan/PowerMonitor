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
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** หน้าเลือกว่าวิดเจ็ต 1 ช่องตัวนี้จะแสดงค่าอะไร (เปิดอัตโนมัติตอนวางวิดเจ็ต) */
class MiniWidgetConfigActivity : ComponentActivity() {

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

        setContent {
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
                        "เลือกค่าที่จะแสดงในวิดเจ็ตนี้",
                        color = Color(0xFFF4F7FA), fontSize = 20.sp, fontWeight = FontWeight.Bold
                    )
                    StatusItem.entries.forEach { item ->
                        Button(
                            onClick = { choose(item) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF1C2A35),
                                contentColor = Color(0xFFF4F7FA)
                            )
                        ) { Text(item.label, fontSize = 16.sp, modifier = Modifier.padding(6.dp)) }
                    }
                }
            }
        }
    }

    private fun choose(item: StatusItem) {
        PowerMiniWidgetProvider.saveItem(this, appWidgetId, item)
        PowerMiniWidgetProvider.update(
            this,
            AppWidgetManager.getInstance(this),
            intArrayOf(appWidgetId),
            PowerWidgetProvider.readFromPrefs(this)
        )
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}
