package com.dafeiyu.whaleeye

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import com.dafeiyu.whaleeye.terminal.ShellRunner

/** 性能数据源：电池温度（全机型）+ SOC 温度（Shizuku）+ SurfaceFlinger 真帧率（Shizuku） */
object PerfProvider {

    private const val TAG = "WHALE_PERF"

    /** 电池温度 ℃，读不到返回 null */
    fun batteryTemp(ctx: Context): Float? = try {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        if (t == Int.MIN_VALUE) null else t / 10f
    } catch (th: Throwable) { null }

    /** 原始值统一成 ℃：>1000 是毫度，>100 是 0.1 度，否则直接度数 */
    fun normalizeTemp(raw: Float): Float = when {
        raw > 1000f -> raw / 1000f
        raw > 100f -> raw / 10f
        else -> raw
    }

    /** 电池电量百分比 0..100，读不到返回 null */
    fun batteryPct(ctx: Context): Int? = try {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) null else Math.round(level * 100f / scale)
    } catch (t: Throwable) { null }

    /** SOC/CPU/GPU 温度（需要 Shizuku）；没授权或找不到返回 null */
    fun socTemp(): Float? = try {
        if (!ShellRunner.shizukuGranted()) return null
        val cmd = "for d in /sys/class/thermal/thermal_zone*; do echo \"\$d|\$(cat \$d/type 2>/dev/null)|\$(cat \$d/temp 2>/dev/null)\"; done"
        val out = ShellRunner.run(cmd, 6)
        var res: Float? = null
        for (line in out.lines()) {
            val p = line.split("|")
            if (p.size != 3) continue
            val name = p[1].trim()
            val raw = p[2].trim().toFloatOrNull() ?: continue
            val hit = name.contains("soc", true) || name.contains("cpu", true) || name.contains("gpu", true) || name.startsWith("soc", true)
            if (hit) { res = normalizeTemp(raw); break }
        }
        if (res == null) Log.w(TAG, "socTemp unavailable: " + out.take(160).replace("\n", " | "))
        res
    } catch (t: Throwable) {
        Log.w(TAG, "socTemp failed: " + t.javaClass.simpleName + ": " + t.message)
        null
    }

    private var sfBaseline: Long = 0L

    /** 重新开始采样时清掉基线，避免把暂停前后的时间差算进帧率 */
    fun resetSfBaseline() { sfBaseline = 0L }

    /**
     * SurfaceFlinger 真帧率（需要 Shizuku）。
     * 读当前 App 的 VRI 图层的 --latency 帧时间戳（第 2 列 actualPresentTime），
     * 用相邻两次采样之间新出现的帧数 / 时间跨度算 fps；没有新帧返回 0。
     */
    fun realFps(context: Context): Float? = try {
        if (!ShellRunner.shizukuGranted()) return null
        val pkg = context.packageName
        val layerCmd = "L=\$(dumpsys SurfaceFlinger --list 2>/dev/null | grep -m1 'VRI-$pkg/' | sed -E 's/^[^{]*\\{(VRI-[^ ]+).*/\\1/'); " +
            "if [ -n \"\$L\" ]; then dumpsys SurfaceFlinger --latency \"\$L\"; else echo NO_LAYER; fi"
        val out = ShellRunner.run(layerCmd, 5)
        val ts = parseSurfaceFlingerPresentTimes(out)
        if (ts == null) {
            Log.w(TAG, "realFps unavailable: " + out.take(160).replace("\n", " | "))
            null
        } else {
            fpsFromPresentTimes(ts)
        }
    } catch (t: Throwable) {
        Log.w(TAG, "realFps failed: " + t.javaClass.simpleName + ": " + t.message)
        null
    }

    /** 解析 --latency：第一行 vsync 周期；之后每行 desiredPresentTime / actualPresentTime / frameReadyTime */
    internal fun parseSurfaceFlingerPresentTimes(out: String): List<Long>? {
        val lines = out.lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return null
        val period = lines[0].trim().toLongOrNull() ?: return null
        if (period <= 0L || period > 10_000_000_000L) return null
        val rows = ArrayList<Long>(lines.size)
        for (i in 1 until lines.size) {
            val p = lines[i].trim().split('\t', ' ')
            if (p.size < 3) continue
            val desired = p[0].toLongOrNull() ?: continue
            val present = p[1].toLongOrNull() ?: continue
            val ready = p[2].toLongOrNull() ?: continue
            if (desired <= 0L || present <= 0L || ready <= 0L) continue
            if (present == Long.MAX_VALUE || desired == Long.MAX_VALUE) continue
            rows.add(present)
        }
        rows.sort()
        return rows
    }

    /** 用帧时间戳算当前帧率：相邻采样之间新帧数 / 时间跨度；缓冲满时用缓冲自身跨度 */
    internal fun fpsFromPresentTimes(ts: List<Long>): Float? {
        if (ts.isEmpty()) return 0f
        val newest = ts.last()
        val prev = sfBaseline
        sfBaseline = newest
        if (prev != 0L && newest <= prev) return 0f
        if (ts.size >= 126) {
            val spanAll = newest - ts.first()
            if (spanAll > 0L) return (ts.size - 1) * 1_000_000_000f / spanAll
        }
        if (prev == 0L) return null
        val fresh = ts.count { it > prev }
        val span = newest - prev
        return if (span > 0L) fresh * 1_000_000_000f / span else null
    }

    /** /proc/stat 第一行 → [idle+iowait, total]；直读失败走 Shizuku shell（Android 高版本 app 常被 SELinux 拦） */
    fun cpuTimes(): LongArray? {
        val text = try { java.io.File("/proc/stat").readText() } catch (t: Throwable) { null }
        var line = text?.lineSequence()?.firstOrNull { it.startsWith("cpu ") }
        if (line == null) {
            try {
                if (ShellRunner.shizukuGranted()) {
                    line = ShellRunner.run("head -1 /proc/stat", 4).lines().firstOrNull { it.trim().startsWith("cpu ") }
                }
            } catch (t: Throwable) { }
        }
        return line?.let { parseCpuLine(it) }
    }

    internal fun parseCpuLine(line: String): LongArray? {
        val p = line.trim().split(Regex("\\s+"))
        if (p.size < 6) return null
        var total = 0L
        for (i in 1 until p.size) total += p[i].toLongOrNull() ?: 0L
        if (total <= 0L) return null
        val idle = (p[4].toLongOrNull() ?: 0L) + (p[5].toLongOrNull() ?: 0L)
        return longArrayOf(idle, total)
    }

    /** CPU 占用率 %：两次 cpuTimes 快照之差 */
    fun cpuPct(prev: LongArray?, cur: LongArray?): Float? {
        if (prev == null || cur == null) return null
        val dt = cur[1] - prev[1]
        val di = cur[0] - prev[0]
        if (dt <= 0L) return null
        return ((dt - di) * 100f / dt).coerceIn(0f, 100f)
    }

    /**
     * 内存占用率 %：(物理已用 + swap 已用) / 物理总内存。
     * 用到「内存拓展」（swap/zram）时可超过 100%（比如 150% = 物理满了 + 一半在拓展里）；
     * 读不到 /proc/meminfo 时回退 ActivityManager（(total-avail)/total，≤100%）。
     */
    fun memUsage(ctx: Context): Float? {
        try {
            var text = try { java.io.File("/proc/meminfo").readText() } catch (t: Throwable) { null }
            if (text == null && ShellRunner.shizukuGranted()) {
                text = runCatching { ShellRunner.run("cat /proc/meminfo", 4) }.getOrNull()
            }
            if (!text.isNullOrEmpty()) {
                var total = 0L; var avail = -1L; var swapTotal = 0L; var swapFree = 0L
                for (line in text.lines()) {
                    val pp = line.trim().split(Regex("\\s+"))
                    if (pp.size < 2) continue
                    val v = pp[1].toLongOrNull() ?: continue
                    when (pp[0]) {
                        "MemTotal:" -> total = v
                        "MemAvailable:" -> avail = v
                        "SwapTotal:" -> swapTotal = v
                        "SwapFree:" -> swapFree = v
                    }
                }
                if (total > 0L && avail >= 0L) {
                    val used = (total - avail) + (swapTotal - swapFree).coerceAtLeast(0L)
                    return used * 100f / total
                }
            }
        } catch (t: Throwable) { }
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return null
            val mi = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            if (mi.totalMem <= 0L) null else (mi.totalMem - mi.availMem) * 100f / mi.totalMem
        } catch (t: Throwable) { null }
    }

    /** 从 --list 输出挑测帧率的图层：优先前台应用 SurfaceView(BLAST) 层（游戏），其次 SurfaceView、VRI-<pkg>/、含 <pkg>/ 的层 */
    internal fun pickLayer(listOut: String, pkg: String): String? {
        val names = ArrayList<String>()
        for (raw in listOut.lines()) {
            val s = raw.trim()
            if (s.isEmpty()) continue
            if (s.startsWith("RequestedLayerState{")) {
                val start = s.indexOf('{') + 1
                val end = s.indexOf(" parentId=", start)
                val name = if (end > start) s.substring(start, end) else s.substring(start).trimEnd('}', ' ')
                names.add(name)
            } else if (!s.contains("{")) {
                val name = s.substringBefore(" parentId=").trim()
                if (name.isNotEmpty()) names.add(name)
            }
        }
        names.firstOrNull { it.contains("SurfaceView[" + pkg + "/") && it.contains("(BLAST)") }?.let { return it }
        names.firstOrNull { it.contains("SurfaceView[" + pkg + "/") }?.let { return it }
        names.firstOrNull { it.startsWith("VRI-" + pkg + "/") }?.let { return it }
        names.firstOrNull {
            it.contains(pkg + "/") && !it.contains("InputSink") && !it.contains("ActivityRecord") &&
                !it.contains("Bounds for") && !it.contains("Background for")
        }?.let { return it }
        return null
    }

    /**
     * 原始 present 时间戳（ns，升序）：跟随「当前前台应用」的图层——
     *   普通 App 走 VRI-<pkg>/... 层；游戏（原神等）走 SurfaceView[<pkg>/...](BLAST) 层（实测名字带 hex 前缀 + 空格，必须原样传给 --latency）。
     * 失败返回 null。
     */
    fun presentTimes(context: Context): List<Long>? = try {
        if (!ShellRunner.shizukuGranted()) return null
        val head = ShellRunner.run(
            "dumpsys activity activities | grep -m1 ResumedActivity; echo ===; dumpsys SurfaceFlinger --list",
            6
        )
        val sp = head.indexOf("===")
        val actPart = if (sp >= 0) head.substring(0, sp) else head
        val listPart = if (sp >= 0) head.substring(sp + 3) else head
        val pkg = Regex("\\bu\\d+ ([A-Za-z0-9_.]+)/").find(actPart)?.groupValues?.get(1) ?: context.packageName
        val layer = pickLayer(listPart, pkg) ?: pickLayer(listPart, context.packageName)
        if (layer == null) {
            Log.w(TAG, "presentTimes: no layer for pkg=" + pkg)
            null
        } else {
            val out = ShellRunner.run("dumpsys SurfaceFlinger --latency \"" + layer + "\"", 5)
            val ts = parseSurfaceFlingerPresentTimes(out)
            if (ts == null) Log.w(TAG, "presentTimes: no data layer=" + layer.take(90))
            ts
        }
    } catch (t: Throwable) {
        Log.w(TAG, "presentTimes failed: " + t.javaClass.simpleName + ": " + t.message)
        null
    }

    /**
     * SurfaceFlinger 呈现流：喂 present 时间戳 → 出真实 fps；
     * 环里存「帧间隔」最近 1024 个（>1s 的间隔视为暂停/切场景，丢弃），1% Low = 最慢 1% 间隔的平均 → 1e9 / 平均。
     */
    class SfStream {
        private var lastNewest = 0L
        private val ring = LongArray(1024)
        private var head = 0
        private var count = 0

        fun reset() { lastNewest = 0L; head = 0; count = 0 }

        private fun pushInterval(d: Long) {
            if (d <= 0L || d > 1_000_000_000L) return
            ring[head] = d
            head = (head + 1) % ring.size
            if (count < ring.size) count++
        }

        fun feed(ts: List<Long>): Float? {
            if (ts.isEmpty()) return 0f
            val newest = ts.last()
            var fps: Float? = null
            if (lastNewest != 0L) {
                if (newest <= lastNewest) return 0f
                val fresh = ts.count { it > lastNewest }
                val span = newest - lastNewest
                if (span > 0L && fresh > 0) fps = fresh * 1_000_000_000f / span
            } else if (ts.size >= 126) {
                val spanAll = newest - ts.first()
                if (spanAll > 0L) fps = (ts.size - 1) * 1_000_000_000f / spanAll
            }
            var prev = lastNewest
            for (x in ts) {
                if (x > lastNewest) {
                    if (prev != 0L) pushInterval(x - prev)
                    prev = x
                }
            }
            lastNewest = newest
            return fps
        }

        fun low1(): Float {
            val n = count
            if (n < 10) return 0f
            val arr = LongArray(n)
            for (i in 0 until n) arr[i] = ring[(head - 1 - i + ring.size) % ring.size]
            arr.sortDescending()
            val k = (n / 100).coerceAtLeast(1)
            var s = 0.0
            for (i in 0 until k) s += arr[i]
            val avg = s / k
            return if (avg > 0.0) (1_000_000_000.0 / avg).toFloat() else 0f
        }
    }
}
