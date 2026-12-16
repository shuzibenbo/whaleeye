package com.dafeiyu.whaleeye

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dafeiyu.whaleeye.terminal.ShellRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val T_CARD = Color(0xFF141A2C)
private val T_DIM = Color(0xFF7C87A0)
private val T_GREEN = Color(0xFF4ADE80)
private val T_ORANGE = Color(0xFFFBBF24)
private val T_ACCENT = Color(0xFF9B8CFF)

private val PRESETS = listOf(
    "getprop ro.product.model",
    "getprop ro.build.version.release",
    "wm size",
    "wm density",
    "pm list packages -3",
    "dumpsys battery",
    "ip addr show wlan0",
    "top -b -n 1 | head -15",
)

@Composable
fun TerminalScreen() {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val edgeHaptic = rememberEdgeHaptic()
    var cmds by remember { mutableStateOf(Prefs.quickCmds(ctx).let { if (it.isEmpty()) PRESETS else it }) }
    var showAdd by remember { mutableStateOf(false) }
    var newCmd by remember { mutableStateOf("") }
    var editingIdx by remember { mutableStateOf(-1) }
    var cmd by remember { mutableStateOf("getprop ro.product.model") }
    var output by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf(ShellRunner.currentLevel()) }
    var lastCmd by remember { mutableStateOf("") }

    fun exec(text: String) {
        if (text.isBlank() || running) return
        running = true
        lastCmd = text
        WhaleLog.i("Term", "exec: " + text)
        scope.launch {
            try {
                val t0 = System.currentTimeMillis()
                val result = withContext(Dispatchers.IO) {
                    try { ShellRunner.run(text) } catch (t: Throwable) { "[异常] " + (t.message ?: t.javaClass.simpleName) }
                }
                val cost = System.currentTimeMillis() - t0
                level = ShellRunner.currentLevel()
                output = result + "\n\n(" + cost + " ms · " + ShellRunner.describe(level) + ")"
                WhaleLog.i("Term", "done in " + cost + "ms, len=" + result.length)
            } catch (t: Throwable) {
                output = "[异常] " + (t.message ?: t.javaClass.simpleName)
                WhaleLog.i("Term", "error: " + (t.message ?: t.javaClass.simpleName))
            } finally {
                running = false
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(if (editingIdx >= 0) Lang.s("\u7f16\u8f91\u5feb\u6377\u547d\u4ee4", "Edit preset") else Lang.s("\u6dfb\u52a0\u5feb\u6377\u547d\u4ee4", "Add preset")) },
            text = {
                OutlinedTextField(
                    value = newCmd,
                    onValueChange = { newCmd = it },
                    label = { Text(Lang.s("\u547d\u4ee4", "Command")) },
                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                )
            },
            confirmButton = {
                TextButton(onClick = { Haptics.tap();
                    val c = newCmd.trim()
                    if (c.isNotEmpty()) {
                        cmds = if (editingIdx >= 0) cmds.toMutableList().also { it[editingIdx] = c } else cmds + c
                        Prefs.setQuickCmds(ctx, cmds)
                        newCmd = ""
                        editingIdx = -1
                        showAdd = false
                    }
                }) { Text(if (editingIdx >= 0) Lang.s("\u4fdd\u5b58", "Save") else Lang.s("\u6dfb\u52a0", "Add")) }
            },
            dismissButton = {
                TextButton(onClick = { Haptics.tap(); showAdd = false }) { Text(Lang.s("\u53d6\u6d88", "Cancel")) }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp).nestedScroll(edgeHaptic),
        contentPadding = PaddingValues(top = 6.dp + scrollPadTopDp.dp, bottom = 40.dp + scrollPadBottomDp.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(Lang.s("P7 · 终端", "P7 · Terminal")) }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().cardBg(RoundedCornerShape(14.dp)).padding(12.dp)
            ) {
                Text(
                    if (level == ShellRunner.Level.SHIZUKU) Lang.s("Shizuku 已授权（shell 权限）", "Shizuku granted (shell)")
                    else Lang.s("普通权限（受限命令）", "App UID (limited)"),
                    fontSize = 12.sp,
                    color = if (level == ShellRunner.Level.SHIZUKU) T_GREEN else T_ORANGE
                )
            }
        }

        item {
            OutlinedTextField(
                value = cmd,
                onValueChange = { cmd = it },
                label = { Text(Lang.s("命令", "Command"), fontSize = 11.sp) },
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                maxLines = 3
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { Haptics.tap(); exec(cmd) },
                    colors = ButtonDefaults.buttonColors(containerColor = accentColor())
                ) {
                    Text(if (running) Lang.s("执行中…", "Running...") else Lang.s("执行", "Run"), fontSize = 13.sp, color = onAccent())
                }
                Button(
                    onClick = { Haptics.tap(); output = "" },
                    colors = ButtonDefaults.buttonColors(containerColor = secondaryBtnColor())
                ) {
                    Text(Lang.s("清空", "Clear"), fontSize = 13.sp, color = onSecondaryBtn())
                }
            }
        }

        if (output.isNotEmpty()) {
            item { GroupTitle(Lang.s("输出", "Output") + "  $ " + lastCmd) }
            item {
                Text(
                    output,
                    fontSize = 12.sp,
                    color = textMain(),
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .cardBg(RoundedCornerShape(14.dp))
                        .padding(12.dp)
                )
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GroupTitle(Lang.s("快捷命令", "Presets"))
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = { Haptics.tap(); editingIdx = -1; newCmd = ""; showAdd = true }) {
                    Text(Lang.s("+ 添加", "+ Add"), fontSize = 12.sp, color = accentColor())
                }
            }
        }
        items(cmds.size) { idx ->
            val p = cmds[idx]
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = { Haptics.tap(); cmd = p; exec(p) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (hazeBlurState) Color(0x22FFFFFF) else Color(0xFF1E2537))
                ) {
                    Text(p, fontSize = 12.sp, color = textMain(), fontFamily = FontFamily.Monospace, maxLines = 1)
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { Haptics.tap(); editingIdx = idx; newCmd = p; showAdd = true },
                    colors = ButtonDefaults.buttonColors(containerColor = if (hazeBlurState) Color(0x22FFFFFF) else Color(0xFF1E2A3A))
                ) {
                    Text("✎", fontSize = 13.sp, color = Color(0xFF9B8CFF))
                }
                Spacer(Modifier.width(6.dp))
                Button(
                    onClick = { Haptics.tap();
                        cmds = cmds.filterIndexed { i, _ -> i != idx }
                        Prefs.setQuickCmds(ctx, cmds)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (hazeBlurState) Color(0x33FF4444) else Color(0xFF3A2028))
                ) {
                    Text("×", fontSize = 14.sp, color = Color(0xFFF87171))
                }
            }
        }
        item { Text("", fontSize = 8.sp) }
    }
}