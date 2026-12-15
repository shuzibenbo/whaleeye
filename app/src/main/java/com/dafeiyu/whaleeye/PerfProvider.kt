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
            val fps = fpsFromPresentTimes(ts)
            Log.d(TAG, "sf: n=" + ts.size + " fps=" + fps)
            fps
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
}
