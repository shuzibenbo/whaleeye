package com.dafeiyu.whaleeye.terminal

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Shizuku 状态查询与授权入口封装 */
object ShizukuHelper {

    const val REQUEST_CODE = 4821
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"

    enum class State { NOT_INSTALLED, NOT_RUNNING, NOT_GRANTED, GRANTED, ERROR }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(SHIZUKU_PKG, 0)
        true
    } catch (t: Throwable) {
        false
    }

    fun state(context: Context): State = try {
        if (!isInstalled(context)) return State.NOT_INSTALLED
        if (!Shizuku.pingBinder()) return State.NOT_RUNNING
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) State.GRANTED
        else State.NOT_GRANTED
    } catch (t: Throwable) {
        State.ERROR
    }

    /** 请求授权；Shizuku 会弹一个确认框给用户 */
    fun request(context: Context): Boolean = try {
        if (!isInstalled(context) || !Shizuku.pingBinder()) return false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
        Shizuku.requestPermission(REQUEST_CODE)
        true
    } catch (t: Throwable) {
        false
    }

    /** 打开 Shizuku App 让用户自己去启动服务 */
    fun openShizuku(context: Context): Boolean = try {
        val i = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
        true
    } catch (t: Throwable) {
        false
    }

    fun addListener(l: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.addRequestPermissionResultListener(l) }
    }

    fun removeListener(l: Shizuku.OnRequestPermissionResultListener) {
        runCatching { Shizuku.removeRequestPermissionResultListener(l) }
    }

    fun describe(context: Context): String = when (state(context)) {
        State.NOT_INSTALLED -> com.dafeiyu.whaleeye.Lang.s("Shizuku 未安装", "Shizuku not installed")
        State.NOT_RUNNING -> com.dafeiyu.whaleeye.Lang.s("Shizuku 未运行", "Shizuku not running")
        State.NOT_GRANTED -> com.dafeiyu.whaleeye.Lang.s("Shizuku 未授权本应用", "Shizuku not granted")
        State.GRANTED -> com.dafeiyu.whaleeye.Lang.s("Shizuku 已授权", "Shizuku granted")
        State.ERROR -> com.dafeiyu.whaleeye.Lang.s("Shizuku 状态未知", "Shizuku state unknown")
    }
}