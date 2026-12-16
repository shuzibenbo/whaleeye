package com.dafeiyu.whaleeye

import dev.chrisbanes.haze.hazeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

val GlassFill = Color(0x8C0B1020)
val GlassBorder = Color(0x33FFFFFF)

/** 全局可观察主题状态：切换后所有 cardBg 自动重组 */
var glassThemeState by mutableStateOf(false)

/** 真模糊（Haze，仅 Android 12+） */
var hazeBlurState by mutableStateOf(false)

/** 低性能模式：离开页面立即释放、只加载前台（默认关） */
var lowPerfState by mutableStateOf(false)

/** haze 开启时页签文字色：天空蓝 */
val HazeTabText = Color(0xFF87CEEB)

/** haze 饱和度百分比（100..200）。Compose 状态：拖滑块时壁纸叠层要实时重组（之前直接读 Prefs → 拖了也不变） */
var hazeSatState by mutableIntStateOf(150)

/** 滚动内容要让给悬浮页签的上下留边（dp）：内容本身仍铺到屏幕边（被蒙版糊掉），但滚动起点/终点在旧线内侧 */
var scrollPadTopDp by mutableIntStateOf(0)
var scrollPadBottomDp by mutableIntStateOf(0)

/** 全局 HazeState（MainActivity 注入） */
var appHazeState: dev.chrisbanes.haze.HazeState? = null

@Composable
fun Modifier.cardBg(shape: Shape): Modifier {
    if (hazeBlurState && Wallpaper.path != null && android.os.Build.VERSION.SDK_INT >= 31) {
        // 饱和度只作用在卡片框内（含 haze 模糊出来的背景、文字）：给卡片自身的绘制层加 ColorMatrix RenderEffect；
        // 框外的壁纸保持原样（不再全屏变艳）
        val sat = hazeSatState
        val satEffect = remember(sat) {
            if (sat == 100) null
            else android.graphics.RenderEffect.createColorFilterEffect(
                android.graphics.ColorMatrixColorFilter(
                    android.graphics.ColorMatrix().apply { setSaturation(sat / 100f) }
                )
            ).asComposeRenderEffect()
        }
        // haze 真玻璃（blur 28dp + 白膜 10% + 1px 亮边）+ 液态玻璃叠层：
        // 斜向高光 / 顶部反光 / 内圈暗边 / 内高光边（照 CSS 版手法，但只在卡片框内）
        var hm: Modifier = this
        if (satEffect != null) hm = hm.graphicsLayer { renderEffect = satEffect }
        hm = hm
            .clip(shape)
            .background(Color(0x1AFFFFFF), shape)
            .border(1.dp, Color(0x88FFFFFF), shape)
            .drawWithContent {
                drawContent()
                val w = size.width
                val h = size.height
                val outline = shape.createOutline(size, layoutDirection, this)
                val path = Path()
                when (outline) {
                    is Outline.Rounded -> path.addRoundRect(outline.roundRect)
                    is Outline.Generic -> path.addPath(outline.path)
                    else -> path.addRect(Rect(0f, 0f, w, h))
                }
                // 斜向高光（左上 → 右下两个亮角，CSS :after 的 45° 白色渐变）
                val glare = Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.40f),
                    0.22f to Color.Transparent,
                    0.78f to Color.Transparent,
                    1f to Color.White.copy(alpha = 0.32f),
                    start = Offset(0f, 0f), end = Offset(w, h)
                )
                clipPath(path) { drawPath(path, glare) }
                // 顶部反光（倒影感）
                val topGlare = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.16f),
                    1f to Color.Transparent,
                    startY = 0f, endY = h * 0.45f
                )
                clipPath(path) { drawRect(brush = topGlare, size = size) }
                // 内圈暗边（折射暗环，≈ CSS :before 的模糊黑边）
                drawPath(path, Color.Black.copy(alpha = 0.42f), style = Stroke(width = 4.dp.toPx()))
                // 内高光边：对角亮、中间淡（≈ CSS 四角 inset 白色高光阴影）
                val rim = Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.95f),
                    0.32f to Color.White.copy(alpha = 0.10f),
                    0.68f to Color.White.copy(alpha = 0.10f),
                    1f to Color.White.copy(alpha = 0.90f),
                    start = Offset(0f, 0f), end = Offset(w, h)
                )
                drawPath(path, rim, style = Stroke(width = 2.2.dp.toPx()))
            }
        appHazeState?.let { hs -> hm = hm.hazeEffect(hs, dev.chrisbanes.haze.HazeStyle(tints = emptyList(), blurRadius = 28.dp)) }
        return hm
    }
    val b = accentState.secondary
    var m = if (glassThemeState) {
        val c = Color(b.red * 0.22f + 0.03f, b.green * 0.22f + 0.04f, b.blue * 0.22f + 0.08f, 0.72f)
        this.background(c, shape).border(1.dp, GlassBorder, shape)
    } else {
        val c = Color(b.red * 0.16f + 0.03f, b.green * 0.16f + 0.05f, b.blue * 0.16f + 0.10f, 1f)
        this.background(c, shape)
    }
    return m
}

enum class Accent(
    val key: String,
    val labelZh: String,
    val color: Color,
    val secondary: Color,
) {
    NAVY_MUSTARD("navy_mustard", "藏蓝+芥末黄", Color(0xFF1E3A5F), Color(0xFFE0C36A)),
    SKY_LAVENDER("sky_lavender", "天蓝+淡紫", Color(0xFF5B9DFF), Color(0xFFB8A1FF)),
    MINT_CORAL("mint_coral", "薄荷绿+珊瑚橙", Color(0xFF4ADE80), Color(0xFFFF8A65)),
    LAVENDER_SAGE("lavender_sage", "薰衣草紫+鼠尾草绿", Color(0xFFB39DDB), Color(0xFF9CCC65)),
    BLACK_ORANGE("black_orange", "黑+暖橙", Color(0xFF1A1A1A), Color(0xFFFFA726)),
    CREAM_BROWN("cream_brown", "米白+棕褐", Color(0xFFF5F0E1), Color(0xFF8D6E63)),
}

var accentState by mutableStateOf(Accent.CREAM_BROWN)

/** 主色上的文字颜色：亮底用深字，暗底用白字 */
@Composable
fun onAccent(): Color {
    val c = accentColor()
    val lum = 0.299 * c.red + 0.587 * c.green + 0.114 * c.blue
    return if (lum > 0.55) Color(0xFF12142A) else Color.White
}

/** haze 开启时卡片变白，文字改深色；否则浅色文字 */
@Composable fun textMain(): Color = if (hazeBlurState && Wallpaper.path != null) Color(0xFF1A2233) else Color(0xFFE6ECFA)
@Composable fun textDim(): Color = if (hazeBlurState && Wallpaper.path != null) Color(0xFF4A5568) else Color(0xFF7C87A0)
@Composable fun textDim2(): Color = if (hazeBlurState && Wallpaper.path != null) Color(0xFF3D4A5C) else Color(0xFF6E7C99)

// ---- haze 定制主题色 ----
val HazeWhiteTrans = Color(0xB3FFFFFF)
val HazeWhite = Color(0xFFF2F4FF)
val HazeCyan = Color(0xFF22D3EE)
val HazeDeepBlue = Color(0xFF87C0CA)
val HazeSliderOff = Color(0xFF9AA3B2)

@Composable fun accentColor(): Color = if (hazeBlurState) HazeCyan else accentState.color

/** 滑块配色：同步主题色（haze 开时用 haze 主题色） */
@Composable
fun whaleSliderColors() = androidx.compose.material3.SliderDefaults.colors(
    thumbColor = accentColor(),
    activeTrackColor = accentColor(),
    inactiveTrackColor = if (hazeBlurState) Color(0x66FFFFFF) else Color(0x333A4A6A),
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent
)

@Composable
fun whaleSwitchColors() = androidx.compose.material3.SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    uncheckedThumbColor = Color.White,
    checkedTrackColor = if (hazeBlurState) HazeCyan else accentState.color,
    uncheckedTrackColor = if (hazeBlurState) HazeSliderOff else Color(0xFF3A3F55),
    checkedBorderColor = Color.Transparent,
    uncheckedBorderColor = Color.Transparent
)

/** 次要按钮底色：haze 开启时深海蓝 */
@Composable fun secondaryBtnColor(): Color = if (hazeBlurState) HazeDeepBlue else Color(0xFF2A3350)

@Composable fun onSecondaryBtn(): Color { val c = secondaryBtnColor(); val lum = 0.299f*c.red + 0.587f*c.green + 0.114f*c.blue; return if (lum > 0.55f) Color(0xFF12142A) else Color.White }
