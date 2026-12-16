package com.dafeiyu.whaleeye

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * 内容区上下边缘的「渐变模糊 + 淡出」：靠屏幕边缘越近越糊、越透明（直至透出壁纸/背景），
 * 不再是一条硬线把滚动内容一刀切。
 * 只在开启 haze 模糊时启用（默认关，省性能）；需要 AGSL RuntimeShader（Android 13+ / API 33），
 * 低版本或 shader 失败时自动退化为无效果。
 */
@Composable
fun Modifier.edgeBlur(enabled: Boolean, top: Dp = 96.dp, bottom: Dp = 112.dp, maxRadius: Dp = 30.dp): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < 33) return this
    val density = LocalDensity.current
    var sz by remember { mutableStateOf(IntSize.Zero) }
    val eff = remember(sz, top, bottom, maxRadius) {
        if (sz.width <= 1 || sz.height <= 1) null
        else runCatching {
            val sh = android.graphics.RuntimeShader(EDGE_BLUR_AGSL)
            sh.setFloatUniform("size", sz.width.toFloat(), sz.height.toFloat())
            sh.setFloatUniform("zoneTop", with(density) { top.toPx() })
            sh.setFloatUniform("zoneBottom", with(density) { bottom.toPx() })
            sh.setFloatUniform("maxR", with(density) { maxRadius.toPx() })
            android.graphics.RenderEffect.createRuntimeShaderEffect(sh, "content").asComposeRenderEffect()
        }.onFailure { android.util.Log.w("WHALE_DBG", "edgeBlur shader failed: " + it) }.getOrNull()
    }
    return this.onSizeChanged { sz = it }.graphicsLayer { renderEffect = eff }
}

private const val EDGE_BLUR_AGSL = """
uniform shader content;
uniform float2 size;
uniform float zoneTop;
uniform float zoneBottom;
uniform float maxR;
half4 main(float2 p) {
    float depth = 1.0;
    if (p.y < zoneTop) depth = p.y / zoneTop;
    if (p.y > size.y - zoneBottom) depth = min(depth, (size.y - p.y) / zoneBottom);
    if (depth >= 1.0) return content.eval(p);
    float f = clamp(depth, 0.0, 1.0);
    float r = maxR * (1.0 - f);
    float fade = f * f * (3.0 - 2.0 * f);
    float2 hi = size - float2(1.0, 1.0);
    half4 acc = content.eval(p);
    float wsum = 1.0;
    for (int i = 0; i < 8; i++) {
        float a = float(i) * 0.7853982 + 0.19;
        float2 q = clamp(p + float2(cos(a), sin(a)) * (r * 0.5), float2(0.0), hi);
        acc += content.eval(q);
        wsum += 1.0;
    }
    for (int j = 0; j < 12; j++) {
        float a2 = float(j) * 0.5235988;
        float2 q2 = clamp(p + float2(cos(a2), sin(a2)) * r, float2(0.0), hi);
        acc += content.eval(q2);
        wsum += 1.0;
    }
    half4 res = acc / wsum;
    res *= fade;
    return res;
}
"""