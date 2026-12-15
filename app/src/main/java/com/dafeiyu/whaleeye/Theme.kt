package com.dafeiyu.whaleeye

import dev.chrisbanes.haze.hazeEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

val GlassFill = Color(0x8C0B1020)
val GlassBorder = Color(0x33FFFFFF)

/** 全局可观察主题状态：切换后所有 cardBg 自动重组 */
var glassThemeState by mutableStateOf(false)

/** 真模糊（Haze，仅 Android 12+） */
var hazeBlurState by mutableStateOf(false)

/** 全局 HazeState（MainActivity 注入） */
var appHazeState: dev.chrisbanes.haze.HazeState? = null

@Composable
fun Modifier.cardBg(shape: Shape): Modifier {
    if (hazeBlurState && Wallpaper.path != null && android.os.Build.VERSION.SDK_INT >= 31) {
        // haze 真玻璃：blur 28dp + 白膜 10% + 1px 亮边 #fff8
        var hm: Modifier = this
            .clip(shape)
            .background(Color(0x1AFFFFFF), shape)
            .border(1.dp, Color(0x88FFFFFF), shape)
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
