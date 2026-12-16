package com.dafeiyu.whaleeye

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import com.dafeiyu.whaleeye.terminal.ShellRunner

/**
 * 通知栏快捷命令：常驻一条可回复的通知，下拉点「输入命令」直接敲 shell 命令（Shizuku/普通权限同终端），结果写回通知。
 * 开关：设置→功能→通知栏快捷命令（Prefs.quickCmd，需要通知权限）。
 */
object QuickCmdNotify {
    const val CHANNEL = "whale_quickcmd"
    const val NOTIF_ID = 4202
    const val ACTION_REPLY = "com.dafeiyu.whaleeye.QUICK_CMD_REPLY"
    const val KEY_REPLY = "cmd"
    private const val KEY_RESULT = "whale_quick_result"

    fun canNotify(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val ok = ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!ok) return false
        }
        return true
    }

    /** 跟随开关：开→弹/刷新通知；关→撤掉 */
    fun sync(ctx: Context) {
        val app = ctx.applicationContext
        if (Prefs.quickCmd(app) && canNotify(app)) show(app, null)
        else runCatching { app.getSystemService(NotificationManager::class.java).cancel(NOTIF_ID) }
    }

    fun show(ctx: Context, result: String?) {
        val app = ctx.applicationContext
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = app.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, Lang.s("通知栏快捷命令", "Quick commands"), NotificationManager.IMPORTANCE_DEFAULT))
            }
        }
        val nm = app.getSystemService(NotificationManager::class.java)
        val reply = RemoteInput.Builder(KEY_REPLY).setLabel(Lang.s("输入 shell 命令…", "Type a shell command...")).build()
        val ri = Intent(app, QuickCmdReceiver::class.java).setAction(ACTION_REPLY)
        val pi = PendingIntent.getBroadcast(app, 1, ri, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val action = Notification.Action.Builder(Icon.createWithResource(app, R.mipmap.ic_launcher), Lang.s("输入命令", "Run command"), pi)
            .addRemoteInput(reply)
            .build()
        val open = PendingIntent.getActivity(
            app, 2,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = result?.takeIf { it.isNotBlank() } ?: Lang.s("下拉点「输入命令」→ 输 shell → 结果回写这里", "Pull down, tap 'Run command', type a shell command")
        val n = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(Lang.s("WhaleEye · 快捷命令", "WhaleEye · Quick command"))
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .addAction(action)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }
}

/** 接收通知栏 RemoteInput 的回复 → 后台跑 shell → 结果写回通知 */
class QuickCmdReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repl = RemoteInput.getResultsFromIntent(intent)
        val cmd = repl?.getCharSequence(QuickCmdNotify.KEY_REPLY)?.toString()?.trim().orEmpty()
        if (cmd.isEmpty()) return
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            val out = try { ShellRunner.run(cmd, 10) } catch (t: Throwable) { "ERR: " + t.message }
            WhaleLog.i("QuickCmd", cmd + " => " + out.take(120).replace("\n", " | "))
            val shown = if (out.isBlank()) Lang.s("（无输出）", "(no output)") else out.trim().take(600)
            QuickCmdNotify.show(app, "$ " + cmd + "\n" + shown)
            pending.finish()
        }.start()
    }
}