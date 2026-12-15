package com.dafeiyu.whaleeye

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** 简单折线图：给定数据点画一条线，可带 min/max 标注；点太多时按桶平均降采样 */
@Composable
fun Sparkline(
    data: List<Float>,
    color: Color,
    modifier: Modifier = Modifier,
    heightDp: Int = 80,
    maxPoints: Int = 120,
    showMinMax: Boolean = true,
    unit: String = "",
    labelColor: Color = Color(0xFF7C87A0),
) {
    if (data.isEmpty()) return
    val shown = remember(data, maxPoints) { downsample(data, maxPoints) }
    val min = data.minOrNull() ?: 0f
    val max = data.maxOrNull() ?: 0f
    Column(modifier) {
        if (showMinMax) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("max " + fmt(max) + unit, fontSize = 10.sp, color = labelColor)
                Text("min " + fmt(min) + unit, fontSize = 10.sp, color = labelColor)
            }
        }
        Canvas(Modifier.fillMaxWidth().height(heightDp.dp)) {
            if (shown.size < 2) return@Canvas
            val hi = shown.maxOrNull() ?: 1f
            val lo = shown.minOrNull() ?: 0f
            val range = (hi - lo).coerceAtLeast(0.001f)
            val path = Path()
            shown.forEachIndexed { i, v ->
                val x = i.toFloat() / (shown.size - 1) * size.width
                val y = size.height - (v - lo) / range * size.height
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 2.dp.toPx()))
        }
    }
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
