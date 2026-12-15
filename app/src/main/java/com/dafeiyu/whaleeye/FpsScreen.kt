package com.dafeiyu.whaleeye

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dafeiyu.whaleeye.fps.FpsMonitor
import com.dafeiyu.whaleeye.fps.FpsOverlay
import com.dafeiyu.whaleeye.overlay.OverlayManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private val FpsDim = Color(0xFF7C87A0)

private data class Sample(val at: Long, val value: Float)

private fun trimSamples(list: SnapshotStateList<Sample>, cutoff: Long) {
    while (list.isNotEmpty() && list.first().at < cutoff) list.removeAt(0)
}

private fun avg(list: List<Sample>): Float? {
    if (list.isEmpty()) return null
    var s = 0.0
    for (x in list) s += x.value
    return (s / list.size).toFloat()
}

@Composable
fun FpsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // 只在页面可见（STARTED）时采样：退到后台/熄屏自动暂停
    var active by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, _ ->
            active = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    var fps by remember { mutableFloatStateOf(0f) }
    var overlay by remember { mutableStateOf<FpsOverlay?>(null) }
    var overlayOn by remember { mutableStateOf(OverlayManager.isShowing()) }
    var pendingOpen by remember { mutableStateOf(false) }
    var permTick by remember { mutableIntStateOf(0) }
    var battTemp by remember { mutableStateOf<Float?>(null) }
    var socTemp by remember { mutableStateOf<Float?>(null) }
    var sfFps by remember { mutableStateOf<Float?>(null) }

    var statMinutes by remember { mutableIntStateOf(Prefs.statMinutes(context)) }
    var minutesInput by remember { mutableStateOf(statMinutes.toString()) }

    val fpsSamples = remember { mutableStateListOf<Sample>() }
    val battSamples = remember { mutableStateListOf<Sample>() }
    val sfSamples = remember { mutableStateListOf<Sample>() }

    val monitor = remember {
        FpsMonitor { f ->
            fps = f
            overlay?.update(f)
            val now = SystemClock.elapsedRealtime()
            fpsSamples.add(Sample(now, f))
            trimSamples(fpsSamples, now - statMinutes * 60_000L)
        }
    }

    DisposableEffect(active) {
        if (active) monitor.start() else monitor.stop()
        onDispose { monitor.stop() }
    }
    DisposableEffect(Unit) {
        onDispose { overlay?.hide() }
    }

    // 电池 / SOC 温度（阻塞读，放 IO）
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            val b = withContext(Dispatchers.IO) { PerfProvider.batteryTemp(context) }
            val s = withContext(Dispatchers.IO) { PerfProvider.socTemp() }
            battTemp = b
            socTemp = s
            val now = SystemClock.elapsedRealtime()
            val cutoff = now - statMinutes * 60_000L
            if (b != null) { battSamples.add(Sample(now, b)); trimSamples(battSamples, cutoff) }
            delay(2000)
        }
    }

    // 真帧率（SurfaceFlinger --latency，需 Shizuku，每 1 秒一次）
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        PerfProvider.resetSfBaseline()
        while (true) {
            val v = withContext(Dispatchers.IO) { PerfProvider.realFps(context) }
            sfFps = v
            if (v != null) {
                val now = SystemClock.elapsedRealtime()
                sfSamples.add(Sample(now, v))
                trimSamples(sfSamples, now - statMinutes * 60_000L)
            }
            delay(1000)
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        permTick++
    }

    LaunchedEffect(permTick) {
        if (pendingOpen && Settings.canDrawOverlays(context)) {
            val ov = FpsOverlay(context)
            if (ov.show()) {
                overlay = ov
                overlayOn = true
            }
            pendingOpen = false
        }
    }

    fun toggleOverlay() {
        if (overlayOn) {
            overlay?.hide()
            overlay = null
            overlayOn = false
            return
        }
        if (!Settings.canDrawOverlays(context)) {
            pendingOpen = true
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + context.packageName)
            )
            try {
                launcher.launch(intent)
            } catch (e: Exception) {
            }
            return
        }
        val ov = FpsOverlay(context)
        if (ov.show()) {
            overlay = ov
            overlayOn = true
        }
    }

    fun applyMinutes() {
        val n = minutesInput.toIntOrNull() ?: statMinutes
        val clamped = n.coerceIn(1, 180)
        statMinutes = clamped
        minutesInput = clamped.toString()
        Prefs.setStatMinutes(context, clamped)
        val cutoff = SystemClock.elapsedRealtime() - clamped * 60_000L
        trimSamples(fpsSamples, cutoff)
        trimSamples(battSamples, cutoff)
        trimSamples(sfSamples, cutoff)
    }

    val avgSf = avg(sfSamples)
    val avgBatt = avg(battSamples)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(Lang.s("P5 · 性能", "P5 · Performance")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(18.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(Lang.s("屏幕刷新率", "Refresh Rate"), fontSize = 12.sp, color = FpsDim)
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        String.format(Locale.US, "%.0f", fps),
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor()
                    )
                    Text(" Hz", fontSize = 16.sp, color = FpsDim, modifier = Modifier.padding(bottom = 12.dp))
                }
                Text(
                    Lang.s("由 Choreographer 逐帧统计，每 0.5 秒刷新一次", "Measured per-frame via Choreographer, refreshed every 0.5 s"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item {
            Sparkline(fpsSamples.map { it.value }, accentColor(), heightDp = 80, unit = " Hz", labelColor = FpsDim)
        }

        item { GroupTitle(Lang.s("真帧率", "True FPS")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        sfFps?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (sfFps != null) accentColor() else FpsDim
                    )
                    Text(" fps", fontSize = 14.sp, color = FpsDim, modifier = Modifier.padding(bottom = 5.dp))
                }
                Text(
                    Lang.s("SurfaceFlinger --latency · 最近 1 秒实际呈现的帧数（需 Shizuku）", "SurfaceFlinger --latency · frames actually presented in the last second (needs Shizuku)"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        item {
            Sparkline(sfSamples.map { it.value }, accentColor(), heightDp = 70, unit = " fps", labelColor = FpsDim)
        }

        item { GroupTitle(Lang.s("温度", "Temperature")) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp)).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(Lang.s("电池", "Battery"), fontSize = 11.sp, color = FpsDim)
                    Text(
                        battTemp?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (battTemp != null) accentColor() else FpsDim
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(Lang.s("SOC", "SOC"), fontSize = 11.sp, color = FpsDim)
                    Text(
                        socTemp?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (socTemp != null) accentColor() else FpsDim
                    )
                }
            }
        }

        item { GroupTitle(Lang.s("统计（滑动窗口）", "Stats (rolling window)")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Lang.s("统计时长", "Window"), fontSize = 13.sp, color = textMain())
                    OutlinedTextField(
                        value = minutesInput,
                        onValueChange = { v -> minutesInput = v.filter { it.isDigit() }.take(3) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = textMain(), fontSize = 14.sp),
                        modifier = Modifier.width(84.dp)
                    )
                    Text(Lang.s(" 分钟 ", " min "), fontSize = 13.sp, color = textMain())
                    Button(
                        onClick = { Haptics.tap(); applyMinutes() },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                    ) {
                        Text(Lang.s("应用", "Apply"), fontSize = 13.sp, color = onAccent())
                    }
                }
                Text(
                    Lang.s("滑动窗口：平均值与折线只统计最近 N 分钟（默认 15，最多 180）；仅在本页可见时采样", "Rolling window: average and chart cover the last N minutes (default 15, max 180); sampled only while this page is visible"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(Lang.s("平均帧率", "Avg FPS"), fontSize = 11.sp, color = FpsDim)
                        Text(
                            avgSf?.let { String.format(Locale.US, "%.1f fps", it) } ?: "--",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (avgSf != null) accentColor() else FpsDim
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(Lang.s("平均电池温度", "Avg battery temp"), fontSize = 11.sp, color = FpsDim)
                        Text(
                            avgBatt?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (avgBatt != null) accentColor() else FpsDim
                        )
                    }
                }
            }
        }

        item { GroupTitle(Lang.s("左上角悬浮显示", "Top-left overlay")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
                Text(
                    if (overlayOn) Lang.s("悬浮窗已开启，切到别的 App 也能看到", "Overlay is on - visible above other apps") else Lang.s("开启后会在屏幕左上角常驻一个小胶囊", "Adds a small pill at the top-left corner"),
                    fontSize = 13.sp,
                    color = textMain()
                )
                Text(
                    Lang.s("需要「显示在其他应用上层」权限；授权后回到这里会自动开启", "Needs Draw-over-other-apps permission; it turns on automatically when you come back"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Button(
                    onClick = { Haptics.tap(); toggleOverlay() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (overlayOn) Color(0xFF3A3F55) else accentColor()
                    ),
                    modifier = Modifier.padding(top = 14.dp)
                ) {
                    Text(
                        if (overlayOn) Lang.s("关闭悬浮窗", "Turn off overlay") else Lang.s("开启悬浮窗", "Turn on overlay"),
                        fontSize = 13.sp,
                        color = if (overlayOn) Color.White else onAccent()
                    )
                }
            }
        }
    }
}
