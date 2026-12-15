package com.dafeiyu.whaleeye.fps

import android.content.Context
import com.dafeiyu.whaleeye.Prefs
import com.dafeiyu.whaleeye.overlay.OverlayManager

/**
 * 兼容层：原来的帧率悬浮窗现在统一交给 [OverlayManager]。
 * 这样 P5 页的调用代码完全不用改，同时 P4 页也能共用同一个悬浮窗。
 */
class FpsOverlay(private val context: Context) {

    fun canDraw(): Boolean = OverlayManager.canDraw(context)

    fun show(): Boolean {
        Prefs.setOverlayFps(context, true)
        return OverlayManager.show(context)
    }

    /** 帧率由 OverlayManager 内部自己统计，这里保留接口以兼容旧调用 */
    @Suppress("UNUSED_PARAMETER")
    fun update(fps: Float) = Unit

    fun hide() = OverlayManager.hide()
}