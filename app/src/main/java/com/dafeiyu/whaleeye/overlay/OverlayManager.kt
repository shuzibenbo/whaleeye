package com.dafeiyu.whaleeye.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.net.TrafficStats
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.dafeiyu.whaleeye.Prefs
import com.dafeiyu.whaleeye.WhaleLog
import com.dafeiyu.whaleeye.fps.FpsMonitor
import java.util.Locale

/**
 * 统一悬浮窗：帧率 / 实时网速 / 信号强度，三行可独立开关，可拖拽，位置持久化。
 * 样式参考 MSI Afterburner：半透明黑底 + 等宽字体 + 紧凑单行。
 */
object OverlayManager {

    private var wm: WindowManager? = null
    private var root: LinearLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var handler: Handler? = null
    private var monitor: FpsMonitor? = null

    private var fps = 0f
    private var lastRx = 0L
    private var lastTx = 0L
    private var lastTick = 0L

    private var fpsText: TextView? = null
    private var netText: TextView? = null
    private var sigText: TextView? = null

    private const val COLOR_FPS = 0xFF7CFFB2.toInt()
    private const val COLOR_NET = 0xFF9B8CFF.toInt()
    private const val COLOR_SIG = 0xFFFFC46B.toInt()

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = root != null

    fun show(context: Context): Boolean {
        if (root != null) return true
        if (!canDraw(context)) return false
        val manager = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return false

        val alpha = Prefs.overlayAlpha(context)
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(alpha * 255 / 100, 0x12, 0x14, 0x20))
            setPadding(22, 14, 22, 14)
        }

        val showFps = Prefs.overlayFps(context)
        val showNet = Prefs.overlayNet(context)
        val showSig = Prefs.overlaySignal(context)

        fun line(color: Int): TextView = TextView(context).apply {
            setTextColor(color)
            textSize = Prefs.overlayTextSize(context).toFloat()
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlignment = if (Prefs.overlayAlignEnd(context))
                android.view.View.TEXT_ALIGNMENT_VIEW_END else android.view.View.TEXT_ALIGNMENT_VIEW_START
            setPadding(0, 2, 0, 2)
        }

        if (showFps) { fpsText = line(COLOR_FPS).also { it.text = "-- FPS"; box.addView(it) } }
        if (showNet) { netText = line(COLOR_NET).also { it.text = "↓ 0B/s  ↑ 0B/s"; box.addView(it) } }
        if (showSig) { sigText = line(COLOR_SIG).also { it.text = "-- dBm"; box.addView(it) } }

        if (box.childCount == 0) return false

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (android.os.Build.VERSION.SDK_INT >= 26)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or (if (Prefs.overlayAlignEnd(context)) Gravity.END else Gravity.START)
            x = Prefs.overlayX(context)
            y = Prefs.overlayY(context)
        }

        var locked = Prefs.overlayLocked(context)
        box.isLongClickable = true
        box.setOnLongClickListener {
            locked = !locked
            Prefs.setOverlayLocked(context, locked)
            applyLockFlag(manager, box, params, locked)
        WhaleLog.i("Overlay", "locked -> " + locked)
            runCatching {
                fpsText?.let { tv -> tv.text = if (locked) "LOCKED" else tv.text }
            }
            true
        }
        // 启动时如果已锁定，也要穿透
        applyLockFlag(manager, box, params, locked)

        var downX = 0f
        var downY = 0f
        var originX = 0
        var originY = 0
        box.setOnTouchListener { _, ev ->
            if (locked) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    originX = params.x; originY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt()
                    params.x = if (Prefs.overlayAlignEnd(context)) originX - dx else originX + dx
                    params.y = originY + (ev.rawY - downY).toInt()
                    runCatching { manager.updateViewLayout(box, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    Prefs.setOverlayPos(context, params.x, params.y)
                    true
                }
                else -> false
            }
        }

        return try {
            manager.addView(box, params)
            wm = manager
            root = box
            lp = params
            startTicker(context)
            Prefs.setOverlayEnabled(context, true)
            true
        } catch (t: Throwable) {
            root = null; wm = null; lp = null
            false
        }
    }

    private fun startTicker(context: Context) {
        monitor?.stop()
        monitor = if (fpsText != null) FpsMonitor { value -> fps = value }.also { it.start() } else null
        lastRx = TrafficStats.getTotalRxBytes()
        lastTx = TrafficStats.getTotalTxBytes()
        lastTick = System.currentTimeMillis()
        val h = Handler(Looper.getMainLooper())
        handler = h
        h.post(object : Runnable {
            override fun run() {
                if (root == null) return
                refresh(context)
                h.postDelayed(this, 1000)
            }
        })
    }

    private fun refresh(context: Context) {
        fpsText?.text = String.format(Locale.US, "%.0f FPS", fps)

        if (netText != null) {
            val rx = TrafficStats.getTotalRxBytes()
            val tx = TrafficStats.getTotalTxBytes()
            val now = System.currentTimeMillis()
            val dt = ((now - lastTick).coerceAtLeast(1)) / 1000.0
            val rxRate = ((rx - lastRx).coerceAtLeast(0)) / dt
            val txRate = ((tx - lastTx).coerceAtLeast(0)) / dt
            lastRx = rx; lastTx = tx; lastTick = now
            netText?.text = "↓ " + speed(rxRate) + "  ↑ " + speed(txRate)
        }

        if (sigText != null) {
            val rssi = try {
                val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wifi?.connectionInfo?.rssi ?: -99
            } catch (t: Throwable) {
                -99
            }
            val shown = if (rssi <= -99 || rssi >= 0) -99 else rssi
            sigText?.text = shown.toString() + " dBm"
        }
    }

    private fun speed(bytesPerSec: Double): String = when {
        bytesPerSec >= 1024 * 1024 -> String.format(Locale.US, "%.1fMB/s", bytesPerSec / 1024 / 1024)
        bytesPerSec >= 1024 -> String.format(Locale.US, "%.0fKB/s", bytesPerSec / 1024)
        else -> String.format(Locale.US, "%.0fB/s", bytesPerSec)
    }

    fun hide(context: Context? = null) {
        context?.let { Prefs.setOverlayEnabled(it, false) }
        handler?.removeCallbacksAndMessages(null)
        handler = null
        monitor?.stop()
        monitor = null
        fpsText = null; netText = null; sigText = null
        runCatching { root?.let { v -> wm?.removeView(v) } }
        root = null; wm = null; lp = null
    }

    fun resetPosition(context: Context) {
        Prefs.resetOverlayPos(context)
        applyCurrentPrefs(context)
    }

    /** 锁定时加 FLAG_NOT_TOUCHABLE：点击穿透到下层 App，不再挡手 */
    private fun applyLockFlag(manager: WindowManager, view: android.view.View, params: WindowManager.LayoutParams, locked: Boolean) {
        params.flags = if (locked) {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        runCatching { manager.updateViewLayout(view, params) }
    }

    /** 横竖屏切换后重新应用位置与对齐，避免悬浮窗跑到屏幕外 */
    fun onOrientationChanged(context: Context) {
        applyCurrentPrefs(context)
    }

    private fun applyCurrentPrefs(context: Context) {
        val params = lp ?: return
        val manager = wm ?: return
        val view = root ?: return
        params.gravity = Gravity.TOP or (if (Prefs.overlayAlignEnd(context)) Gravity.END else Gravity.START)
        params.x = Prefs.overlayX(context)
        params.y = Prefs.overlayY(context)
        runCatching { manager.updateViewLayout(view, params) }
    }
}