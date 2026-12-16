package com.dafeiyu.whaleeye

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * 后台保活：前台服务（常驻一条静默通知），进程在后台不容易被系统杀 ——
 * 后台 FPS / 1%Low 统计、悬浮窗的 Shizuku 采样更稳。开关：设置→功能→后台保活（Prefs.keepAlive）。
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val pi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("WhaleEye")
            .setContentText(Lang.s("后台保活中…", "Keeping alive in background..."))
            .setContentIntent(pi)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Prefs.keepAlive(this)) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                val ch = NotificationChannel(CHANNEL, Lang.s("后台保活", "Keep-alive"), NotificationManager.IMPORTANCE_MIN)
                ch.setShowBadge(false)
                nm.createNotificationChannel(ch)
            }
        }
    }

    companion object {
        const val CHANNEL = "whale_keepalive"
        const val NOTIF_ID = 4201

        fun sync(ctx: Context) {
            val app = ctx.applicationContext
            val want = Prefs.keepAlive(app)
            val intent = Intent(app, KeepAliveService::class.java)
            try {
                if (want) app.startForegroundService(intent) else app.stopService(intent)
            } catch (t: Throwable) {
                android.util.Log.w("WHALE_DBG", "KeepAlive sync fail: " + t)
            }
        }
    }
}