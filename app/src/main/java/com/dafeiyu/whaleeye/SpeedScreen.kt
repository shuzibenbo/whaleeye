package com.dafeiyu.whaleeye

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dafeiyu.whaleeye.info.InfoGroup
import com.dafeiyu.whaleeye.info.InfoItem
import com.dafeiyu.whaleeye.overlay.OverlayManager
import com.dafeiyu.whaleeye.speed.SpeedResult
import com.dafeiyu.whaleeye.speed.SpeedTestEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

private val SpCard = Color(0xFF141A2C)
private val SpDim = Color(0xFF7C87A0)

@Composable
fun SpeedScreen() {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var overlayOn by remember { mutableStateOf(OverlayManager.isShowing()) }
    var running by remember { mutableStateOf(false) }
    var phase by remember { mutableStateOf(Lang.s("准备就绪", "Ready")) }
    var mbps by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(0f) }
    var result by remember { mutableStateOf<SpeedResult?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val downSamples = remember { mutableStateListOf<Float>() }
    val upSamples = remember { mutableStateListOf<Float>() }

    fun start() {
        if (running) {
            job?.cancel()
            running = false
            phase = Lang.s("已取消", "Cancelled")
            return
        }
        running = true
        result = null
        mbps = 0f
        progress = 0f
        downSamples.clear()
        upSamples.clear()
        job = scope.launch {
            try {
                phase = Lang.s("① 测量延迟…", "1/3 Measuring latency...")
                val lat = SpeedTestEngine.measureLatency(8)
                progress = 0.15f

                phase = Lang.s("② 下载测试（最多 10 MB / 20 秒）…", "2/3 Download (max 10 MB / 20 s)...")
                val downPair = SpeedTestEngine.download(10L * 1024 * 1024) { s, p ->
                    scope.launch {
                        mbps = s.toFloat()
                        downSamples.add(s.toFloat())
                        progress = 0.15f + p * 0.5f
                    }
                }

                phase = Lang.s("③ 上传测试（最多 4 MB / 15 秒）…", "3/3 Upload (max 4 MB / 15 s)...")
                val upPair = SpeedTestEngine.upload(4 * 1024 * 1024) { s, p ->
                    scope.launch {
                        mbps = s.toFloat()
                        upSamples.add(s.toFloat())
                        progress = 0.65f + p * 0.35f
                    }
                }

                result = SpeedResult(
                    lat, downPair.first, upPair.first,
                    10L * 1024 * 1024, 4L * 1024 * 1024,
                    downPair.second, upPair.second
                )
                mbps = downPair.first.toFloat()
                phase = Lang.s("完成（大字为下载结果）", "Done (big number = download)")
                progress = 1f
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                phase = "失败：" + (e.message ?: e.javaClass.simpleName)
            } finally {
                running = false
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(Lang.s("P4 · 网络测速", "P4 · Speed Test")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(18.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(phase, fontSize = 12.sp, color = SpDim)
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        String.format(Locale.US, "%.1f", mbps),
                        fontSize = 52.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (running) accentColor() else textMain()
                    )
                    Text(" Mbps", fontSize = 14.sp, color = SpDim, modifier = Modifier.padding(bottom = 10.dp))
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).padding(top = 12.dp),
                    color = accentColor(),
                    trackColor = Color(0x22FFFFFF)
                )
                Button(
                    onClick = { Haptics.tap(); start() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (running) Color(0xFF3A3F55) else accentColor()
                    ),
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text(if (running) Lang.s("停止", "Stop") else Lang.s("开始测速", "Start"), fontSize = 14.sp, color = onAccent())
                }
                Text(
                    Lang.s("一次最多消耗 14 MB 流量（下载 10 + 上传 4），慢网会在时限内提前结束", "Uses up to 14 MB (10 down + 4 up); slow networks end early."),
                    fontSize = 11.sp,
                    color = SpDim,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
        result?.let { r ->
            item { GroupTitle(Lang.s("本次结果", "Result")) }
            item {
                val rows = mutableListOf(
                    InfoItem("下载", String.format(Locale.US, "%.1f Mbps", r.downMbps)),
                    InfoItem("上传", String.format(Locale.US, "%.1f Mbps", r.upMbps)),
                    InfoItem("延迟 平均", String.format(Locale.US, "%.0f ms", r.latency.avgMs)),
                    InfoItem("延迟 最低", String.format(Locale.US, "%.0f ms", r.latency.minMs)),
                    InfoItem("抖动", String.format(Locale.US, "%.1f ms", r.latency.jitterMs)),
                    InfoItem("失败次数", r.latency.failCount.toString())
                )
                if (r.downCut || r.upCut) {
                    rows += InfoItem("提示", "达到时间上限，按已传输量估算")
                }
                InfoCard(rows)
            }
        }
        if (downSamples.isNotEmpty() || upSamples.isNotEmpty()) {
            item { GroupTitle(Lang.s("速度曲线", "Speed curve")) }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cardBg(RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    if (downSamples.isNotEmpty()) {
                        Text(Lang.s("下载 (Mbps)", "Download (Mbps)"), fontSize = 11.sp, color = textDim())
                        Sparkline(downSamples.toList(), accentColor(), heightDp = 64, unit = " Mbps", labelColor = textDim(), modifier = Modifier.padding(top = 4.dp))
                    }
                    if (upSamples.isNotEmpty()) {
                        Text(Lang.s("上传 (Mbps)", "Upload (Mbps)"), fontSize = 11.sp, color = textDim(), modifier = Modifier.padding(top = 12.dp))
                        Sparkline(upSamples.toList(), accentState.secondary, heightDp = 64, unit = " Mbps", labelColor = textDim(), modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        item { GroupTitle(Lang.s("\u60ac\u6d6e\u7a97", "Overlay")) }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    Lang.s("\u5b9e\u65f6\u7f51\u901f\u60ac\u6d6e\u7a97", "Live speed overlay"),
                    fontSize = 13.sp,
                    color = Color(0xFFE6ECFA)
                )
                Switch(colors = whaleSwitchColors(), 
                    checked = overlayOn,
                    onCheckedChange = { on ->
                        if (on) {
                            if (OverlayManager.canDraw(ctx)) {
                                if (OverlayManager.show(ctx)) overlayOn = true
                            }
                        } else {
                            OverlayManager.hide(ctx)
                            overlayOn = false
                        }
                    }
                )
            }
        }
        item {
            Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(
                    Lang.s("测速节点：Cloudflare（Anycast）。结果受当前 Wi-Fi/蜂窝、宿舍热点与 ISP 影响，仅供参考。", "Node: Cloudflare (Anycast). Results vary by network and ISP."),
                    fontSize = 11.sp,
                    color = SpDim
                )
            }
        }
    }
}