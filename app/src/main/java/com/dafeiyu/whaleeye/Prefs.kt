package com.dafeiyu.whaleeye

import android.content.Context

/** 轻量设置存储：只用 SharedPreferences，不引额外依赖 */
object Prefs {
    private const val NAME = "whaleeye_prefs"

    private const val KEY_TAB_BOTTOM = "tab_bottom"
    private const val KEY_ENGLISH = "english"

    const val DEFAULT_OVERLAY_X = 16
    const val DEFAULT_OVERLAY_Y = 220
    const val DEFAULT_OVERLAY_Y_LAND = 140

    private fun sp(context: Context) =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    // ---- 语言 ----
    fun english(context: Context): Boolean = sp(context).getBoolean(KEY_ENGLISH, false)
    fun setEnglish(context: Context, v: Boolean) {
        sp(context).edit().putBoolean(KEY_ENGLISH, v).apply()
    }

    // ---- 页签位置 ----
    fun isTabBottom(context: Context): Boolean = sp(context).getBoolean(KEY_TAB_BOTTOM, false)
    fun setTabBottom(context: Context, value: Boolean) {
        sp(context).edit().putBoolean(KEY_TAB_BOTTOM, value).apply()
    }

    // ---- 主题 ----
    fun glassTheme(context: Context): Boolean = sp(context).getBoolean("glass_theme", false)
    fun setGlassTheme(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("glass_theme", v).apply()
    }

    // ---- 悬浮窗显示项 ----
    fun overlayFps(context: Context): Boolean = sp(context).getBoolean("overlay_fps", false)
    fun setOverlayFps(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("overlay_fps", v).apply()
    }

    fun overlayNet(context: Context): Boolean = sp(context).getBoolean("overlay_net", true)
    fun setOverlayNet(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("overlay_net", v).apply()
    }

    fun overlaySignal(context: Context): Boolean = sp(context).getBoolean("overlay_signal", true)
    fun setOverlaySignal(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("overlay_signal", v).apply()
    }

    // ---- 悬浮窗总开关 ----
    fun overlayEnabled(context: Context): Boolean = sp(context).getBoolean("overlay_enabled", false)
    fun setOverlayEnabled(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("overlay_enabled", v).apply()
    }

    // ---- 对齐方式（默认左对齐：网速数字跳动时左边缘固定，不鬼畜）----
    fun overlayAlignEnd(context: Context): Boolean = sp(context).getBoolean("overlay_align_end", false)
    fun setOverlayAlignEnd(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("overlay_align_end", v).apply()
    }

    // ---- 悬浮窗位置：横竖屏各存一套 ----
    fun isLandscape(context: Context): Boolean =
        context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    fun overlayX(context: Context): Int =
        sp(context).getInt(if (isLandscape(context)) "overlay_x_l" else "overlay_x_p", DEFAULT_OVERLAY_X)

    fun overlayY(context: Context): Int =
        sp(context).getInt(
            if (isLandscape(context)) "overlay_y_l" else "overlay_y_p",
            if (isLandscape(context)) DEFAULT_OVERLAY_Y_LAND else DEFAULT_OVERLAY_Y
        )

    fun setOverlayPos(context: Context, x: Int, y: Int) {
        val land = isLandscape(context)
        sp(context).edit()
            .putInt(if (land) "overlay_x_l" else "overlay_x_p", x)
            .putInt(if (land) "overlay_y_l" else "overlay_y_p", y)
            .apply()
    }

    fun resetOverlayPos(context: Context) {
        sp(context).edit()
            .remove("overlay_x_l").remove("overlay_y_l")
            .remove("overlay_x_p").remove("overlay_y_p")
            .apply()
    }

    // ---- 悬浮窗外观与锁定 ----
    fun overlayLocked(context: Context): Boolean = sp(context).getBoolean("overlay_locked", false)
    fun setOverlayLocked(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("overlay_locked", v).apply()
    }

    fun overlayAlpha(context: Context): Int = sp(context).getInt("overlay_alpha", 78)
    fun setOverlayAlpha(context: Context, v: Int) {
        sp(context).edit().putInt("overlay_alpha", v.coerceIn(0, 100)).apply()
    }

    fun overlayTextSize(context: Context): Int = sp(context).getInt("overlay_text_size", 12)
    fun setOverlayTextSize(context: Context, v: Int) {
        sp(context).edit().putInt("overlay_text_size", v.coerceIn(10, 20)).apply()
    }

    // ---- 终端快捷指令 ----
    fun quickCmds(context: Context): List<String> {
        val raw = sp(context).getString("quick_cmds", null) ?: return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (t: Throwable) { emptyList() }
    }

    fun setQuickCmds(context: Context, list: List<String>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(it) }
        sp(context).edit().putString("quick_cmds", arr.toString()).apply()
    }

    fun wallpaperPath(context: Context): String? = sp(context).getString("wallpaper_path", null)

    fun setWallpaperPath(context: Context, v: String?) {
        sp(context).edit().putString("wallpaper_path", v).apply()
    }

    fun accent(context: Context): String = sp(context).getString("accent", "purple") ?: "purple"

    fun setAccent(context: Context, key: String) {
        sp(context).edit().putString("accent", key).apply()
    }

    fun hazeBlur(context: Context): Boolean = sp(context).getBoolean("haze_blur", false)

    fun setHazeBlur(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("haze_blur", v).apply()
    }

    // ---- 性能页统计窗口（分钟，默认 15，最大 180）----
    fun statMinutes(context: Context): Int = sp(context).getInt("stat_minutes", 15).coerceIn(1, 180)

    fun setStatMinutes(context: Context, v: Int) {
        sp(context).edit().putInt("stat_minutes", v.coerceIn(1, 180)).apply()
    }

    // ---- 低性能模式：离开页面立即释放，不保留状态、不后台统计 ----
    fun lowPerf(context: Context): Boolean = sp(context).getBoolean("low_perf", false)

    fun setLowPerf(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("low_perf", v).apply()
    }

    // ---- 震动触感总开关 ----
    fun hapticsEnabled(context: Context): Boolean = sp(context).getBoolean("haptics_enabled", true)

    fun setHapticsEnabled(context: Context, v: Boolean) {
        sp(context).edit().putBoolean("haptics_enabled", v).apply()
    }

    // ---- haze 饱和度（百分比 100..200，仅 haze 开时叠加）----
    fun hazeSaturation(context: Context): Int = sp(context).getInt("haze_saturation", 150).coerceIn(100, 200)

    fun setHazeSaturation(context: Context, v: Int) {
        sp(context).edit().putInt("haze_saturation", v.coerceIn(100, 200)).apply()
    }

    // ---- 外置配置 reset=1 时用：清空全部偏好 ----
    fun resetAll(context: Context) {
        sp(context).edit().clear().apply()
    }

    // ---- 上次停留的页面（退出后回来停在上次位置；只存 0..5 普通页）----
    fun lastTab(context: Context): Int = sp(context).getInt("last_tab", 0).coerceIn(0, 5)

    fun setLastTab(context: Context, v: Int) {
        if (v in 0..5) sp(context).edit().putInt("last_tab", v).apply()
    }

    // ---- 性能页各项统计锁（默认全关：勾选才开始统计）----
    fun statFpsOn(context: Context): Boolean = sp(context).getBoolean("stat_fps_on", false)
    fun setStatFpsOn(context: Context, v: Boolean) { sp(context).edit().putBoolean("stat_fps_on", v).apply() }

    fun statSfOn(context: Context): Boolean = sp(context).getBoolean("stat_sf_on", false)
    fun setStatSfOn(context: Context, v: Boolean) { sp(context).edit().putBoolean("stat_sf_on", v).apply() }

    fun statTempOn(context: Context): Boolean = sp(context).getBoolean("stat_temp_on", false)
    fun setStatTempOn(context: Context, v: Boolean) { sp(context).edit().putBoolean("stat_temp_on", v).apply() }

    fun statBattOn(context: Context): Boolean = sp(context).getBoolean("stat_batt_on", false)
    fun setStatBattOn(context: Context, v: Boolean) { sp(context).edit().putBoolean("stat_batt_on", v).apply() }

    fun statCpuOn(context: Context): Boolean = sp(context).getBoolean("stat_cpu_on", false)
    fun setStatCpuOn(context: Context, v: Boolean) { sp(context).edit().putBoolean("stat_cpu_on", v).apply() }

    fun statMemOn(context: Context): Boolean = sp(context).getBoolean("stat_mem_on", false)
    fun setStatMemOn(context: Context, v: Boolean) { sp(context).edit().putBoolean("stat_mem_on", v).apply() }

    // ---- 悬浮窗新增显示项 ----
    fun overlayLow1(context: Context): Boolean = sp(context).getBoolean("overlay_low1", false)
    fun setOverlayLow1(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_low1", v).apply() }

    fun overlayTemp(context: Context): Boolean = sp(context).getBoolean("overlay_temp", false)
    fun setOverlayTemp(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_temp", v).apply() }

    fun overlayBatt(context: Context): Boolean = sp(context).getBoolean("overlay_batt", false)
    fun setOverlayBatt(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_batt", v).apply() }

    fun overlayTwoCol(context: Context): Boolean = sp(context).getBoolean("overlay_two_col", false)
    fun setOverlayTwoCol(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_two_col", v).apply() }

    fun overlaySf(context: Context): Boolean = sp(context).getBoolean("overlay_sf", false)
    fun setOverlaySf(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_sf", v).apply() }

    fun overlayCpu(context: Context): Boolean = sp(context).getBoolean("overlay_cpu", false)
    fun setOverlayCpu(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_cpu", v).apply() }

    fun overlayMem(context: Context): Boolean = sp(context).getBoolean("overlay_mem", false)
    fun overlaySoc(context: Context): Boolean = sp(context).getBoolean("overlay_soc", false)
    fun setOverlaySoc(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_soc", v).apply() }
    fun setOverlayMem(context: Context, v: Boolean) { sp(context).edit().putBoolean("overlay_mem", v).apply() }

    // ---- 后台保活（前台服务）/ 通知栏快捷命令 ----
    fun keepAlive(context: Context): Boolean = sp(context).getBoolean("keep_alive", false)
    fun setKeepAlive(context: Context, v: Boolean) { sp(context).edit().putBoolean("keep_alive", v).apply() }

    fun quickCmd(context: Context): Boolean = sp(context).getBoolean("quick_cmd", false)
    fun setQuickCmd(context: Context, v: Boolean) { sp(context).edit().putBoolean("quick_cmd", v).apply() }
}
