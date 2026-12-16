package com.dafeiyu.whaleeye

import android.os.Build
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
    var ovLow1 by remember { mutableStateOf(Prefs.overlayLow1(ovCtx)) }
    var ovTemp by remember { mutableStateOf(Prefs.overlayTemp(ovCtx)) }
    var ovSoc by remember { mutableStateOf(Prefs.overlaySoc(ovCtx)) }
    var ovSf by remember { mutableStateOf(Prefs.overlaySf(ovCtx)) }
    var ovCpu by remember { mutableStateOf(Prefs.overlayCpu(ovCtx)) }
    var ovMem by remember { mutableStateOf(Prefs.overlayMem(ovCtx)) }
    var ovTwoCol by remember { mutableStateOf(Prefs.overlayTwoCol(ovCtx)) }
    val ovOn = OverlayManager.showing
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
    var lowPerfOn by remember { mutableStateOf(Prefs.lowPerf(ovCtx)) }
    var hapticsOn by remember { mutableStateOf(Prefs.hapticsEnabled(ovCtx)) }
    var keepAliveOn by remember { mutableStateOf(Prefs.keepAlive(ovCtx)) }
    var quickCmdOn by remember { mutableStateOf(Prefs.quickCmd(ovCtx)) }
    var pendingNotif by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pendingNotif?.invoke()
        pendingNotif = null
    }
    val overlayPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val ok = OverlayManager.canDraw(ovCtx)
        if (ok) OverlayManager.show(ovCtx)
        WhaleLog.i("Overlay", "perm result canDraw=" + ok + " shown=" + ovOn)
    }
    fun withNotifPermission(block: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ovCtx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingNotif = block
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else block()
    }
    var hazeSat by remember { mutableStateOf(Prefs.hazeSaturation(ovCtx).toFloat()) }
    var satPrev by remember { mutableStateOf(hazeSat.toInt()) }
    var satAcc by remember { mutableStateOf(0) }
    val edgeHaptic = rememberEdgeHaptic()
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
    var ovSize by remember { mutableStateOf(Prefs.overlayTextSize(ovCtx).toFloat()) }
    var alphaPrev by remember { mutableStateOf(ovAlpha.toInt()) }
    var alphaAcc by remember { mutableStateOf(0) }
    var sizePrev by remember { mutableStateOf(ovSize.toInt()) }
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
        WhaleLog.i("Update", "check start (current=" + currentCode + ")")
        scope.launch {
            val r = UpdateChecker.check(url.trim())
            checking = false
            if (r == null) {
                message = Lang.s("检查失败：地址打不开或格式不对", "Check failed: unreachable or malformed")
                WhaleLog.i("Update", "check failed")
                return@launch
            }
            WhaleLog.i("Update", "remote code=" + r.versionCode + " name=" + r.versionName)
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
        WhaleLog.i("Update", "download start " + target.versionName)
        scope.launch {
            val dir = File(context.cacheDir, "updates")
            dir.mkdirs()
            val dest = File(dir, "whaleeye-" + target.versionName + ".apk")
            if (dest.exists()) dest.delete()
            val ok = UpdateChecker.downloadAny(urls, dest) { p -> progress = p }
            if (!ok) {
                downloading = false
                message = Lang.s("下载失败", "Download failed")
                WhaleLog.i("Update", "download failed")
                return@launch
            }
            val digest = withContext(Dispatchers.IO) { UpdateChecker.sha256(dest) }
            downloading = false
            if (target.sha256.isNotBlank() && digest != target.sha256) {
                dest.delete()
                message = Lang.s("SHA-256 校验不通过，已删除文件", "SHA-256 mismatch, file deleted")
                WhaleLog.i("Update", "sha256 mismatch, deleted")
                return@launch
            }
            apkFile = dest
            message = Lang.s("下载完成并通过校验", "Downloaded and verified")
            WhaleLog.i("Update", "download verified sha=" + digest.take(12))
        }
    }

    fun doInstall() {
        val f = apkFile ?: return
        if (!UpdateInstaller.canInstall(context)) {
            message = Lang.s("需要先允许「安装未知应用」，已跳转设置", "Allow unknown-app installs first; opened Settings")
            WhaleLog.i("Update", "install permission needed")
            UpdateInstaller.openInstallSettings(context)
            return
        }
        val ok = UpdateInstaller.install(context, f)
        WhaleLog.i("Update", "install launch " + (if (ok) "ok" else "failed"))
        if (!ok) {
            message = Lang.s("拉起安装器失败", "Failed to launch installer")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().nestedScroll(edgeHaptic),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp + scrollPadTopDp.dp, bottom = 40.dp + scrollPadBottomDp.dp),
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
                        if (on) {
                            if (!OverlayManager.canDraw(ovCtx)) {
                                // 没授「显示在其他应用上层」→ 拉起系统授权页
                                WhaleLog.i("Overlay", "request overlay permission")
                                try {
                                    overlayPermLauncher.launch(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ovCtx.packageName))
                                    )
                                } catch (e: Throwable) { }
                            } else {
                                OverlayManager.show(ovCtx)
                            }
                        } else {
                            OverlayManager.hide(ovCtx)
                        }
                        WhaleLog.i("Overlay", "master -> " + ovOn)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("刷新率", "Refresh rate"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovFps, onCheckedChange = { v ->
                        ovFps = v; Prefs.setOverlayFps(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "refreshrate -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("帧率", "FPS"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovSf, onCheckedChange = { v ->
                        ovSf = v; Prefs.setOverlaySf(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "sfFps -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("网速", "Speed"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovNet, onCheckedChange = { v ->
                        ovNet = v; Prefs.setOverlayNet(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "net -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("信号强度", "Signal"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovSig, onCheckedChange = { v ->
                        ovSig = v; Prefs.setOverlaySignal(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "signal -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("1% Low 帧率", "1% Low FPS"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovLow1, onCheckedChange = { v ->
                        ovLow1 = v; Prefs.setOverlayLow1(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "low1 -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("温度（电池）", "Temperature"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovTemp, onCheckedChange = { v ->
                        ovTemp = v; Prefs.setOverlayTemp(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "temp -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Lang.s("SOC 温度", "SOC temperature"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("SoC 传感器温度（需要 Shizuku）", "SoC sensor temperature (needs Shizuku)"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = ovSoc, onCheckedChange = { v ->
                        ovSoc = v; Prefs.setOverlaySoc(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "socTemp -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("CPU 占用", "CPU usage"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovCpu, onCheckedChange = { v ->
                        ovCpu = v; Prefs.setOverlayCpu(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "cpu -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("内存占用", "Memory usage"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovMem, onCheckedChange = { v ->
                        ovMem = v; Prefs.setOverlayMem(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "mem -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Lang.s("双列排版", "Two columns"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("显示项多时两列并排，更紧凑", "Pairs items into two columns when several are on"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = ovTwoCol, onCheckedChange = { v ->
                        ovTwoCol = v; Prefs.setOverlayTwoCol(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "twoCol -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("锁定位置", "Lock position"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = ovLock, onCheckedChange = { v ->
                        ovLock = v; Prefs.setOverlayLocked(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "lock -> " + v)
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
                        ovAlignEnd = v; Prefs.setOverlayAlignEnd(ovCtx, v); restartOverlay(); WhaleLog.i("Overlay", "alignEnd -> " + v)
                    })
                }
                Text(Lang.s("背景不透明度 ", "Opacity ") + ovAlpha.toInt() + "%", fontSize = 12.sp, color = textMain(), modifier = Modifier.padding(top = 10.dp))
                Slider(
                    value = ovAlpha,
                    onValueChange = { v ->
                        val iv = v.toInt()
                        if (iv != alphaPrev) {
                            alphaAcc += iv - alphaPrev
                            alphaPrev = iv
                            if (alphaAcc >= 10) { alphaAcc = 0; Haptics.tick() }
                            else if (alphaAcc <= -10) { alphaAcc = 0; Haptics.tick() }
                        }
                        ovAlpha = v
                        Prefs.setOverlayAlpha(ovCtx, iv)
                    },
                    onValueChangeFinished = { alphaAcc = 0; restartOverlay(); WhaleLog.i("Overlay", "alpha -> " + ovAlpha.toInt()) },
                    valueRange = 0f..100f,
                    colors = whaleSliderColors()
                )
                Text(Lang.s("文字大小 ", "Text size ") + ovSize.toInt() + "sp", fontSize = 12.sp, color = textMain())
                Slider(
                    value = ovSize,
                    onValueChange = { v ->
                        val iv = v.toInt()
                        if (iv != sizePrev) { sizePrev = iv; Haptics.tick() }
                        ovSize = v
                        Prefs.setOverlayTextSize(ovCtx, iv)
                    },
                    onValueChangeFinished = { restartOverlay(); WhaleLog.i("Overlay", "size -> " + ovSize.toInt()) },
                    valueRange = 10f..20f,
                    colors = whaleSliderColors()
                )
                Button(
                    onClick = { Haptics.tap(); OverlayManager.resetPosition(ovCtx); WhaleLog.i("Overlay", "position reset") },
                    modifier = Modifier.padding(top = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor())
                ) {
                    Text(Lang.s("恢复默认位置", "Reset position"), fontSize = 12.sp, color = textMain())
                }
            }
        }
        item { GroupTitle(Lang.s("界面", "Interface")) }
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
                    Text(Lang.s("页签显示在下方", "Tabs at bottom"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = tabBottom, onCheckedChange = { WhaleLog.i("Settings", "tabBottom -> " + it); onTabBottomChange(it) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.s("透明主题", "Transparent theme"), fontSize = 13.sp, color = textMain())
                    Switch(colors = whaleSwitchColors(), checked = glassOn, enabled = !hazeOn, onCheckedChange = { v ->
                        glassOn = v; Prefs.setGlassTheme(ovCtx, v); glassThemeState = v; WhaleLog.i("Theme", "glass -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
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
                if (hazeOn) {
                    Text(Lang.s("haze 饱和度 ", "haze saturation ") + hazeSat.toInt() + "%", fontSize = 12.sp, color = textMain(), modifier = Modifier.padding(top = 10.dp))
                    Slider(
                        value = hazeSat,
                        onValueChange = { v ->
                            val iv = v.toInt()
                            if (iv != satPrev) {
                                satAcc += iv - satPrev
                                satPrev = iv
                                if (satAcc >= 10) { satAcc = 0; Haptics.tick() }
                                else if (satAcc <= -10) { satAcc = 0; Haptics.tick() }
                            }
                            hazeSat = v
                            hazeSatState = iv
                            Prefs.setHazeSaturation(ovCtx, iv)
                        },
                        onValueChangeFinished = { satAcc = 0; WhaleLog.i("Theme", "hazeSat -> " + hazeSat.toInt()) },
                        valueRange = 100f..200f,
                        colors = whaleSliderColors()
                    )
                    Text(
                        Lang.s("给壁纸源叠饱和度（ColorMatrix），模糊玻璃采样到的颜色更艳", "Saturation ColorMatrix on the wallpaper source; the blurred glass picks it up"),
                        fontSize = 10.sp,
                        color = Color(0xFF7C87A0)
                    )
                }
            }
        }
        item { GroupTitle(Lang.s("功能", "Features")) }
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
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Lang.s("低性能模式", "Low performance mode"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("开启：离开页面立即释放占用（不保留状态、不后台统计）；关闭：保留页面状态并在后台继续统计", "On: release a page once you leave it. Off: keep page state and stats in background"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = lowPerfOn, onCheckedChange = { v ->
                        lowPerfOn = v
                        Prefs.setLowPerf(ovCtx, v)
                        lowPerfState = v
                        PerfStats.onSettingsChanged()
                        WhaleLog.i("Settings", "lowPerf -> " + v)
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Lang.s("震动触感", "Haptic feedback"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("关闭即完全停用点击/滑块触感（仅线性马达生效，转子马达本来就不震）", "Turn off to disable all tap/slider haptics (linear motors only)"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = hapticsOn, onCheckedChange = { v ->
                        hapticsOn = v
                        Prefs.setHapticsEnabled(ovCtx, v)
                        WhaleLog.i("Haptics", "enabled -> " + v)
                        if (v) Haptics.tap()
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Lang.s("后台保活", "Background keep-alive"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("前台服务常驻一条静默通知，进程不容易被系统杀；后台统计和悬浮窗更稳", "A low-priority foreground service keeps the process alive for background stats and overlay"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = keepAliveOn, onCheckedChange = { v ->
                        if (!v) {
                            keepAliveOn = false; Prefs.setKeepAlive(ovCtx, false); KeepAliveService.sync(ovCtx)
                            WhaleLog.i("KeepAlive", "off")
                        } else withNotifPermission {
                            keepAliveOn = true; Prefs.setKeepAlive(ovCtx, true); KeepAliveService.sync(ovCtx)
                            WhaleLog.i("KeepAlive", "on")
                        }
                    })
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(Lang.s("通知栏快捷命令", "Notification quick commands"), fontSize = 13.sp, color = textMain())
                        Text(
                            Lang.s("下拉通知栏点「输入命令」直接跑 shell（Shizuku），结果写回通知", "Type a shell command right from the notification shade; the output is written back"),
                            fontSize = 10.sp,
                            color = Color(0xFF7C87A0)
                        )
                    }
                    Switch(colors = whaleSwitchColors(), checked = quickCmdOn, onCheckedChange = { v ->
                        if (!v) {
                            quickCmdOn = false; Prefs.setQuickCmd(ovCtx, false); QuickCmdNotify.sync(ovCtx)
                            WhaleLog.i("QuickCmd", "off")
                        } else withNotifPermission {
                            quickCmdOn = true; Prefs.setQuickCmd(ovCtx, true); QuickCmdNotify.sync(ovCtx)
                            WhaleLog.i("QuickCmd", "on")
                        }
                    })
                }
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
                    Lang.s("共 ", "Total ") + logCount + Lang.s(" 条（最多保留 500 条）", " entries (max 500)"),
                    fontSize = 12.sp,
                    color = Color(0xFF7C87A0)
                )
                Text(
                    Lang.s("记录启动、切页、主题/壁纸/语言/开关、测速、更新、终端命令等", "Records startup, tabs, theme, wallpaper, language, switches, speed, updates, commands"),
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