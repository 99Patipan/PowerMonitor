package com.example.powermonitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private val Bg = Color(0xFF101820)
private val Panel = Color(0xFF1C2A35)
private val Green = Color(0xFF55E69A)
private val Blue = Color(0xFF65B9FF)
private val Amber = Color(0xFFF5C66B)
private val Muted = Color(0xFF9BAEBE)
private val White = Color(0xFFF4F7FA)
private val Danger = Color(0xFF5A2A25)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent { PowerMonitorApp() }
    }
}

private fun hasNotifPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

private fun fmt(value: Float?, digits: Int = 2): String =
    value?.let { String.format(Locale.US, "%,.${digits}f", it) } ?: "ไม่รองรับ"

private fun movingAverage(values: List<Float>, window: Int): List<Float> =
    values.indices.map { i ->
        val from = maxOf(0, i - window + 1)
        values.subList(from, i + 1).average().toFloat()
    }

@Composable
fun PowerMonitorApp(vm: PowerViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    // อ่านค่าเฉพาะตอนแอปอยู่หน้าจอ (STARTED) — ออกไปเบื้องหลังแล้วหยุดอัตโนมัติ
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.runSampling()
        }
    }

    // เปิดแถบแจ้งเตือนค้างไว้ถ้าผู้ใช้เปิดฟีเจอร์ไว้ (ถ้าสิทธิ์ถูกถอน ให้ปิดฟีเจอร์)
    LaunchedEffect(Unit) {
        if (vm.notifEnabled) {
            if (hasNotifPermission(context)) PowerNotificationService.start(context)
            else vm.updateNotifEnabled(false)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.updateNotifEnabled(true)
        } else {
            Toast.makeText(context, "ต้องอนุญาตการแจ้งเตือนก่อนจึงจะแสดงในแถบแจ้งเตือนได้", Toast.LENGTH_LONG).show()
        }
    }

    val onNotifToggle: (Boolean) -> Unit = { enable ->
        if (!enable) {
            vm.updateNotifEnabled(false)
        } else if (hasNotifPermission(context)) {
            vm.updateNotifEnabled(true)
        } else {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = vm.exportTo(uri)
                Toast.makeText(
                    context,
                    if (ok) "ส่งออก CSV สำเร็จ" else "ส่งออกไม่สำเร็จ (ยังไม่มีข้อมูลหรือเขียนไฟล์ไม่ได้)",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Bg, surface = Panel, primary = Green,
            onBackground = White, onSurface = White
        )
    ) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Panel, contentColor = White) {
                    NavigationBarItem(
                        selected = selectedTab == 0, onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Filled.BatteryChargingFull, contentDescription = null) },
                        label = { Text("ภาพรวม") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1, onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null) },
                        label = { Text("กราฟ") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2, onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Filled.History, contentDescription = null) },
                        label = { Text("ประวัติ") }
                    )
                }
            }
        ) { padding ->
            when (selectedTab) {
                0 -> Dashboard(
                    r = vm.reading,
                    currentInMa = vm.currentInMa,
                    invertSign = vm.invertSign,
                    notifEnabled = vm.notifEnabled,
                    statusItem = vm.statusItem,
                    onStatusItem = vm::updateStatusItem,
                    numericIcon = vm.numericIcon,
                    onNumericIcon = vm::updateNumericIcon,
                    statusItem2 = vm.statusItem2,
                    onStatusItem2 = vm::updateStatusItem2,
                    onNotifToggle = onNotifToggle,
                    onCurrentInMa = vm::updateCurrentInMa,
                    onInvertSign = vm::updateInvertSign,
                    modifier = Modifier.padding(padding)
                )
                1 -> GraphScreen(vm.samples, Modifier.padding(padding))
                else -> HistoryScreen(
                    history = vm.history,
                    saveError = vm.saveError,
                    onExport = { exportLauncher.launch("power_history.csv") },
                    onClear = {
                        scope.launch {
                            val ok = vm.clearHistory()
                            Toast.makeText(
                                context,
                                if (ok) "ล้างประวัติแล้ว" else "ล้างประวัติไม่สำเร็จ",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    modifier = Modifier.padding(padding)
                )
            }
        }
    }
}

@Composable
private fun Dashboard(
    r: BatteryReading,
    currentInMa: Boolean,
    invertSign: Boolean,
    notifEnabled: Boolean,
    statusItem: StatusItem,
    onStatusItem: (StatusItem) -> Unit,
    numericIcon: Boolean,
    onNumericIcon: (Boolean) -> Unit,
    statusItem2: StatusItem?,
    onStatusItem2: (StatusItem?) -> Unit,
    onNotifToggle: (Boolean) -> Unit,
    onCurrentInMa: (Boolean) -> Unit,
    onInvertSign: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val temp = r.temperatureC
    val raw = r.rawCurrent
    val unitLooksWrong = !currentInMa && r.isCharging && raw != null && abs(raw) in 1..4999

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("POWER MONITOR", color = White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text("Battery current monitor", color = Muted, fontSize = 12.sp)
                }
                Surface(color = Green.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
                    Text(
                        r.status, color = Green, fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("กระแสไฟฟ้าขณะนี้", color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("${fmt(r.currentA)} A", color = Green, fontSize = 42.sp, fontWeight = FontWeight.Bold)
                    Text("${fmt(r.currentMA, 0)} mA", color = White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(r.directionLabel ?: "ไม่รองรับ", color = Blue, fontSize = 12.sp)
                    Text(
                        "ค่าดิบจากระบบ: ${raw ?: "-"} ${if (currentInMa) "mA" else "µA"}",
                        color = Muted, fontSize = 11.sp
                    )
                }
            }
        }
        if (unitLooksWrong) {
            item {
                Surface(color = Amber.copy(alpha = 0.18f), shape = RoundedCornerShape(14.dp)) {
                    Text(
                        "ค่าดิบน้อยผิดปกติขณะชาร์จ เครื่องนี้อาจรายงานเป็น mA — ลองเปิดสวิตช์ \"ค่าดิบเป็น mA\" ด้านล่าง",
                        color = Amber, fontSize = 12.sp, modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("แรงดันไฟ", "${fmt(r.voltageV)} V", Blue, Modifier.weight(1f))
                MetricCard("กำลังไฟโดยประมาณ", "${fmt(r.powerW)} W", Amber, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("อุณหภูมิแบตเตอรี่", "${fmt(temp, 1)} °C", Amber, Modifier.weight(1f))
                MetricCard("ระดับแบตเตอรี่", r.level?.let { "$it%" } ?: "ไม่รองรับ", Green, Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricCard("การเสียบชาร์จ", r.plugged, Blue, Modifier.weight(1f))
                MetricCard("สุขภาพแบตเตอรี่", r.health, Green, Modifier.weight(1f))
            }
        }
        item {
            if (temp != null && temp >= 45f) {
                Surface(color = Danger, shape = RoundedCornerShape(14.dp)) {
                    Text(
                        "คำเตือน: อุณหภูมิแบตเตอรี่สูง (${fmt(temp, 1)} °C)",
                        color = White, modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                Surface(color = Panel, shape = RoundedCornerShape(14.dp)) {
                    Text(
                        "สถานะอุณหภูมิ: ${if (temp == null) "ไม่มีข้อมูล" else "ปกติ"}",
                        color = Muted, modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }
        item {
            Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ตั้งค่าการอ่านค่า", color = White, fontWeight = FontWeight.SemiBold)
                    SettingRow("แสดงค่าในแถบแจ้งเตือน (แบบ Ampere)", notifEnabled, onNotifToggle)
                    if (notifEnabled) {
                        SettingRow("วาดตัวเลขในแถบสถานะ (ปิด = ใช้ไอคอนสายฟ้า)", numericIcon, onNumericIcon)
                        if (numericIcon) {
                            StatusItemPicker("ค่าที่ 1 ข้างนาฬิกา", statusItem, false) { it?.let(onStatusItem) }
                            StatusItemPicker("ค่าที่ 2 (บรรทัดล่างของไอคอน)", statusItem2, true, onStatusItem2)
                        }
                    }
                    SettingRow("ค่าดิบเป็น mA (ปกติเป็น µA)", currentInMa, onCurrentInMa)
                    SettingRow("สลับเครื่องหมายกระแส +/−", invertSign, onInvertSign)
                }
            }
        }
        item {
            Text(
                "หมายเหตุ: กระแสนี้เป็นค่าที่ระบบรายงานฝั่งแบตเตอรี่ ไม่ใช่กระแส USB-C จากหัวชาร์จโดยตรง",
                color = Muted, fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun StatusItemPicker(
    title: String,
    selected: StatusItem?,
    allowNone: Boolean,
    onSelect: (StatusItem?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(selected?.label ?: "ไม่แสดง", color = Green)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                if (allowNone) {
                    DropdownMenuItem(
                        text = { Text("ไม่แสดง") },
                        onClick = {
                            expanded = false
                            onSelect(null)
                        }
                    )
                }
                StatusItem.entries.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.label) },
                        onClick = {
                            expanded = false
                            onSelect(item)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun MetricCard(title: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(color = Panel, shape = RoundedCornerShape(18.dp), modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun GraphScreen(samples: List<BatteryReading>, modifier: Modifier = Modifier) {
    val values = samples.mapNotNull { it.currentMA }
    val smooth = movingAverage(values, 5)
    val maxValue = (values.maxOrNull() ?: 1f).coerceAtLeast(1f) * 1.15f

    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("กราฟกระแสไฟ", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(
            "เส้นเขียว = ค่าเฉลี่ย 5 วินาที • เส้นฟ้าจาง = ค่าดิบ • อัปเดตทุก 1 วินาที",
            color = Muted, fontSize = 12.sp
        )
        Surface(
            color = Panel,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth().height(250.dp)
        ) {
            Row(Modifier.fillMaxSize().padding(16.dp)) {
                Column(
                    Modifier.fillMaxHeight().width(52.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${fmt(maxValue, 0)}", color = Muted, fontSize = 10.sp)
                    Text("${fmt(maxValue / 2f, 0)}", color = Muted, fontSize = 10.sp)
                    Text("0 mA", color = Muted, fontSize = 10.sp)
                }
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    val w = size.width
                    val h = size.height
                    for (i in 0..4) {
                        val y = h * i / 4f
                        drawLine(Muted.copy(alpha = 0.18f), Offset(0f, y), Offset(w, y), 1f)
                    }
                    fun buildPath(list: List<Float>): Path {
                        val path = Path()
                        list.forEachIndexed { index, value ->
                            val x = w * index / (list.size - 1).toFloat()
                            val y = h - (value / maxValue) * h
                            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        return path
                    }
                    if (values.size >= 2) {
                        drawPath(
                            buildPath(values), Blue.copy(alpha = 0.35f),
                            style = Stroke(width = 2f, cap = StrokeCap.Round)
                        )
                        drawPath(
                            buildPath(smooth), Green,
                            style = Stroke(width = 4f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }
        val latest = values.lastOrNull()
        Text("ค่าล่าสุด: ${fmt(latest, 0)} mA", color = Green, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (values.isNotEmpty()) {
            Text(
                "สูงสุด ${fmt(values.max(), 0)} • ต่ำสุด ${fmt(values.min(), 0)} • เฉลี่ย ${fmt(values.average().toFloat(), 0)} mA",
                color = White, fontSize = 13.sp
            )
        }
        Text("กราฟเก็บตัวอย่างล่าสุดสูงสุด 60 จุด", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun HistoryScreen(
    history: List<String>,
    saveError: Boolean,
    onExport: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("ล้างประวัติทั้งหมด?") },
            text = { Text("ไฟล์ประวัติในเครื่องจะถูกลบและกู้คืนไม่ได้ (ส่งออก CSV ไว้ก่อนได้)") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear() }) { Text("ล้าง") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("ยกเลิก") }
            }
        )
    }

    val timeFormat = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }

    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text("ประวัติการวัด", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("บันทึกทุก 5 วินาทีขณะเปิดแอป • แสดง 100 รายการล่าสุด", color = Muted, fontSize = 12.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onExport,
                colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)
            ) { Text("ส่งออก CSV") }
            OutlinedButton(onClick = { confirmClear = true }) { Text("ล้างประวัติ", color = White) }
        }
        if (saveError) {
            Surface(color = Danger, shape = RoundedCornerShape(12.dp)) {
                Text(
                    "บันทึกลงไฟล์ไม่สำเร็จ (พื้นที่เก็บข้อมูลอาจเต็ม)",
                    color = White, fontSize = 12.sp, modifier = Modifier.padding(12.dp)
                )
            }
        }
        if (history.isEmpty()) {
            Text("ยังไม่มีข้อมูลประวัติ เปิดแอปทิ้งไว้เพื่อเริ่มบันทึก", color = Muted)
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // คอลัมน์ CSV: 0 เวลา, 1 A, 2 mA, 3 signed mA, 4 V, 5 W, 6 °C
                items(history, key = { it.substringBefore(',') }) { line ->
                    val parts = line.split(",")
                    val time = parts.getOrNull(0)?.toLongOrNull()?.let { timeFormat.format(Date(it)) } ?: "--"
                    Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(time, color = White, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${parts.getOrNull(4).orEmpty()} V • ${parts.getOrNull(6).orEmpty()} °C",
                                    color = Muted, fontSize = 11.sp
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${parts.getOrNull(1)?.toFloatOrNull()?.let { fmt(it) } ?: "--"} A",
                                    color = Green, fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${parts.getOrNull(2)?.toFloatOrNull()?.let { fmt(it, 0) } ?: "--"} mA",
                                    color = White, fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
