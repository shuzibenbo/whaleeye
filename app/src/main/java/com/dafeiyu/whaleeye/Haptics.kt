package com.dafeiyu.whaleeye

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

/** 触感反馈：只在支持振幅控制的线性马达上震动（转子马达静默跳过）；设置里可总关闭 */
object Haptics {

    private var v: Vibrator? = null
    private var appCtx: Context? = null
    private var linear = false
    private var lastTickAt = 0L

    /** 滑块步进触感的最短间隔：越短越密、越长越省；60ms 拖快时也就“哒哒哒”不至于嗡嗡嗡 */
    private const val TICK_COOLDOWN_MS = 60L

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        v = ctx.getSystemService(Vibrator::class.java)
        linear = v?.hasAmplitudeControl() == true
        WhaleLog.i("Haptics", "init linear=" + linear)
        Log.d("WHALE_HAPTICS", "init linear=" + linear)
    }

    fun available(): Boolean = linear

    /** 总开关：线性马达 + 设置里没关 */
    fun enabled(): Boolean = linear && (appCtx?.let { Prefs.hapticsEnabled(it) } ?: true)

    /** 轻点：CLICK 预置效果（没有就用 8ms 短震） */
    fun tap() {
        if (!enabled()) return
        val vib = v ?: return
        Log.d("WHALE_HAPTICS", "tap")
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(8, 80))
            }
        } catch (t: Throwable) { Log.d("WHALE_HAPTICS", "tap error: " + t) }
    }

    /** 滑块步进 / 边缘：TICK；60ms 内只响一次 */
    fun tick() {
        if (!enabled()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastTickAt < TICK_COOLDOWN_MS) return
        lastTickAt = now
        val vib = v ?: return
        Log.d("WHALE_HAPTICS", "tick")
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(10, 100))
            }
        } catch (t: Throwable) { }
    }

    /** 旧接口：滑块到边界，保留兼容（走 tick） */
    fun edge() = tick()
}

/**
 * 列表/页面滚到顶或底再无路可走时，给一次和点击同款的小震动。
 * 靠 NestedScrollConnection 看“没被消费掉的滚动量”：available.y > 0 是顶部再往下拉，< 0 是底部再往上推。
 * 触发后锁定该方向，等反向滚动（离开边缘）再解锁，避免一直震。
 */
class EdgeHapticConnection : NestedScrollConnection {
    private var armedTop = true
    private var armedBottom = true
    private var lastAt = 0L

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput) {
            if (consumed.y > 0.5f) armedBottom = true
            if (consumed.y < -0.5f) armedTop = true
            if (available.y > 0.5f && armedTop) {
                armedTop = false
                fire()
            } else if (available.y < -0.5f && armedBottom) {
                armedBottom = false
                fire()
            }
        }
        return Offset.Zero
    }

    private fun fire() {
        val now = SystemClock.uptimeMillis()
        if (now - lastAt < 120L) return
        lastAt = now
        Haptics.tap()
    }
}

@Composable
fun rememberEdgeHaptic(): NestedScrollConnection = remember { EdgeHapticConnection() }
