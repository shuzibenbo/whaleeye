package com.dafeiyu.whaleeye

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val FpsDim = Color(0xFF7C87A0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FpsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val edgeHaptic = rememberEdgeHaptic()

    // 页面是否可见（组合 + STARTED）；低性能模式据此启停采样
    var lifeActive by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, _ ->
            lifeActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    DisposableEffect(lifeActive) {
        android.util.Log.d("WHALE_DBG", "FpsScreen visible=" + lifeActive)
        PerfStats.setPerfVisible(lifeActive)
        onDispose {
            android.util.Log.d("WHALE_DBG", "FpsScreen onDispose visible=" + lifeActive)
            PerfStats.setPerfVisible(false)
        }
    }

    var refreshing by remember { mutableStateOf(false) }
    var minutesInput by remember { mutableStateOf(PerfStats.windowMinutes.toString()) }

    fun applyMinutes() {
        val n = minutesInput.toIntOrNull()
        if (n == null) {
            minutesInput = PerfStats.windowMinutes.toString()
            Toast.makeText(context, Lang.s("请输入 1–180 的分钟数", "Enter 1-180 minutes"), Toast.LENGTH_SHORT).show()
            return
        }
        val clamped = n.coerceIn(1, 180)
        PerfStats.setWindowMinutes(context, clamped)
        minutesInput = clamped.toString()
        Toast.makeText(context, Lang.s("应用成功", "Applied"), Toast.LENGTH_SHORT).show()
        WhaleLog.i("Perf", "window -> " + clamped + " min")
    }

    val windowMs = PerfStats.windowMinutes * 60000L
    val freqData = PerfStats.fpsSamples.map { it.value }
    val freqTimes = PerfStats.fpsSamples.map { it.at }
    val sfData = PerfStats.sfSamples.map { it.value }
    val sfTimes = PerfStats.sfSamples.map { it.at }
    val pctData = PerfStats.battPctSamples.map { it.value }
    val pctTimes = PerfStats.battPctSamples.map { it.at }
    val cpuData = PerfStats.cpuSamples.map { it.value }
    val cpuTimes = PerfStats.cpuSamples.map { it.at }
    val memData = PerfStats.memSamples.map { it.value }
    val memTimes = PerfStats.memSamples.map { it.at }
    val avgSf = PerfStats.avg(PerfStats.sfSamples)
    val avgBatt = PerfStats.avg(PerfStats.battTempSamples)

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                PerfStats.clear()
                WhaleLog.i("Perf", "pull refresh -> stats cleared")
                delay(350)
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().nestedScroll(edgeHaptic),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp + scrollPadTopDp.dp, bottom = 40.dp + scrollPadBottomDp.dp),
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Lang.s("屏幕刷新率", "Refresh Rate"), fontSize = 12.sp, color = FpsDim)
                    MetricLock(PerfStats.fpsOn) { PerfStats.setLock(context, PerfMetric.FPS, it) }
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        if (PerfStats.fpsOn) String.format(Locale.US, "%.0f", PerfStats.fps) else "--",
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
            Sparkline(freqData, accentColor(), heightDp = 90, unit = " Hz", labelColor = FpsDim, times = freqTimes, windowMs = windowMs)
        }

        item { GroupTitle(Lang.s("帧率", "Frame rate")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    MetricLock(PerfStats.sfOn) { PerfStats.setLock(context, PerfMetric.SF, it) }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        PerfStats.sfFps?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (PerfStats.sfFps != null) accentColor() else FpsDim
                    )
                    Text(" fps", fontSize = 14.sp, color = FpsDim, modifier = Modifier.padding(bottom = 5.dp))
                }
                Text(
                    Lang.s("SurfaceFlinger --latency · 最近 1 秒实际呈现的帧数（需 Shizuku）", "SurfaceFlinger --latency · frames actually presented in the last second (needs Shizuku)"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 6.dp)
                )
                Text(
                    "1% Low " + (if (PerfStats.sfOn && PerfStats.low1Fps > 0f) String.format(Locale.US, "%.1f", PerfStats.low1Fps) else "--") + " fps" +
                        Lang.s("（真实帧间隔里最慢 1%，最近 1024 帧）", " (slowest 1% of real frame intervals, last 1024 frames)"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item {
            Sparkline(sfData, accentColor(), heightDp = 80, unit = " fps", labelColor = FpsDim, times = sfTimes, windowMs = windowMs)
        }

        item { GroupTitle(Lang.s("温度", "Temperature")) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp)).padding(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    MetricLock(PerfStats.tempOn) { PerfStats.setLock(context, PerfMetric.TEMP, it) }
                }
              Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(Lang.s("电池", "Battery"), fontSize = 11.sp, color = FpsDim)
                    Text(
                        PerfStats.battTemp?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (PerfStats.battTemp != null) accentColor() else FpsDim
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(Lang.s("SOC", "SOC"), fontSize = 11.sp, color = FpsDim)
                    Text(
                        PerfStats.socTemp?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (PerfStats.socTemp != null) accentColor() else FpsDim
                    )
                }
              }
            }
        }

        item { GroupTitle(Lang.s("电池电量", "Battery level")) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp)).padding(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    MetricLock(PerfStats.battOn) { PerfStats.setLock(context, PerfMetric.BATT, it) }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        PerfStats.battPct?.let { it.toString() + "%" } ?: "--",
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (PerfStats.battPct != null) accentColor() else FpsDim
                    )
                }
                Text(
                    Lang.s("电量百分比走势（滑动窗口内）", "Battery level over the rolling window"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item { Sparkline(pctData, accentColor(), heightDp = 80, unit = "%", labelColor = FpsDim, times = pctTimes, windowMs = windowMs) }

        item { GroupTitle(Lang.s("CPU 占用", "CPU usage")) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp)).padding(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    MetricLock(PerfStats.cpuOn) { PerfStats.setLock(context, PerfMetric.CPU, it) }
                }
                Text(
                    PerfStats.cpuPct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (PerfStats.cpuPct != null) accentColor() else FpsDim
                )
                Text(
                    Lang.s("整机 CPU（SoC）占用率 · /proc/stat 差值，每 2 秒采样", "Whole-device CPU (SoC) usage from /proc/stat deltas, every 2 s"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item { Sparkline(cpuData, accentColor(), heightDp = 70, unit = "%", labelColor = FpsDim, times = cpuTimes, windowMs = windowMs) }

        item { GroupTitle(Lang.s("内存占用", "Memory usage")) }
        item {
            Column(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp)).padding(16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    MetricLock(PerfStats.memOn) { PerfStats.setLock(context, PerfMetric.MEM, it) }
                }
                Text(
                    PerfStats.memPct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "--",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (PerfStats.memPct != null) accentColor() else FpsDim
                )
                Text(
                    Lang.s("(物理已用 + 内存拓展/Swap 已用) ÷ 物理内存；超 100% 表示用到内存拓展，每 2 秒采样", "(RAM used + swap used) / physical RAM; >100% means memory extension in use, every 2 s"),
                    fontSize = 11.sp,
                    color = FpsDim,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item { Sparkline(memData, accentColor(), heightDp = 70, unit = "%", labelColor = FpsDim, times = memTimes, windowMs = windowMs) }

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
                    Lang.s("滑动窗口：平均值与折线只统计最近 N 分钟（默认 15，最多 180）", "Rolling window: average and chart cover the last N minutes (default 15, max 180)"),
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
                Button(
                    onClick = {
                        Haptics.tap()
                        PerfStats.clear()
                        WhaleLog.i("Perf", "stats restarted")
                        Toast.makeText(context, Lang.s("已重新开始统计", "Stats restarted"), Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor()),
                    modifier = Modifier.padding(top = 14.dp)
                ) {
                    Text(Lang.s("重新统计数据", "Restart stats"), fontSize = 13.sp, color = onSecondaryBtn())
                }
            }
        }


    }
    }
}

/** 性能页每项的小锁：勾选才开始统计（未勾选显示锁定） */
@Composable
private fun MetricLock(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (checked) Lang.s("统计中", "On") else Lang.s("锁定", "Locked"),
            fontSize = 10.sp,
            color = if (checked) Color(0xFF4ADE80) else FpsDim
        )
        Spacer(Modifier.width(6.dp))
        Switch(
            checked = checked,
            onCheckedChange = { Haptics.tap(); onChange(it) },
            colors = whaleSwitchColors(),
            modifier = Modifier.scale(0.8f)
        )
    }
}
