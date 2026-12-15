package com.dafeiyu.whaleeye

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import com.dafeiyu.whaleeye.overlay.OverlayManager
import com.dafeiyu.whaleeye.terminal.ShizukuHelper
import androidx.compose.runtime.DisposableEffect
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dafeiyu.whaleeye.info.InfoGroup
import com.dafeiyu.whaleeye.info.InfoItem
import com.dafeiyu.whaleeye.update.UpdateChecker
import com.dafeiyu.whaleeye.update.UpdateInfo
import com.dafeiyu.whaleeye.update.UpdateInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val REPO_URL = "https://github.com/shuzibenbo/whaleeye"
private const val DEVELOPER_NAME = "shuzibenbo"

private val UpCard = Color(0xFF141A2C)

@Composable
fun UpdateScreen(tabBottom: Boolean = false, onTabBottomChange: (Boolean) -> Unit = {}) {
    val ovCtx = LocalContext.current
    var ovFps by remember { mutableStateOf(Prefs.overlayFps(ovCtx)) }
    var ovNet by remember { mutableStateOf(Prefs.overlayNet(ovCtx)) }
    var ovSig by remember { mutableStateOf(Prefs.overlaySignal(ovCtx)) }
    var ovOn by remember { mutableStateOf(OverlayManager.isShowing()) }
    var ovLock by remember { mutableStateOf(Prefs.overlayLocked(ovCtx)) }
    var ovAlignEnd by remember { mutableStateOf(Prefs.overlayAlignEnd(ovCtx)) }
    var logCount by remember { mutableStateOf(WhaleLog.count()) }
    val wpLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val ok = Wallpaper.importFromUri(ovCtx, uri)
            WhaleLog.i("Wallpaper", "import " + (if (ok) "ok" else "failed"))
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val ok = WhaleLog.writeToUri(ovCtx, uri, WhaleLog.all())
            WhaleLog.i("Log", "export " + (if (ok) "ok" else "failed"))
            logCount = WhaleLog.count()
        }
    }
    var glassOn by remember { mutableStateOf(Prefs.glassTheme(ovCtx)) }
    var hazeOn by remember { mutableStateOf(Prefs.hazeBlur(ovCtx)) }
    var shizukuState by remember { mutableStateOf(ShizukuHelper.state(ovCtx)) }
    // 每秒刷新一次 Shizuku 状态：服务被杀、开发者选项关掉都能及时反映
    LaunchedEffect(Unit) {
        while (true) {
            shizukuState = ShizukuHelper.state(ovCtx)
            kotlinx.coroutines.delay(1000)
        }
    }
    DisposableEffect(Unit) {
        val l = rikka.shizuku.Shizuku.OnRequestPermissionResultListener { _, _ ->
            shizukuState = ShizukuHelper.state(ovCtx)
        }
        ShizukuHelper.addListener(l)
        onDispose { ShizukuHelper.removeListener(l) }
    }
    var ovAlpha by remember { mutableStateOf(Prefs.overlayAlpha(ovCtx).toFloat()) }
    var alphaEdge by remember { mutableStateOf(false) }
    var sizeEdge by remember { mutableStateOf(false) }
    var ovSize by remember { mutableStateOf(Prefs.overlayTextSize(ovCtx).toFloat()) }
    val restartOverlay = {
        if (ovOn) { OverlayManager.hide(ovCtx); OverlayManager.show(ovCtx) }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("https://raw.githubusercontent.com/shuzibenbo/whaleeye/main/update.json") }
    var checking by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<UpdateInfo?>(null) }
    var message by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var apkFile by remember { mutableStateOf<File?>(null) }

    val pkg = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (e: Exception) {
            null
        }
    }
    val currentCode = remember {
        if (pkg == null) 0 else if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode.toInt() else @Suppress("DEPRECATION") pkg.versionCode
    }
    val currentName = remember { pkg?.versionName ?: "?" }

    fun doCheck() {
        checking = true
        info = null
        message = ""
        apkFile = null
        scope.launch {
            val r = UpdateChecker.check(url.trim())
            checking = false
            if (r == null) {
                message = Lang.s("检查失败：地址打不开或格式不对", "Check failed: unreachable or malformed")
                return@launch
            }
            if (r.versionCode <= currentCode) {
                message = Lang.s("已是最新版本（远端 ", "Up to date (remote ") + r.versionName + "）"
            } else {
                info = r
                message = Lang.s("发现新版本 ", "New version ") + r.versionName
            }
        }
    }

    fun doDownload() {
        val target = info ?: return
        val urls = mutableListOf<String>()
        if (target.apkUrl.isNotBlank()) urls += target.apkUrl
        urls += target.mirrors
        if (urls.isEmpty()) {
            message = Lang.s("清单里没有下载地址", "No download URL in manifest")
            return
        }
        downloading = true
        progress = 0f
        message = Lang.s("下载中…", "Downloading...")
        scope.launch {
            val dir = File(context.cacheDir, "updates")
            dir.mkdirs()
            val dest = File(dir, "whaleeye-" + target.versionName + ".apk")
            if (dest.exists()) dest.delete()
            val ok = UpdateChecker.downloadAny(urls, dest) { p -> progress = p }
            if (!ok) {
                downloading = false
                message = Lang.s("下载失败", "Download failed")
                return@launch
            }
            val digest = withContext(Dispatchers.IO) { UpdateChecker.sha256(dest) }
            downloading = false
            if (target.sha256.isNotBlank() && digest != target.sha256) {
                dest.delete()
                message = Lang.s("SHA-256 校验不通过，已删除文件", "SHA-256 mismatch, file deleted")
                return@launch
            }
            apkFile = dest
            message = Lang.s("下载完成并通过校验", "Downloaded and verified")
        }
    }

    fun doInstall() {
        val f = apkFile ?: return
        if (!UpdateInstaller.canInstall(context)) {
            message = Lang.s("需要先允许「安装未知应用」，已跳转设置", "Allow unknown-app installs first; opened Settings")
            UpdateInstaller.openInstallSettings(context)
            return
        }
        if (!UpdateInstaller.install(context, f)) {
            message = Lang.s("拉起安装器失败", "Failed to launch installer")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(Lang.s("P6 · 设置与更新", "P6 · Settings")) }
        item {
            InfoCard(
                listOf(
                    InfoItem("当前版本", currentName),
                    InfoItem("versionCode", currentCode.toString())
                )
            )
        }
        item { GroupTitle(Lang.s("悬浮窗", "Overlay")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("总开关", "Master switch"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovOn, onCheckedChange = { on ->
                        if (on) { ovOn = OverlayManager.show(ovCtx) } else { OverlayManager.hide(ovCtx); ovOn = false }
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("帧率", "FPS"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovFps, onCheckedChange = { v ->
                        ovFps = v; Prefs.setOverlayFps(ovCtx, v); restartOverlay()
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("网速", "Speed"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovNet, onCheckedChange = { v ->
                        ovNet = v; Prefs.setOverlayNet(ovCtx, v); restartOverlay()
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("信号强度", "Signal"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovSig, onCheckedChange = { v ->
                        ovSig = v; Prefs.setOverlaySignal(ovCtx, v); restartOverlay()
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("锁定位置", "Lock position"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovLock, onCheckedChange = { v ->
                        ovLock = v; Prefs.setOverlayLocked(ovCtx, v); restartOverlay()
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(Lang.s("文字靠右", "Align right"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("开启后默认位置靠右；网速数字跳动时会抖", "Right-aligned; live speed may jitter"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = ovAlignEnd, onCheckedChange = { v ->
                        ovAlignEnd = v; Prefs.setOverlayAlignEnd(ovCtx, v); restartOverlay()
                    })
                }
                Text(Lang.s("背景不透明度 ", "Opacity ") + ovAlpha.toInt() + "%", fontSize = 12.sp, color = textMain(), modifier = Modifier.padding(top = 10.dp))
                Slider(
                    value = ovAlpha,
                    onValueChange = { v -> val atEdge = v <= 0f || v >= 100f; if (atEdge && !alphaEdge) Haptics.edge(); alphaEdge = atEdge; ovAlpha = v; Prefs.setOverlayAlpha(ovCtx, v.toInt()) },
                    onValueChangeFinished = { restartOverlay() },
                    valueRange = 0f..100f
                )
                Text(Lang.s("文字大小 ", "Text size ") + ovSize.toInt() + "sp", fontSize = 12.sp, color = textMain())
                Slider(
                    value = ovSize,
                    onValueChange = { v -> val atEdge = v <= 10f || v >= 20f; if (atEdge && !sizeEdge) Haptics.edge(); sizeEdge = atEdge; ovSize = v; Prefs.setOverlayTextSize(ovCtx, v.toInt()) },
                    onValueChangeFinished = { restartOverlay() },
                    valueRange = 10f..20f
                )
                Button(
                    onClick = { Haptics.tap(); OverlayManager.resetPosition(ovCtx) },
                    modifier = Modifier.padding(top = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor())
                ) {
                    Text(Lang.s("恢复默认位置", "Reset position"), fontSize = 12.sp, color = textMain())
                }
            }
        }
        item { GroupTitle(Lang.s("界面", "Interface")) }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(Lang.s("页签显示在下方", "Tabs at bottom"), fontSize = 13.sp, color = textMain())
                Switch(colors = whaleSwitchColors(), checked = tabBottom, onCheckedChange = { onTabBottomChange(it) })
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(Lang.s("透明主题", "Transparent theme"), fontSize = 13.sp, color = textMain())
                }
                Switch(colors = whaleSwitchColors(), checked = glassOn, enabled = !hazeOn, onCheckedChange = { v ->
                    glassOn = v; Prefs.setGlassTheme(ovCtx, v); glassThemeState = v; WhaleLog.i("Theme", "glass -> " + v)
                })
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(Lang.s("haze 模糊（beta）", "haze blur (beta)"), fontSize = 13.sp, color = textMain())
                    Text(
                        Lang.s("仅推荐 Android 12+ 开启", "Recommended only on Android 12+"),
                        fontSize = 10.sp,
                        color = Color(0xFF7C87A0)
                    )
                }
                val canHaze = android.os.Build.VERSION.SDK_INT >= 31
                Switch(colors = whaleSwitchColors(), checked = hazeOn && canHaze, enabled = canHaze, onCheckedChange = { v ->
                    hazeOn = v; Prefs.setHazeBlur(ovCtx, v); hazeBlurState = v; WhaleLog.i("Theme", "haze -> " + v)
                })
            }
        }

        item { GroupTitle(Lang.s("终端权限（Shizuku）", "Terminal permission (Shizuku)")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(
                    ShizukuHelper.describe(ovCtx),
                    fontSize = 13.sp,
                    color = if (shizukuState == ShizukuHelper.State.GRANTED) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                )
                Text(
                    Lang.s(
                        "授权后可用 adb shell 级别命令（dumpsys / pm / settings 等）。不授权也能跑 getprop 这类基础命令。",
                        "Granted = full adb shell commands. Without it, basic ones like getprop still work."
                    ),
                    fontSize = 11.sp,
                    color = Color(0xFF7C87A0),
                    modifier = Modifier.padding(top = 6.dp)
                )
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { Haptics.tap();
                            if (ShizukuHelper.state(ovCtx) == ShizukuHelper.State.GRANTED) {
                                Log.d("Shizuku", "already granted")
                            } else if (!ShizukuHelper.request(ovCtx)) {
                                ShizukuHelper.openShizuku(ovCtx)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                    ) {
                        Text(Lang.s("请求授权", "Grant"), fontSize = 12.sp, color = onAccent())
                    }
                    Button(
                        onClick = { Haptics.tap(); ShizukuHelper.openShizuku(ovCtx) },
                        colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor())
                    ) {
                        Text(Lang.s("打开 Shizuku", "Open Shizuku"), fontSize = 12.sp, color = onSecondaryBtn())
                    }
                }
            }
        }
        item { GroupTitle(Lang.s("主题色", "Accent")) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp)).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Accent.values().forEach { a ->
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(Brush.horizontalGradient(listOf(a.color, a.secondary)), RoundedCornerShape(50))
                            .clickable(enabled = !hazeOn) { accentState = a; Prefs.setAccent(ovCtx, a.key); WhaleLog.i("Theme", "accent -> " + a.key) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (accentState == a) Text("✓", fontSize = 16.sp, color = onAccent())
                    }
                }
            }
        }

        item { GroupTitle(Lang.s("壁纸", "Wallpaper")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(
                    if (Wallpaper.path != null) Lang.s("已设置自定义壁纸", "Custom wallpaper set") else Lang.s("未设置壁纸（使用默认深色背景）", "No wallpaper (default dark background)"),
                    fontSize = 12.sp,
                    color = Color(0xFF7C87A0)
                )
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { Haptics.tap(); wpLauncher.launch("image/*") },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                    ) {
                        Text(Lang.s("选择壁纸", "Pick"), fontSize = 12.sp, color = onAccent())
                    }
                    if (Wallpaper.path != null) {
                        Button(
                            onClick = { Haptics.tap(); Wallpaper.clear(ovCtx); WhaleLog.i("Wallpaper", "cleared") },
                            colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor())
                        ) {
                            Text(Lang.s("清除", "Clear"), fontSize = 12.sp, color = textMain())
                        }
                    }
                }
            }
        }

        item { GroupTitle(Lang.s("日志", "Logs")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                Text(
                    "共 " + logCount + " 条（最多保留 500 条）",
                    fontSize = 12.sp,
                    color = Color(0xFF7C87A0)
                )
                Text(
                    Lang.s("记录启动、页面切换、命令执行、Shizuku、主题等状态", "Records startup, tab switch, commands, Shizuku, theme"),
                    fontSize = 11.sp,
                    color = Color(0xFF7C87A0),
                    modifier = Modifier.padding(top = 4.dp)
                )
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { Haptics.tap(); exportLauncher.launch(WhaleLog.exportName()) },
                        colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                    ) {
                        Text(Lang.s("导出日志", "Export"), fontSize = 12.sp, color = onAccent())
                    }
                    Button(
                        onClick = { Haptics.tap();
                            WhaleLog.clear()
                            WhaleLog.i("Log", "cleared")
                            logCount = WhaleLog.count()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor())
                    ) {
                        Text(Lang.s("清空日志", "Clear"), fontSize = 12.sp, color = textMain())
                    }
                }
            }
        }

        item { GroupTitle("Language") }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { Haptics.tap(); Lang.setEnglish(context, false) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!Lang.english) accentColor() else Color(0xFF3A3F55)
                    )
                ) {
                    Text("中文", fontSize = 13.sp, color = onAccent())
                }
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = { Haptics.tap(); Lang.setEnglish(context, true) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (Lang.english) accentColor() else Color(0xFF3A3F55)
                    )
                ) {
                    Text("English", fontSize = 13.sp, color = onAccent())
                }
            }
        }
        item { GroupTitle(Lang.s("更新源", "Update source")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(Lang.s("update.json 地址", "update.json URL"), fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { Haptics.tap(); if (!checking) doCheck() },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor()),
                    modifier = Modifier.padding(top = 12.dp)
                ) {
                    Text(if (checking) Lang.s("检查中…", "Checking...") else Lang.s("检查更新", "Check for updates"), fontSize = 13.sp, color = onAccent())
                }
            }
        }
        if (message.isNotBlank()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cardBg(RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    Text(message, fontSize = 13.sp, color = textMain())
                }
            }
        }
        info?.let { it ->
            item { GroupTitle(Lang.s("新版本详情", "Release notes")) }
            item {
                InfoCard(
                    listOf(
                        InfoItem("版本", it.versionName),
                        InfoItem("versionCode", it.versionCode.toString()),
                        InfoItem("最低要求", if (it.minSdk > 0) "SDK " + it.minSdk else "未声明"),
                        InfoItem("更新说明", it.changelog.ifBlank { "—" })
                    )
                )
            }
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .cardBg(RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    if (downloading) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = accentColor()
                        )
                        Text(
                            (progress * 100).toInt().toString() + "%",
                            fontSize = 11.sp,
                            color = textDim(),
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else if (apkFile == null) {
                        Button(
                            onClick = { Haptics.tap(); doDownload() },
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                        ) {
                            Text(Lang.s("下载 APK", "Download APK"), fontSize = 13.sp, color = onAccent())
                        }
                    } else {
                        Button(
                            onClick = { Haptics.tap(); doInstall() },
                            colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                        ) {
                            Text(Lang.s("安装更新", "Install update"), fontSize = 13.sp, color = onAccent())
                        }
                        Text(
                            apkFile!!.absolutePath,
                            fontSize = 10.sp,
                            color = textDim(),
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }
        item { GroupTitle(Lang.s("关于", "About")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
                Text("WhaleEye", fontSize = 17.sp, color = textMain())
                Text(
                    Lang.s("设备信息、网络与 VPN、WiFi 全景、测速、性能监控，一个 App 全看完。", "Device, network & VPN, WiFi, speed test and performance - all in one app."),
                    fontSize = 12.sp,
                    color = textDim(),
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    Lang.s("开发者：", "Developer: ") + DEVELOPER_NAME + Lang.s("  ·  开源协议：Apache-2.0", "  ·  License: Apache-2.0"),
                    fontSize = 12.sp,
                    color = textDim(),
                    modifier = Modifier.padding(top = 10.dp)
                )
                Text(
                    REPO_URL,
                    fontSize = 12.sp,
                    color = accentColor(),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        item { GroupTitle(Lang.s("声明", "Notices")) }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cardBg(RoundedCornerShape(16.dp))
                    .padding(18.dp)
            ) {
                Text(Lang.s("AI 生成声明", "AI disclosure"), fontSize = 12.sp, color = textMain())
                Text(
                    Lang.s("本项目包含大量由大语言模型生成的代码初稿，全部内容经过人工审核与重构；无法保证 AI 输出不存在第三方版权片段，使用者请自行评估风险。", "Substantial code was drafted by large language models, then reviewed and refactored by a human. No guarantee that AI output is free of third-party fragments; evaluate the risk yourself."),
                    fontSize = 11.sp,
                    color = textDim(),
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(Lang.s("隐私说明", "Privacy"), fontSize = 12.sp, color = textMain(), modifier = Modifier.padding(top = 12.dp))
                Text(
                    Lang.s("本应用不收集、不上传任何设备信息。仅在查询公网 IP 时访问第三方接口（myip.ipip.net、ident.me），测速时访问 Cloudflare，检查更新时访问你填写的更新源。除此之外没有其他网络行为。", "No device data is collected or uploaded. Network calls are limited to public-IP lookups (myip.ipip.net, ident.me), speed testing (Cloudflare), and your configured update source."),
                    fontSize = 11.sp,
                    color = textDim(),
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(Lang.s("免责声明", "Disclaimer"), fontSize = 12.sp, color = textMain(), modifier = Modifier.padding(top = 12.dp))
                Text(
                    Lang.s("本软件按「现状」提供，不提供任何明示或暗示的担保，不保证无漏洞，不对使用过程中产生的任何直接或间接损失承担责任。", "Provided AS IS, without warranty of any kind. No guarantee of being bug-free. The author is not liable for any damages arising from its use."),
                    fontSize = 11.sp,
                    color = textDim(),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}