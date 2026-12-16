package com.dafeiyu.whaleeye

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/** 自定义壁纸：SAF 选择 → 复制到私有目录（Uri 重启会失效） */
object Wallpaper {

    var path by mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        val p = Prefs.wallpaperPath(context)
        val exists = p != null && File(p).exists()
        path = if (exists) p else null
        WhaleLog.i("Wallpaper", "init pref=" + (p != null) + " fileExists=" + exists)
    }

    /** 把选中的 uri 拷到 filesDir/wallpaper.img，返回是否成功 */
    fun importFromUri(context: Context, uri: Uri): Boolean = try {
        val dst = File(context.filesDir, "wallpaper.img")
        context.contentResolver.openInputStream(uri)?.use { input ->
            dst.outputStream().use { out -> input.copyTo(out) }
        }
        if (dst.exists() && dst.length() > 0) {
            Prefs.setWallpaperPath(context, dst.absolutePath)
            path = dst.absolutePath
            true
        } else false
    } catch (t: Throwable) {
        false
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, "wallpaper.img").delete() }
        Prefs.setWallpaperPath(context, null)
        path = null
        WhaleLog.i("Wallpaper", "cleared")
    }
}
