package com.dafeiyu.whaleeye

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.dafeiyu.whaleeye.fps.FpsMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PerfSample(val at: Long, val value: Float)

enum class PerfMetric { FPS, SF, TEMP, BATT, CPU, MEM }

/**
 * 性能统计（App 级）。每项一把锁（默认全关，Prefs 持久化）：勾选才开始统计该项，取消就停并清掉该项数据。
 * 各项独立起止 → 数据不同步；点「重新统计数据」一次性清空，同步起跑。
 *   FPS  = 屏幕刷新率（Choreographer）
 *   SF   = 帧率（SurfaceFlinger 真实帧率 + 1% Low —— 1% Low 用真实帧间隔算，跟这一项共享锁）
 *   TEMP = 温度（电池 + SOC） / BATT = 电池电量 / CPU = CPU 占用率 / MEM = 内存占用率
 */
object PerfStats {

    var windowMinutes by mutableIntStateOf(15)
    var fps by mutableFloatStateOf(0f)          // 屏幕刷新率（Choreographer）
    var low1Fps by mutableFloatStateOf(0f)      // 1% Low 帧率（真实帧间隔里最慢 1% 的平均）
    var sfFps by mutableStateOf<Float?>(null)   // 帧率（SurfaceFlinger 真实帧率）
    var battTemp by mutableStateOf<Float?>(null)
    var socTemp by mutableStateOf<Float?>(null)
    var battPct by mutableStateOf<Int?>(null)
    var cpuPct by mutableStateOf<Float?>(null)
    var memPct by mutableStateOf<Float?>(null)

    val fpsSamples = mutableStateListOf<PerfSample>()
    val sfSamples = mutableStateListOf<PerfSample>()
    val battTempSamples = mutableStateListOf<PerfSample>()
    val battPctSamples = mutableStateListOf<PerfSample>()
    val cpuSamples = mutableStateListOf<PerfSample>()
    val memSamples = mutableStateListOf<PerfSample>()

    // 每项一把锁（Compose 状态 + Prefs 持久化，默认关）
    var fpsOn by mutableStateOf(false)
    var sfOn by mutableStateOf(false)
    var tempOn by mutableStateOf(false)
    var battOn by mutableStateOf(false)
    var cpuOn by mutableStateOf(false)
    var memOn by mutableStateOf(false)

    private var appCtx: Context? = null
    private var scope: CoroutineScope? = null
    private var perfVisible = false

    private var monitor: FpsMonitor? = null
    private var fpsActive = false
    private var fpsToken = 0
    private var sfJob: Job? = null
    private var sfToken = 0
    private var sfStream: PerfProvider.SfStream? = null
    private var tempJob: Job? = null
    private var tempToken = 0
    private var battJob: Job? = null
    private var battToken = 0
    private var cpuJob: Job? = null
    private var cpuToken = 0
    private var memJob: Job? = null
    private var memToken = 0

    fun init(ctx: Context) {
        android.util.Log.d("WHALE_DBG", "PerfStats.init first=" + (appCtx == null))
        if (appCtx == null) {
            appCtx = ctx.applicationContext
            windowMinutes = Prefs.statMinutes(ctx)
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            fpsOn = Prefs.statFpsOn(ctx)
            sfOn = Prefs.statSfOn(ctx)
            tempOn = Prefs.statTempOn(ctx)
            battOn = Prefs.statBattOn(ctx)
            cpuOn = Prefs.statCpuOn(ctx)
            memOn = Prefs.statMemOn(ctx)
        }
        reconcile()
    }

    fun setPerfVisible(v: Boolean) {
        perfVisible = v
        reconcile()
    }

    fun onSettingsChanged() = reconcile()

    /** 性能页的「锁」：勾选=立刻开始统计；取消=停止并清掉该项数据 */
    fun setLock(ctx: Context, metric: PerfMetric, on: Boolean) {
        when (metric) {
            PerfMetric.FPS -> { fpsOn = on; Prefs.setStatFpsOn(ctx, on) }
            PerfMetric.SF -> { sfOn = on; Prefs.setStatSfOn(ctx, on) }
            PerfMetric.TEMP -> { tempOn = on; Prefs.setStatTempOn(ctx, on) }
            PerfMetric.BATT -> { battOn = on; Prefs.setStatBattOn(ctx, on) }
            PerfMetric.CPU -> { cpuOn = on; Prefs.setStatCpuOn(ctx, on) }
            PerfMetric.MEM -> { memOn = on; Prefs.setStatMemOn(ctx, on) }
        }
        WhaleLog.i("Perf", "lock " + metric.name + " -> " + on)
        if (!on) clearChannel(metric)
        reconcile()
    }

    private fun shouldRun(): Boolean {
        val ctx = appCtx ?: return false
        return !Prefs.lowPerf(ctx) || perfVisible
    }

    private fun reconcile() {
        val run = shouldRun()
        if (run && fpsOn && !fpsActive) startFps()
        else if (!(run && fpsOn) && fpsActive) stopFps(clear = true)
        if (run && sfOn && sfJob == null) startSf()
        else if (!(run && sfOn) && sfJob != null) stopSf(clear = true)
        if (run && tempOn && tempJob == null) startTemp()
        else if (!(run && tempOn) && tempJob != null) stopTemp(clear = true)
        if (run && battOn && battJob == null) startBatt()
        else if (!(run && battOn) && battJob != null) stopBatt(clear = true)
        if (run && cpuOn && cpuJob == null) startCpu()
        else if (!(run && cpuOn) && cpuJob != null) stopCpu(clear = true)
        if (run && memOn && memJob == null) startMem()
        else if (!(run && memOn) && memJob != null) stopMem(clear = true)
    }

    private fun startFps() {
        if (fpsActive) return
        fpsActive = true
        val t = ++fpsToken
        android.util.Log.d("WHALE_DBG", "PerfStats.startFps token=" + t)
        val m = FpsMonitor(onFps = { f ->
            if (fpsActive && t == fpsToken) {
                fps = f
                val now = SystemClock.elapsedRealtime()
                fpsSamples.add(PerfSample(now, f))
                trim(fpsSamples, now - windowMinutes * 60_000L)
            }
        })
        monitor = m
        m.start()
    }

    private fun stopFps(clear: Boolean) {
        fpsToken++
        fpsActive = false
        monitor?.stop()
        monitor = null
        if (clear) { fps = 0f; fpsSamples.clear() }
    }

    private fun startSf() {
        val ctx = appCtx ?: return
        val sc = scope ?: return
        val t = ++sfToken
        android.util.Log.d("WHALE_DBG", "PerfStats.startSf token=" + t)
        val stream = PerfProvider.SfStream()
        sfStream = stream
        sfJob = sc.launch {
            while (true) {
                if (t != sfToken) return@launch
                val ts = withContext(Dispatchers.IO) { PerfProvider.presentTimes(ctx) }
                if (t != sfToken) return@launch
                if (ts != null) {
                    val v = stream.feed(ts)
                    sfFps = v
                    if (v != null) {
                        val now = SystemClock.elapsedRealtime()
                        sfSamples.add(PerfSample(now, v))
                        trim(sfSamples, now - windowMinutes * 60_000L)
                    }
                    // 1% Low 跟真帧率（真实帧间隔）走，不跟屏幕刷新率
                    low1Fps = stream.low1()
                }
                delay(1000)
            }
        }
    }

    private fun stopSf(clear: Boolean) {
        sfToken++
        sfJob?.cancel()
        sfJob = null
        sfStream = null
        if (clear) { sfFps = null; low1Fps = 0f; sfSamples.clear() }
    }

    private fun startTemp() {
        val ctx = appCtx ?: return
        val sc = scope ?: return
        val t = ++tempToken
        android.util.Log.d("WHALE_DBG", "PerfStats.startTemp token=" + t)
        tempJob = sc.launch {
            while (true) {
                if (t != tempToken) return@launch
                val b = withContext(Dispatchers.IO) { PerfProvider.batteryTemp(ctx) }
                val s = withContext(Dispatchers.IO) { PerfProvider.socTemp() }
                if (t != tempToken) return@launch
                battTemp = b
                socTemp = s
                val now = SystemClock.elapsedRealtime()
                val cutoff = now - windowMinutes * 60_000L
                if (b != null) { battTempSamples.add(PerfSample(now, b)); trim(battTempSamples, cutoff) }
                delay(2000)
            }
        }
    }

    private fun stopTemp(clear: Boolean) {
        tempToken++
        tempJob?.cancel()
        tempJob = null
        if (clear) { battTemp = null; socTemp = null; battTempSamples.clear() }
    }

    private fun startBatt() {
        val ctx = appCtx ?: return
        val sc = scope ?: return
        val t = ++battToken
        android.util.Log.d("WHALE_DBG", "PerfStats.startBatt token=" + t)
        battJob = sc.launch {
            while (true) {
                if (t != battToken) return@launch
                val p = withContext(Dispatchers.IO) { PerfProvider.batteryPct(ctx) }
                if (t != battToken) return@launch
                battPct = p
                if (p != null) {
                    val now = SystemClock.elapsedRealtime()
                    battPctSamples.add(PerfSample(now, p.toFloat()))
                    trim(battPctSamples, now - windowMinutes * 60_000L)
                }
                delay(2000)
            }
        }
    }

    private fun stopBatt(clear: Boolean) {
        battToken++
        battJob?.cancel()
        battJob = null
        if (clear) { battPct = null; battPctSamples.clear() }
    }

    private fun startCpu() {
        val sc = scope ?: return
        val t = ++cpuToken
        android.util.Log.d("WHALE_DBG", "PerfStats.startCpu token=" + t)
        cpuJob = sc.launch {
            var prev: LongArray? = null
            while (true) {
                if (t != cpuToken) return@launch
                val cur = withContext(Dispatchers.IO) { PerfProvider.cpuTimes() }
                if (t != cpuToken) return@launch
                if (cur != null) {
                    val pct = PerfProvider.cpuPct(prev, cur)
                    prev = cur
                    if (pct != null) {
                        cpuPct = pct
                        val now = SystemClock.elapsedRealtime()
                        cpuSamples.add(PerfSample(now, pct))
                        trim(cpuSamples, now - windowMinutes * 60_000L)
                    }
                }
                delay(2000)
            }
        }
    }

    private fun stopCpu(clear: Boolean) {
        cpuToken++
        cpuJob?.cancel()
        cpuJob = null
        if (clear) { cpuPct = null; cpuSamples.clear() }
    }

    private fun startMem() {
        val ctx = appCtx ?: return
        val sc = scope ?: return
        val t = ++memToken
        android.util.Log.d("WHALE_DBG", "PerfStats.startMem token=" + t)
        memJob = sc.launch {
            while (true) {
                if (t != memToken) return@launch
                val m = withContext(Dispatchers.IO) { PerfProvider.memUsage(ctx) }
                if (t != memToken) return@launch
                if (m != null) {
                    memPct = m
                    val now = SystemClock.elapsedRealtime()
                    memSamples.add(PerfSample(now, m))
                    trim(memSamples, now - windowMinutes * 60_000L)
                }
                delay(2000)
            }
        }
    }

    private fun stopMem(clear: Boolean) {
        memToken++
        memJob?.cancel()
        memJob = null
        if (clear) { memPct = null; memSamples.clear() }
    }

    private fun clearChannel(metric: PerfMetric) {
        when (metric) {
            PerfMetric.FPS -> { fps = 0f; fpsSamples.clear() }
            PerfMetric.SF -> { sfFps = null; low1Fps = 0f; sfSamples.clear() }
            PerfMetric.TEMP -> { battTemp = null; socTemp = null; battTempSamples.clear() }
            PerfMetric.BATT -> { battPct = null; battPctSamples.clear() }
            PerfMetric.CPU -> { cpuPct = null; cpuSamples.clear() }
            PerfMetric.MEM -> { memPct = null; memSamples.clear() }
        }
    }

    /** 清空历史样本（重新统计数据 / 下拉刷新）：所有在跑的项同步从这一刻重新起跑 */
    fun clear() {
        android.util.Log.d("WHALE_DBG", "PerfStats.clear fps=" + fpsSamples.size + " sf=" + sfSamples.size)
        fpsSamples.clear()
        sfSamples.clear()
        battTempSamples.clear()
        battPctSamples.clear()
        cpuSamples.clear()
        memSamples.clear()
        low1Fps = 0f
        sfStream?.reset()
    }

    /** 修改统计时长（1..180 分钟）：持久化 + 立刻裁剪旧样本 */
    fun setWindowMinutes(ctx: Context, minutes: Int) {
        val clamped = minutes.coerceIn(1, 180)
        windowMinutes = clamped
        Prefs.setStatMinutes(ctx, clamped)
        val cutoff = SystemClock.elapsedRealtime() - clamped * 60_000L
        trim(fpsSamples, cutoff)
        trim(sfSamples, cutoff)
        trim(battTempSamples, cutoff)
        trim(battPctSamples, cutoff)
        trim(cpuSamples, cutoff)
        trim(memSamples, cutoff)
    }

    private fun trim(list: SnapshotStateList<PerfSample>, cutoff: Long) {
        while (list.isNotEmpty() && list.first().at < cutoff) list.removeAt(0)
    }

    internal fun avg(list: List<PerfSample>): Float? {
        if (list.isEmpty()) return null
        var s = 0.0
        for (x in list) s += x.value
        return (s / list.size).toFloat()
    }
}