package com.dafeiyu.whaleeye

import android.content.Context
import android.net.Uri
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** 应用内诊断日志：内存环形缓冲 + 私有文件持久化（不需要存储权限） */
object WhaleLog {

    private const val MAX_MEM = 500
    private const val MAX_FILE = 400_000L
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private val buf = ArrayDeque<String>()
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "whaleeye.log")
        file = f
        runCatching {
            if (f.exists()) {
                f.readLines().takeLast(MAX_MEM).forEach { synchronized(buf) { buf.addLast(it) } }
            }
        }
        val ver = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
        i("App", "---- session start (v" + ver + ") ----")
    }

    fun i(tag: String, msg: String) {
        val line = fmt.format(Date()) + " [" + tag + "] " + msg
        runCatching { android.util.Log.d("WHALE_APP", "[" + tag + "] " + msg) }
        synchronized(buf) {
            buf.addLast(line)
            while (buf.size > MAX_MEM) buf.removeFirst()
        }
        runCatching {
            val f = file ?: return@runCatching
            if (f.length() > MAX_FILE) f.writeText("")
            f.appendText(line + "\n")
        }
    }

    fun all(): String = synchronized(buf) { buf.joinToString("\n") }

    fun count(): Int = synchronized(buf) { buf.size }

    fun clear() {
        synchronized(buf) { buf.clear() }
        runCatching { file?.writeText("") }
    }

    fun writeToUri(context: Context, uri: Uri, text: String): Boolean = try {
        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        true
    } catch (t: Throwable) {
        false
    }

    fun exportName(): String = "whaleeye-log-" + SimpleDateFormat("MMdd-HHmm", Locale.US).format(Date()) + ".txt"
}

