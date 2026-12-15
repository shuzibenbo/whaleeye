package com.dafeiyu.whaleeye

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log

/** 触感反馈：只在支持振幅控制的线性马达上震动，转子马达静默跳过 */
object Haptics {

    private var v: Vibrator? = null
    private var linear = false

    fun init(ctx: Context) {
        v = ctx.getSystemService(Vibrator::class.java)
        linear = v?.hasAmplitudeControl() == true
        WhaleLog.i("Haptics", "init linear=" + linear)
        Log.d("WHALE_HAPTICS", "init linear=" + linear)
    }

    fun available(): Boolean = linear

    /** 轻点：CLICK 预置效果（没有就用 8ms 短震） */
    fun tap() {
        Log.d("WHALE_HAPTICS", "tap called linear=" + linear)
        if (!linear) return
        val vib = v ?: return
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                Log.d("WHALE_HAPTICS", "vibrate EFFECT_CLICK ok")
            } else {
                vib.vibrate(VibrationEffect.createOneShot(8, 80))
            }
        } catch (t: Throwable) { Log.d("WHALE_HAPTICS", "tap error: " + t) }
    }

    /** 滑块到边界：TICK */
    fun edge() {
        if (!linear) return
        val vib = v ?: return
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                vib.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(12, 120))
            }
        } catch (t: Throwable) { }
    }
}
