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
}