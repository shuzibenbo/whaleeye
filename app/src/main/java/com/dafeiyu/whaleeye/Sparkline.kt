package com.dafeiyu.whaleeye

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 折线图：自动范围 + 网格 + 刻度（数值随数据大小变化）+ 点击显示该点数值。
 *
 * 传 times（与 data 等长的毫秒时间戳）+ windowMs：逐点原样画（每 0.5s 一个点，像微星小飞机那样保留全部锯齿，
 * 不平均、不抹平）；点太多（>4000）才按固定时间桶取 min/max 两点（保留尖峰）。x 轴按时间映射，旧点不会重排。
 * 不传 times（测速页曲线）走数量分桶。
 * 点击不消费拖动，不挡左右滑页。
 */
@Composable
fun Sparkline(
    data: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    heightDp: Int = 90,
    maxPoints: Int = 120,
    unit: String = "",
    labelColor: Color = Color(0xFF7C87A0),
    gridColor: Color = labelColor.copy(alpha = 0.22f),
    times: List<Long>? = null,
    windowMs: Long = 0L,
) {
    if (data.isEmpty()) return
    val timeMode = times != null && times.size == data.size && windowMs > 0L
    val pts: List<SparkPt> = remember(data, times, windowMs, maxPoints) {
        if (timeMode) timePoints(data, times!!, windowMs, maxPoints) else indexBuckets(data, maxPoints)
    }
    if (pts.isEmpty()) return
    val hi = pts.maxOf { it.v }
    val lo = pts.minOf { it.v }
    val pad = if (hi == lo) (if (hi == 0f) 1f else abs(hi) * 0.05f) else 0f
    // 有起伏时把上下界向外取整到 0.1：正在填的桶均值在 60.04↔60.06 之间抖时，刻度不会在 60.0↔60.1 来回跳
    val top = if (pad != 0f) hi + pad else ceil(hi * 10f) / 10f
    val bot = if (pad != 0f) lo - pad else floor(lo * 10f) / 10f
    val mid = (top + bot) / 2f

    var selIdx by remember { mutableStateOf<Int?>(null) }
    var selVal by remember { mutableStateOf<Float?>(null) }

    val leftPad = 40.dp
    val rightPad = 4.dp
    val vPad = 4.dp
    val measurer = rememberTextMeasurer()
    val axisStyle = TextStyle(color = labelColor, fontSize = 9.sp)

    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .pointerInput(pts) {
                    detectTapGestures { pos ->
                        if (pts.isEmpty()) return@detectTapGestures
                        val lp = leftPad.toPx()
                        val pw = (size.width - lp - rightPad.toPx()).coerceAtLeast(1f)
                        val f = ((pos.x - lp) / pw).coerceIn(0f, 1f)
                        val idx = pts.indices.minByOrNull { abs(pts[it].pos - f) } ?: 0
                        selIdx = idx
                        selVal = pts[idx].v
                    }
                }
        ) {
            val lp = leftPad.toPx()
            val rp = rightPad.toPx()
            val topPx = vPad.toPx()
            val bottomPx = size.height - vPad.toPx()
            val plotW = (size.width - lp - rp).coerceAtLeast(1f)
            val plotH = (bottomPx - topPx).coerceAtLeast(1f)
            val range = (top - bot).coerceAtLeast(0.0001f)

            fun yOf(v: Float): Float = bottomPx - (v - bot) / range * plotH
            fun xOf(pt: SparkPt): Float = lp + pt.pos.coerceIn(0f, 1f) * plotW

            // 横向网格 + 纵轴刻度（上 / 中 / 下），数字随数据范围变化
            for (v in listOf(top, mid, bot)) {
                val y = yOf(v)
                drawLine(gridColor, Offset(lp, y), Offset(lp + plotW, y), strokeWidth = 1f)
                val layout = measurer.measure(fmt(v), style = axisStyle)
                val ty = (y - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height.toFloat())
                drawText(layout, topLeft = Offset(0f, ty))
            }
            // 纵向网格
            for (k in 1..3) {
                val x = lp + plotW * k / 4f
                drawLine(gridColor, Offset(x, topPx), Offset(x, bottomPx), strokeWidth = 1f)
            }

            if (pts.size >= 2) {
                val path = Path()
                pts.forEachIndexed { i, pt ->
                    val x = xOf(pt)
                    val y = yOf(pt.v)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
            }
            // 只有一个点时也画个点，别让图空空如也
            if (pts.size == 1) {
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(xOf(pts[0]), yOf(pts[0].v)))
            }

            val si = selIdx
            if (si != null && si in pts.indices) {
                val sx = xOf(pts[si])
                val sy = yOf(pts[si].v)
                drawLine(color.copy(alpha = 0.6f), Offset(sx, topPx), Offset(sx, bottomPx), strokeWidth = 1.dp.toPx())
                drawCircle(Color.White, radius = 4.5.dp.toPx(), center = Offset(sx, sy))
                drawCircle(color, radius = 3.dp.toPx(), center = Offset(sx, sy))
            }
        }
        val sv = selVal
        if (sv != null) {
            Text(
                Lang.s("选中点：", "Selected: ") + fmt(sv) + unit,
                fontSize = 10.sp,
                color = labelColor,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

private data class SparkPt(val pos: Float, val v: Float)

/**
 * 时间戳模式：逐点原样画（每 0.5s 一个点，不平均 → 115.2→120 这种波动能看清）。
 * 只有超过 RAW_LIMIT 个点时才按固定时间桶取 min/max 两点（保留尖峰，不抹平）。
 */
private const val RAW_LIMIT = 4000

private fun timePoints(data: List<Float>, times: List<Long>, windowMs: Long, maxPoints: Int): List<SparkPt> {
    val n = data.size
    val firstT = times.first()
    val lastT = times.last()
    val left = maxOf(lastT - windowMs, firstT)
    val span = (lastT - left).coerceAtLeast(1L).toFloat()
    fun posOf(t: Long): Float = ((t - left) / span).coerceIn(0f, 1f)
    if (n <= RAW_LIMIT) {
        val out = ArrayList<SparkPt>(n)
        for (i in 0 until n) out.add(SparkPt(posOf(times[i]), data[i]))
        return out
    }
    val bucketMs = (windowMs / maxPoints.coerceAtLeast(2)).coerceAtLeast(1000L)
    val out = ArrayList<SparkPt>()
    var i = 0
    while (i < n) {
        val b = Math.floorDiv(times[i], bucketMs)
        var lo = data[i]; var hi = data[i]
        var loT = times[i]; var hiT = times[i]
        var j = i
        while (j < n && Math.floorDiv(times[j], bucketMs) == b) {
            val v = data[j]
            if (v < lo) { lo = v; loT = times[j] }
            if (v > hi) { hi = v; hiT = times[j] }
            j++
        }
        if (hiT < loT) {
            out.add(SparkPt(posOf(hiT), hi)); out.add(SparkPt(posOf(loT), lo))
        } else {
            out.add(SparkPt(posOf(loT), lo)); out.add(SparkPt(posOf(hiT), hi))
        }
        i = j
    }
    return out
}

/** 没有时间戳时（测速曲线）按数量分桶 */
private fun indexBuckets(data: List<Float>, maxPoints: Int): List<SparkPt> {
    val vals = downsample(data, maxPoints)
    val n = vals.size
    return vals.mapIndexed { i, v -> SparkPt(if (n <= 1) 1f else i.toFloat() / (n - 1), v) }
}

private fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)

private fun downsample(data: List<Float>, maxPoints: Int): List<Float> {
    if (data.size <= maxPoints || maxPoints < 2) return data
    val out = ArrayList<Float>(maxPoints)
    val step = data.size.toFloat() / maxPoints
    for (i in 0 until maxPoints) {
        val start = (i * step).toInt()
        val end = ((i + 1) * step).toInt().coerceAtMost(data.size).coerceAtLeast(start + 1)
        var sum = 0f
        var n = 0
        for (j in start until end) { sum += data[j]; n++ }
        if (n > 0) out.add(sum / n)
    }
    return out
}