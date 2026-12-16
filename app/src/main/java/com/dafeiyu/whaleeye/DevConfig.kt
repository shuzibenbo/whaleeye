package com.dafeiyu.whaleeye

import android.content.Context
import android.util.Log
import java.io.File

/**
 * 外置配置文件（调试用快捷方式，不用点设置页）：
 *   adb push whaleeye.conf /sdcard/Android/data/com.dafeiyu.whaleeye/files/whaleeye.conf
 * 应用下次启动时（MainActivity.onCreate）读取并应用到 Prefs，然后删除该文件（一次性）。
 * 每行 key=value；# 开头是注释；布尔写 1/0（true/false 也认）。可用键：
 *   reset=1                       先清空全部设置，再应用同文件里的其它键
 *   english / tab_bottom / glass_theme / haze_blur / low_perf / haptics_enabled
 *   overlay_enabled / overlay_fps / overlay_net / overlay_signal / overlay_align_end / overlay_locked
 *   overlay_alpha=0..100          overlay_text_size=10..20
 *   stat_minutes=1..180           haze_saturation=100..200
 *   accent=navy_mustard|sky_lavender|mint_coral|lavender_sage|black_orange|cream_brown
 *   wallpaper_file=/sdcard/x.jpg  wallpaper_clear=1
 *   tab=perf|settings|device|network|wifi|speed|terminal|0..6
 *   clear_log=1
 * 详细结果在 logcat 的 WHALE_CONFIG / WHALE_APP 里。
 */
object DevConfig {
    private const val TAG = "WHALE_CONFIG"

    fun confFile(context: Context): File? =
        context.getExternalFilesDir(null)?.let { File(it, "whaleeye.conf") }

    private fun asBool(v: String): Boolean? = when (v.trim().lowercase()) {
        "1", "true", "on", "yes" -> true
        "0", "false", "off", "no" -> false
        else -> null
    }

    fun apply(context: Context) {
        val f = confFile(context) ?: return
        if (!f.exists()) return
        val lines = runCatching { f.readLines() }.getOrNull()
        if (lines == null) { Log.w(TAG, "read failed " + f.absolutePath); return }
        val pairs = ArrayList<Pair<String, String>>()
        for (l in lines) {
            val s = l.trim()
            if (s.isEmpty() || s.startsWith("#")) continue
            val i = s.indexOf('=')
            if (i <= 0) continue
            pairs.add(s.substring(0, i).trim().lowercase() to s.substring(i + 1).trim())
        }
        val applied = ArrayList<String>()
        val unknown = ArrayList<String>()
        if (pairs.any { it.first == "reset" && asBool(it.second) == true }) {
            Prefs.resetAll(context); applied.add("reset")
        }
        var posX: Int? = null
        var posY: Int? = null
        for ((k, v) in pairs) {
            when (k) {
                "reset" -> {}
                "english" -> asBool(v)?.let { Prefs.setEnglish(context, it); applied.add(k) }
                "tab_bottom" -> asBool(v)?.let { Prefs.setTabBottom(context, it); applied.add(k) }
                "glass_theme" -> asBool(v)?.let { Prefs.setGlassTheme(context, it); applied.add(k) }
                "haze_blur" -> asBool(v)?.let { Prefs.setHazeBlur(context, it); applied.add(k) }
                "low_perf" -> asBool(v)?.let { Prefs.setLowPerf(context, it); applied.add(k) }
                "haptics_enabled", "haptics" -> asBool(v)?.let { Prefs.setHapticsEnabled(context, it); applied.add(k) }
                "overlay_enabled" -> asBool(v)?.let { Prefs.setOverlayEnabled(context, it); applied.add(k) }
                "overlay_fps" -> asBool(v)?.let { Prefs.setOverlayFps(context, it); applied.add(k) }
                "overlay_net" -> asBool(v)?.let { Prefs.setOverlayNet(context, it); applied.add(k) }
                "overlay_signal" -> asBool(v)?.let { Prefs.setOverlaySignal(context, it); applied.add(k) }
                "overlay_align_end" -> asBool(v)?.let { Prefs.setOverlayAlignEnd(context, it); applied.add(k) }
                "overlay_locked" -> asBool(v)?.let { Prefs.setOverlayLocked(context, it); applied.add(k) }
                "overlay_low1" -> asBool(v)?.let { Prefs.setOverlayLow1(context, it); applied.add(k) }
                "overlay_temp" -> asBool(v)?.let { Prefs.setOverlayTemp(context, it); applied.add(k) }
                "overlay_batt" -> asBool(v)?.let { Prefs.setOverlayBatt(context, it); applied.add(k) }
                "overlay_two_col" -> asBool(v)?.let { Prefs.setOverlayTwoCol(context, it); applied.add(k) }
                "stat_fps_on" -> asBool(v)?.let { Prefs.setStatFpsOn(context, it); applied.add(k) }
                "stat_sf_on" -> asBool(v)?.let { Prefs.setStatSfOn(context, it); applied.add(k) }
                "stat_temp_on" -> asBool(v)?.let { Prefs.setStatTempOn(context, it); applied.add(k) }
                "stat_batt_on" -> asBool(v)?.let { Prefs.setStatBattOn(context, it); applied.add(k) }
                "stat_cpu_on" -> asBool(v)?.let { Prefs.setStatCpuOn(context, it); applied.add(k) }
                "stat_mem_on" -> asBool(v)?.let { Prefs.setStatMemOn(context, it); applied.add(k) }
                "keep_alive" -> asBool(v)?.let { Prefs.setKeepAlive(context, it); applied.add(k) }
                "quick_cmd" -> asBool(v)?.let { Prefs.setQuickCmd(context, it); applied.add(k) }
                "overlay_sf" -> asBool(v)?.let { Prefs.setOverlaySf(context, it); applied.add(k) }
                "overlay_cpu" -> asBool(v)?.let { Prefs.setOverlayCpu(context, it); applied.add(k) }
                "overlay_mem" -> asBool(v)?.let { Prefs.setOverlayMem(context, it); applied.add(k) }
                "overlay_soc" -> asBool(v)?.let { Prefs.setOverlaySoc(context, it); applied.add(k) }
                "overlay_alpha" -> v.toIntOrNull()?.let { Prefs.setOverlayAlpha(context, it); applied.add(k + "=" + it.coerceIn(0, 100)) }
                "overlay_text_size" -> v.toIntOrNull()?.let { Prefs.setOverlayTextSize(context, it); applied.add(k + "=" + it.coerceIn(10, 20)) }
                "stat_minutes" -> v.toIntOrNull()?.let { Prefs.setStatMinutes(context, it); applied.add(k + "=" + it.coerceIn(1, 180)) }
                "haze_saturation" -> v.toIntOrNull()?.let { Prefs.setHazeSaturation(context, it); applied.add(k + "=" + it.coerceIn(100, 200)) }
                "accent" -> if (Accent.values().any { it.key == v }) { Prefs.setAccent(context, v); applied.add(k + "=" + v) } else unknown.add(k)
                "overlay_x" -> v.toIntOrNull()?.let { posX = it }
                "overlay_y" -> v.toIntOrNull()?.let { posY = it }
                "wallpaper_file" -> if (copyWallpaper(context, v)) applied.add(k) else unknown.add(k)
                "wallpaper_clear" -> if (asBool(v) == true) { Wallpaper.clear(context); applied.add(k) }
                "tab" -> parseTabArg(v)?.let { NavBus.pendingTab = it; applied.add(k + "=" + it) }
                "clear_log" -> if (asBool(v) == true) { WhaleLog.clear(); applied.add(k) }
                else -> unknown.add(k)
            }
        }
        if (posX != null || posY != null) {
            Prefs.setOverlayPos(context, posX ?: Prefs.overlayX(context), posY ?: Prefs.overlayY(context))
            applied.add("overlay_pos")
        }
        val summary = "applied=" + applied.joinToString(",") + (if (unknown.isNotEmpty()) " unknown=" + unknown.joinToString(",") else "")
        Log.i(TAG, summary)
        WhaleLog.i("Config", summary)
        runCatching { f.delete() }
    }

    private fun copyWallpaper(context: Context, path: String): Boolean = try {
        val src = File(path)
        if (!src.exists() || src.length() == 0L) {
            Log.w(TAG, "wallpaper_file missing: " + path); false
        } else {
            val dst = File(context.filesDir, "wallpaper.img")
            src.inputStream().use { input -> dst.outputStream().use { out -> input.copyTo(out) } }
            Prefs.setWallpaperPath(context, dst.absolutePath)
            true
        }
    } catch (t: Throwable) {
        Log.w(TAG, "wallpaper_file failed: " + t); false
    }
}