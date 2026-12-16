package com.dafeiyu.whaleeye

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dafeiyu.whaleeye.info.DeviceInfoProvider
import com.dafeiyu.whaleeye.overlay.OverlayManager
import com.dafeiyu.whaleeye.info.InfoGroup
import com.dafeiyu.whaleeye.info.InfoItem
import com.dafeiyu.whaleeye.net.NetworkInfoProvider
import com.dafeiyu.whaleeye.net.PublicIpFetcher
import com.dafeiyu.whaleeye.net.PublicIpInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

private val BgColor = Color(0xFF0B1020)
private val CardColor = Color(0xFF141A2C)
private val _unused = Color(0xFF6E7C99)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WhaleLog.init(applicationContext)
        DevConfig.apply(applicationContext)
        Haptics.init(applicationContext)
        PerfStats.init(applicationContext)
        runCatching { KeepAliveService.sync(applicationContext) }
        runCatching { QuickCmdNotify.sync(applicationContext) }
        applyIntentTab(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { WhaleEyeApp() }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentTab(intent)
    }

    /** 指令切页后门：adb shell am start -n com.dafeiyu.whaleeye/.MainActivity --es tab perf */
    private fun applyIntentTab(intent: android.content.Intent?) {
        val raw = intent?.getStringExtra("tab")
            ?: intent?.getIntExtra("tab", -1)?.takeIf { it >= 0 }?.toString()
            ?: return
        val idx = parseTabArg(raw) ?: return
        NavBus.pendingTab = idx
        WhaleLog.i("Nav", "intent tab=" + raw + " -> " + idx)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        OverlayManager.onOrientationChanged(this)
    }
}

/** 指令切页总线：MainActivity 解析 intent，WhaleEyeApp 消费 */
object NavBus {
    var pendingTab by mutableStateOf<Int?>(null)
}

fun parseTabArg(raw: String): Int? = when (raw.trim().lowercase()) {
    "0", "device", "设备" -> 0
    "1", "network", "net", "网络" -> 1
    "2", "wifi" -> 2
    "3", "speed", "测速" -> 3
    "4", "perf", "performance", "fps", "hz", "性能", "刷新率" -> 4
    "5", "settings", "setting", "update", "设置" -> 5
    "6", "terminal", "term", "终端" -> 6
    else -> null
}

fun tabName(tab: Int): String = when (tab) {
    0 -> "device"; 1 -> "network"; 2 -> "wifi"; 3 -> "speed"
    4 -> "perf"; 5 -> "settings"; 6 -> "terminal"; else -> "?"
}

@Composable
fun WhaleEyeApp() {
    val context = LocalContext.current
    // 回来时停在上次打开/滑到的页面（读 Prefs；有 intent 后门时下面的 NavBus 会覆盖）
    var tab by rememberSaveable { mutableIntStateOf(Prefs.lastTab(context)) }
    var tabBottom by remember { mutableStateOf(Prefs.isTabBottom(context)) }
    remember { Lang.init(context); 0 }
    glassThemeState = Prefs.glassTheme(context)
    hazeBlurState = Prefs.hazeBlur(context)
    hazeSatState = Prefs.hazeSaturation(context)
    Wallpaper.init(context)
    accentState = Accent.values().firstOrNull { it.key == Prefs.accent(context) } ?: Accent.CREAM_BROWN
    lowPerfState = Prefs.lowPerf(context)
    val hazeState = remember { HazeState() }
    appHazeState = hazeState

    // 6 个普通页走 HorizontalPager；终端（6）仍单独点 >_ 进出，不在滑动序列里
    val pagerState = rememberPagerState(initialPage = if (tab in 0..5) tab else 0, pageCount = { 6 })

    // 指令切页后门（am start ... --es tab perf）
    LaunchedEffect(NavBus.pendingTab) {
        NavBus.pendingTab?.let { idx -> tab = idx; NavBus.pendingTab = null }
    }
    LaunchedEffect(tab) {
        WhaleLog.i("Nav", "tab -> " + tab + " (" + tabName(tab) + ")")
        if (tab in 0..5) Prefs.setLastTab(context, tab)
    }
    // 滑动 → 页签（等落定再同步，避免动画中途乱跳）
    LaunchedEffect(pagerState) {
        var first = true
        snapshotFlow { pagerState.settledPage }.collect { pg ->
            if (first) { first = false; return@collect }   // 忽略初值：别把冷启动时 intent 指定的页覆盖掉
            // 程序化翻页途中 settledPage 会经过中间页；只在滚动真正停下后才同步
            if (!pagerState.isScrollInProgress && tab != 6 && pg != tab) tab = pg
        }
    }
    // 页签 → 滑动
    LaunchedEffect(tab) {
        if (tab in 0..5 && pagerState.settledPage != tab) {
            pagerState.animateScrollToPage(tab)
        }
    }
    LaunchedEffect(Unit) {
        if (Prefs.overlayEnabled(context) && OverlayManager.canDraw(context)) {
            OverlayManager.show(context)
        }
    }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Box(Modifier.fillMaxSize()) {
            // 壁纸层
            val wp = Wallpaper.path
            if (wp != null) {
                val bmp = remember(wp) { BitmapFactory.decodeFile(wp) }
                if (bmp != null) {
                    // 原样壁纸；hazeSource 在这层。饱和度只在卡片内部生效（见 Theme.cardBg 的 RenderEffect），框外保持原样
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().hazeSource(hazeState),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(BgColor))
                }
            } else {
                Box(Modifier.fillMaxSize().background(BgColor))
            }
            val density = LocalDensity.current
            val statusTopDp = with(density) { WindowInsets.statusBars.getTop(this).toDp() }
            val navBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
            val tabBarH = 60.dp   // TabBar 行高：48dp 页签 + 上下各 6dp
            // haze 开：内容铺满全屏钻到页签后面，蒙版从「旧线」起糊/淡出（滚动留边 = 页签占的带）；
            // haze 关（默认）：保持旧布局——内容不钻页签，硬边。
            LaunchedEffect(tabBottom, statusTopDp, navBottomDp, hazeBlurState) {
                scrollPadTopDp = if (hazeBlurState && !tabBottom) (statusTopDp + tabBarH).value.roundToInt() else 0
                scrollPadBottomDp = if (hazeBlurState && tabBottom) (navBottomDp + tabBarH).value.roundToInt() else 0
            }
            val contentModifier = if (hazeBlurState) {
                Modifier
                    .fillMaxSize()
                    .edgeBlur(
                        enabled = true,
                        top = if (tabBottom) statusTopDp else statusTopDp + tabBarH,
                        bottom = if (tabBottom) navBottomDp + tabBarH else navBottomDp
                    )
            } else {
                Modifier
                    .fillMaxSize()
                    .then(if (!tabBottom) Modifier.padding(top = statusTopDp + tabBarH) else Modifier.statusBarsPadding())
                    .then(if (tabBottom) Modifier.padding(bottom = navBottomDp + tabBarH) else Modifier.navigationBarsPadding())
            }
            Scaffold(containerColor = Color.Transparent) { _ ->
              Box(Modifier.fillMaxSize()) {
                Box(contentModifier) {
                    val showTerminal = tab == 6
                    // 默认：6 页都保留在组合里（切页不丢状态）；低性能模式：只留当前页
                    if (!(lowPerfState && showTerminal)) {
                        Box(Modifier.fillMaxSize().alpha(if (showTerminal) 0f else 1f)) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                beyondViewportPageCount = if (lowPerfState) 0 else 5
                            ) { page ->
                                when (page) {
                                    0 -> DeviceScreen()
                                    1 -> NetworkScreen()
                                    2 -> WifiScreen()
                                    3 -> SpeedScreen()
                                    4 -> FpsScreen()
                                    else -> UpdateScreen(tabBottom) { v -> tabBottom = v; Prefs.setTabBottom(context, v) }
                                }
                            }
                        }
                    }
                    if (showTerminal) {
                        // 终端页盖在上面：wrapper 的 pointerInput 阻止点到背后隐藏的 pager
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) { awaitPointerEvent() }
                                    }
                                }
                        ) { TerminalScreen() }
                    }
                }
                // 悬浮页签（盖在内容上；内容从它背后滑过、由上面的 edgeBlur 在旧线处糊掉）
                if (!tabBottom) Box(Modifier.align(Alignment.TopCenter).statusBarsPadding()) { TabBar(tab, { tab = it }, hazeState) }
                else Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) { TabBar(tab, { tab = it }, hazeState) }
              }
            }             // Scaffold
    }                 // Box
    }                 // MaterialTheme
}                     // WhaleEyeApp

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit, hazeState: HazeState? = null) {
    // 终端页签（index 6）不在这一排里，选中它时把高亮压到最后一个，避免越界
    // 终端（index 6）不在这一排里：选中它时高亮停在最后一个普通页签，避免越界
    var lastNormal by remember { mutableIntStateOf(0) }
    LaunchedEffect(selected) { if (selected in 0..5) lastNormal = selected }
    val idx = if (selected > 5) lastNormal else selected
    val hazeOn = hazeBlurState && hazeState != null && android.os.Build.VERSION.SDK_INT >= 31
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
    BoxWithConstraints(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .then(if (hazeOn) Modifier.hazeEffect(hazeState!!, dev.chrisbanes.haze.HazeStyle(tints = emptyList(), blurRadius = 28.dp)) else Modifier)
            .background(if (hazeBlurState) Color(0x1AFFFFFF) else if (glassThemeState) GlassFill else BgColor)
            .then(if (hazeBlurState) Modifier.border(1.dp, Color(0x88FFFFFF), RoundedCornerShape(16.dp)) else Modifier)
    ) {
        val wide = maxWidth >= 620.dp
        if (wide) {
            TabRow(
                selectedTabIndex = idx,
                containerColor = Color.Transparent,
                indicator = { positions ->
                    if (selected <= 5) {
                        androidx.compose.material3.TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(positions[idx]),
                            color = if (hazeBlurState) HazeTabText else MaterialTheme.colorScheme.secondary
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { TabItems(selected, onSelect) }
        } else {
            ScrollableTabRow(
                selectedTabIndex = idx,
                containerColor = Color.Transparent,
                edgePadding = 2.dp,
                indicator = { positions ->
                    if (selected <= 5) {
                        androidx.compose.material3.TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(positions[idx]),
                            color = if (hazeBlurState) HazeTabText else MaterialTheme.colorScheme.secondary
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { TabItems(selected, onSelect) }
        }
    }
    Spacer(Modifier.width(8.dp))
    TerminalTab(selected == 6, hazeState) { onSelect(6) }
    }
}

@Composable
private fun TerminalTab(selected: Boolean, hazeState: HazeState? = null, onSelect: () -> Unit) {
    val hazeOn = hazeBlurState && hazeState != null && android.os.Build.VERSION.SDK_INT >= 31
    Box(
        modifier = Modifier
            .width(56.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(if (hazeOn) Modifier.hazeEffect(hazeState!!, dev.chrisbanes.haze.HazeStyle(tints = emptyList(), blurRadius = 28.dp)) else Modifier)
            .background(if (hazeBlurState) Color(0x1AFFFFFF) else if (glassThemeState) GlassFill else BgColor)
            .then(if (hazeBlurState) Modifier.border(1.dp, Color(0x88FFFFFF), RoundedCornerShape(16.dp)) else Modifier)
            .clickable { Haptics.tap(); onSelect() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            ">_",
            fontSize = 15.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            color = if (hazeBlurState) HazeTabText else if (selected) Color(0xFF9B8CFF) else Color(0xFF7C87A0)
        )
    }
}

@Composable
private fun TabItems(selected: Int, onSelect: (Int) -> Unit) {
    val tabColor = if (hazeBlurState) HazeTabText else LocalContentColor.current
    Tab(selected = selected == 0, onClick = { Haptics.tap(); onSelect(0) },
        text = { Text(Lang.s("设备", "Device"), fontSize = 14.sp, color = tabColor, maxLines = 1, softWrap = false) })
    Tab(selected = selected == 1, onClick = { Haptics.tap(); onSelect(1) },
        text = { Text(Lang.s("网络", "Network"), fontSize = 14.sp, color = tabColor, maxLines = 1, softWrap = false) })
    Tab(selected = selected == 2, onClick = { Haptics.tap(); onSelect(2) },
        text = { Text("WiFi", fontSize = 14.sp, color = tabColor, maxLines = 1, softWrap = false) })
    Tab(selected = selected == 3, onClick = { Haptics.tap(); onSelect(3) },
        text = { Text(Lang.s("测速", "Speed"), fontSize = 14.sp, color = tabColor, maxLines = 1, softWrap = false) })
    Tab(selected = selected == 4, onClick = { Haptics.tap(); onSelect(4) },
        text = { Text(Lang.s("性能", "Perf"), fontSize = 14.sp, color = tabColor, maxLines = 1, softWrap = false) })
    Tab(selected = selected == 5, onClick = { Haptics.tap(); onSelect(5) },
        text = { Text(Lang.s("设置", "Settings"), fontSize = 14.sp, color = tabColor, maxLines = 1, softWrap = false) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf(DeviceInfoProvider.collect(context)) }
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                groups = DeviceInfoProvider.collect(context)
                delay(400)
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        InfoList(groups, Lang.s("P1 · 设备信息", "P1 · Device"))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf(NetworkInfoProvider.collect(context)) }
    var info by remember { mutableStateOf<PublicIpInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }

    val lastAt = remember { AtomicLong(0L) }
    val lastFp = remember { arrayOf("") }

    fun reloadNetwork() {
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { NetworkInfoProvider.collect(context) }
            val fp = fresh.joinToString("|") { g -> g.title + g.items.joinToString(",") { it.value } }
            if (fp != lastFp[0]) {
                lastFp[0] = fp
                groups = fresh
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val handler = Handler(Looper.getMainLooper())
        var registered = false
        val cb = object : ConnectivityManager.NetworkCallback() {
            private fun onNetChange() {
                val now = System.currentTimeMillis()
                if (now - lastAt.get() < 800) return
                lastAt.set(now)
                reloadNetwork()
            }
            override fun onAvailable(network: Network) { onNetChange() }
            override fun onLost(network: Network) { onNetChange() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { onNetChange() }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (!registered) {
                        try {
                            cm?.registerDefaultNetworkCallback(cb, handler)
                            registered = true
                        } catch (e: Exception) {
                        }
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    if (registered) {
                        try {
                            cm?.unregisterNetworkCallback(cb)
                            registered = false
                        } catch (e: Exception) {
                        }
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (registered) {
                try {
                    cm?.unregisterNetworkCallback(cb)
                } catch (e: Exception) {
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        info = PublicIpFetcher.fetch()
        loading = false
    }

    val viaVpn = NetworkInfoProvider.isActiveVpn(context)
    val extra = listOf(
        InfoGroup(
            "公网出口", listOf(
                InfoItem("公网 IPv4", ipShown(loading, info?.ipv4, "未获取到")),
                InfoItem("公网 IPv6", ipShown(loading, info?.ipv6, "未获取到")),
                InfoItem("归属地", ipShown(loading, info?.location, "—")),
                InfoItem("查询源", if (loading) "查询中…" else (info?.source ?: info?.error ?: "—")),
                InfoItem("查询路径", if (viaVpn) "经 VPN 出口" else "直连（本应用未走 VPN）")
            )
        )
    )

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                groups = NetworkInfoProvider.collect(context)
                info = PublicIpFetcher.fetch()
                loading = false
                refreshing = false
            }
        },
        modifier = Modifier.fillMaxSize()
    ) {
        InfoList(groups + extra, Lang.s("P2 · 网络与 IP", "P2 · Network & IP"))
    }
}

private fun ipShown(loading: Boolean, value: String?, empty: String): String =
    if (loading) "查询中…" else (value ?: empty)

@Composable
fun InfoList(groups: List<InfoGroup>, subtitle: String) {
    val edgeHaptic = rememberEdgeHaptic()
    LazyColumn(
        modifier = Modifier.fillMaxSize().nestedScroll(edgeHaptic),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp + scrollPadTopDp.dp, bottom = 40.dp + scrollPadBottomDp.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(subtitle) }
        groups.forEach { g ->
            item(key = "t_" + g.title) { GroupTitle(g.title) }
            item(key = "c_" + g.title) { InfoCard(g.items) }
        }
    }
}

@Composable
fun ScreenHeader(subtitle: String) {
    Text(
        text = subtitle,
        fontSize = 11.sp,
        color = Color(0xFF4E5A73),
        modifier = Modifier.padding(start = 8.dp, top = 14.dp, bottom = 2.dp)
    )
}

@Composable
fun GroupTitle(t: String) {
    Text(
        text = Lang.label(t),
        fontSize = 12.sp,
        color = textDim2(),
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .padding(start = 8.dp, top = 12.dp, bottom = 1.dp)
            .background(if (Wallpaper.path != null && !hazeBlurState) accentState.secondary.copy(alpha = 0.65f) else Color.Transparent, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun InfoCard(items: List<InfoItem>) {
    Column(
        modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(16.dp))
    ) {
        items.forEachIndexed { i, item ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.label.isNotEmpty()) {
                    Text(
                        text = Lang.label(item.label),
                        fontSize = 12.sp,
                        color = textDim(),
                        modifier = Modifier.width(94.dp)
                    )
                }
                Text(
                    text = Lang.label(item.value),
                    fontSize = 14.sp,
                    color = textMain(),
                    modifier = Modifier.weight(1f)
                )
            }
            if (i != items.lastIndex) {
                HorizontalDivider(color = Color(0x14FFFFFF), thickness = 0.7.dp)
            }
        }
    }
}