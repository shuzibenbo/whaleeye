package com.dafeiyu.whaleeye.terminal

import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 命令执行器：两级降级。
 * 1) Shizuku（shell 权限，等价于 adb shell）
 * 2) 普通 App 自身 UID（能跑 getprop / pm list 等受限命令）
 */
object ShellRunner {

    private const val TAG = "WHALE_SHELL"

    enum class Level { SHIZUKU, APP }

    fun shizukuReady(): Boolean = try {
        rikka.shizuku.Shizuku.pingBinder()
    } catch (t: Throwable) {
        false
    }

    fun shizukuGranted(): Boolean = try {
        shizukuReady() && rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        false
    }

    fun currentLevel(): Level = if (shizukuGranted()) Level.SHIZUKU else Level.APP

    /** 阻塞执行，调用方必须放在 IO 线程 */
    fun run(command: String, timeoutSec: Long = 12): String {
        return if (shizukuGranted()) runViaShizuku(command, timeoutSec) else runViaApp(command, timeoutSec)
    }

    /** Shizuku.newProcess 是 private，用反射调（自己 App 的类，不受隐藏 API 限制） */
    private fun runViaShizuku(command: String, timeoutSec: Long): String = try {
        val m = rikka.shizuku.Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        )
        m.isAccessible = true
        val proc = m.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        readAll(proc, timeoutSec)
    } catch (t: Throwable) {
        Log.w(TAG, "shizuku exec failed: " + t.javaClass.simpleName + ": " + t.message)
        "[Shizuku 执行失败] " + (t.message ?: t.javaClass.simpleName)
    }

    private fun runViaApp(command: String, timeoutSec: Long): String = try {
        val proc = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
        readAll(proc, timeoutSec)
    } catch (t: Throwable) {
        Log.w(TAG, "app exec failed: " + t.javaClass.simpleName + ": " + t.message)
        "[执行失败] " + (t.message ?: t.javaClass.simpleName)
    }

    /**
     * 读流放后台线程；等退出也放单独线程里 join(timeout)。
     * 不能用 Process.waitFor(timeout, unit)：ShizukuRemoteProcess 没有覆写它，
     * 基类实现会去调 exitValue() 判活，而远端 exitValue() 在进程未退出时抛
     * IllegalArgumentException("process hasn't exited")，命令会立刻被当失败并 destroy。
     * 之前是先阻塞 readLine 再 waitFor —— ping 这种不退出命令会永远卡在 readLine。
     */
    private fun readAll(proc: Process, timeoutSec: Long): String {
        val out = StringBuilder()
        val lock = Any()
        fun pump(r: BufferedReader) {
            try {
                var line: String?
                while (true) {
                    line = r.readLine() ?: break
                    synchronized(lock) {
                        if (out.length < 200_000) out.append(line).append("\n")
                    }
                }
            } catch (t: Throwable) {
                // stream closed after destroy
            }
        }
        val tOut = Thread { pump(BufferedReader(InputStreamReader(proc.inputStream))) }
        val tErr = Thread { pump(BufferedReader(InputStreamReader(proc.errorStream))) }
        tOut.isDaemon = true
        tErr.isDaemon = true
        tOut.start()
        tErr.start()

        val exited = CountDownLatch(1)
        val waiter = Thread {
            try {
                proc.waitFor()
            } catch (t: Throwable) {
            }
            exited.countDown()
        }
        waiter.isDaemon = true
        waiter.start()

        var timedOut = false
        try {
            if (!exited.await(timeoutSec, TimeUnit.SECONDS)) {
                timedOut = true
                runCatching { proc.destroy() }
                runCatching { exited.await(500, TimeUnit.MILLISECONDS) }
            }
        } catch (t: Throwable) {
            synchronized(lock) {
                out.append("\n[").append(t.javaClass.simpleName).append("] ").append(t.message ?: "")
            }
        } finally {
            runCatching { proc.destroy() }
        }
        runCatching { tOut.join(800) }
        runCatching { tErr.join(800) }

        val text = synchronized(lock) { out.toString().trimEnd() }
        val base = if (text.isEmpty()) "(无输出)" else text
        return if (timedOut) base + "\n[超时 " + timeoutSec + "s 已终止]" else base
    }

    fun describe(level: Level): String = when (level) {
        Level.SHIZUKU -> "Shizuku shell"
        Level.APP -> "App UID (SDK " + Build.VERSION.SDK_INT + ")"
    }
}
