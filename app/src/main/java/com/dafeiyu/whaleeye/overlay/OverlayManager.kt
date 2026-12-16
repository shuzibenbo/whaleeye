package com.dafeiyu.whaleeye.overlay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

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
import com.dafeiyu.whaleeye.PerfProvider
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
    private var sfFps = 0f
    private var low1 = 0f
    private var cpuPct = 0f
    private var cpuPrev: LongArray? = null
    private var lastRx = 0L
    private var lastTx = 0L
    private var lastTick = 0L
    private val sfStream = PerfProvider.SfStream()

    private var fpsText: TextView? = null
    private var sfText: TextView? = null
    private var low1Text: TextView? = null
    private var netText: TextView? = null
    private var sigText: TextView? = null
    private var tempText: TextView? = null
    private var socText: TextView? = null
    private var cpuText: TextView? = null
    private var memText: TextView? = null

    private const val COLOR_FPS = 0xFF7CFFB2.toInt()
    private const val COLOR_SF = 0xFF7CFFB2.toInt()
    private const val COLOR_LOW1 = 0xFF6BE3FF.toInt()
    private const val COLOR_NET = 0xFF9B8CFF.toInt()
    private const val COLOR_SIG = 0xFFFFC46B.toInt()
    private const val COLOR_TEMP = 0xFFFF9F6B.toInt()
    private const val COLOR_SOC = 0xFFFFB86B.toInt()
    private const val COLOR_CPU = 0xFFFF7B7B.toInt()
    private const val COLOR_MEM = 0xFFB8E986.toInt()

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Compose 可观察的显示状态（总开关 UI 用它同步） */
    var showing by mutableStateOf(false)
        private set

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
        val showSf = Prefs.overlaySf(context)
        val showNet = Prefs.overlayNet(context)
        val showSig = Prefs.overlaySignal(context)
        val showLow1 = Prefs.overlayLow1(context)
        val showTemp = Prefs.overlayTemp(context)
        val showSoc = Prefs.overlaySoc(context)
        val showCpu = Prefs.overlayCpu(context)
        val showMem = Prefs.overlayMem(context)
        val twoCol = Prefs.overlayTwoCol(context)

        fun line(color: Int): TextView = TextView(context).apply {
            setTextColor(color)
            textSize = Prefs.overlayTextSize(context).toFloat()
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlignment = if (Prefs.overlayAlignEnd(context))
                android.view.View.TEXT_ALIGNMENT_VIEW_END else android.view.View.TEXT_ALIGNMENT_VIEW_START
            setPadding(0, 2, 0, 2)
        }

        val items = ArrayList<TextView>()
        if (showFps) fpsText = line(COLOR_FPS).also { it.text = "-- Hz"; items.add(it) }
        if (showSf) sfText = line(COLOR_SF).also { it.text = "-- fps"; items.add(it) }
        if (showLow1) low1Text = line(COLOR_LOW1).also { it.text = "1%L -- fps"; items.add(it) }
        if (showNet) netText = line(COLOR_NET).also { it.text = "↓ 0B/s  ↑ 0B/s"; items.add(it) }
        if (showSig) sigText = line(COLOR_SIG).also { it.text = "-- dBm"; items.add(it) }
        if (showTemp) tempText = line(COLOR_TEMP).also { it.text = "--.-°C"; items.add(it) }
        if (showSoc) socText = line(COLOR_SOC).also { it.text = "SOC --.-°C"; items.add(it) }
        if (showCpu) cpuText = line(COLOR_CPU).also { it.text = "CPU --%"; items.add(it) }
        if (showMem) memText = line(COLOR_MEM).also { it.text = "MEM --%"; items.add(it) }

        if (items.isEmpty()) return false
        // 排版：单列或双列（两列并排；wrap_content 宽 + 单行，避免 weight 在 wrap_content 窗口里把文字挤折行）
        if (twoCol && items.size > 1) {
            items.forEach { it.isSingleLine = true }
            var i = 0
            while (i < items.size) {
                val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(items[i], LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = 36 })
                if (i + 1 < items.size) {
                    row.addView(items[i + 1], LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                }
                box.addView(row)
                i += 2
            }
        } else {
            items.forEach { box.addView(it) }
        }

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
        showing = true
            lp = params
            startTicker(context)
            Prefs.setOverlayEnabled(context, true)
            true
        } catch (t: Throwable) {
            root = null; wm = null; lp = null
        showing = false
            false
        }
    }

    private fun startTicker(context: Context) {
        monitor?.stop()
        low1 = 0f
        sfFps = 0f
        cpuPct = 0f
        cpuPrev = null
        sfStream.reset()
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
        if (fpsText != null) fpsText?.text = String.format(Locale.US, "%.0f Hz", fps)
        if (sfText != null || low1Text != null) {
            // 真帧率/1%Low 走 SurfaceFlinger（需要 Shizuku）→ 后台线程取，别卡主线程
            Thread {
                val ts = try { PerfProvider.presentTimes(context) } catch (t: Throwable) { null }
                if (ts != null) {
                    val sfv = sfStream.feed(ts)
                    val l1 = sfStream.low1()
                    handler?.post {
                        if (sfv != null) { sfFps = sfv; sfText?.text = String.format(Locale.US, "%.1f fps", sfFps) }
                        if (l1 > 0f) { low1 = l1; low1Text?.text = "1%L " + String.format(Locale.US, "%.1f", l1) + " fps" }
                    }
                }
            }.start()
        }
        if (cpuText != null) {
            Thread {
                val cur = try { PerfProvider.cpuTimes() } catch (t: Throwable) { null }
                val pct = PerfProvider.cpuPct(cpuPrev, cur)
                if (cur != null) cpuPrev = cur
                if (pct != null) handler?.post { cpuPct = pct; cpuText?.text = "CPU " + String.format(Locale.US, "%.0f%%", pct) }
            }.start()
        }
        if (memText != null) {
            val mu = PerfProvider.memUsage(context)
            memText?.text = if (mu != null) "MEM " + String.format(Locale.US, "%.0f%%", mu) else "MEM --%"
        }
        if (tempText != null) {
            val tp = PerfProvider.batteryTemp(context)
            tempText?.text = if (tp != null) String.format(Locale.US, "%.1f°C", tp) else "--.-°C"
        }
        if (socText != null) {
            Thread {
                val st = try { PerfProvider.socTemp() } catch (t: Throwable) { null }
                if (st != null) handler?.post { socText?.text = "SOC " + String.format(Locale.US, "%.1f°C", st) }
            }.start()
        }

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
        fpsText = null; sfText = null; low1Text = null; netText = null; sigText = null; tempText = null; socText = null; cpuText = null; memText = null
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