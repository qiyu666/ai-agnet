package com.agnet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.agnet.app.App
import com.agnet.app.ui.theme.TerminalTheme
import com.agnet.app.ui.theme.TerminalThemes

/**
 * 全屏终端（Termux 风格）：整屏输出区 + 底部两排额外键位。
 * 点屏幕任意空白处弹出软键盘，输入写入隐藏焦点框；⏎ / 键盘发送即提交该行。
 * 与「工作区」页共享同一个持久 shell 会话（DevViewModel key = "dev"）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TermScreen(app: App, onBack: () -> Unit) {
    val vm: DevViewModel = viewModel(
        key = "dev",
        factory = viewModelFactory { initializer { DevViewModel(app) } }
    )
    val ui by vm.ui.collectAsState()
    val s by app.settings.settings.collectAsState()
    val term = TerminalThemes.byId(s.terminalTheme)
    val fg = term.foreground
    val scroll = rememberScrollState()
    var autoFollow by remember { mutableStateOf(true) }

    // 隐藏焦点框：持有输入文本；点屏幕任意处把焦点拉到这里并弹出软键盘。
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val topBarInteraction = remember { MutableInteractionSource() }
    val outputInteraction = remember { MutableInteractionSource() }

    fun showKeyboard() {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    LaunchedEffect(ui.termText) {
        if (!autoFollow) return@LaunchedEffect
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }

    LaunchedEffect(Unit) {
        vm.refresh()
        vm.ensureTermTab()
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(term.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // 顶栏
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .clickable(
                    indication = null,
                    interactionSource = topBarInteraction,
                    onClick = { showKeyboard() }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = fg,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Text("终端", color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                val curTab = ui.termTabs.firstOrNull { it.active }
                Text(
                    if (curTab != null && ui.termAlive) "● ${curTab.title}"
                    else if (curTab != null) "○ ${curTab.title}（未启动）"
                    else "无标签（点下方 ＋ 新开一个）",
                    color = if (ui.termAlive) fg.copy(alpha = 0.8f) else fg.copy(alpha = 0.45f),
                    fontSize = 10.sp
                )
            }
            TextButton(
                onClick = { vm.termRestart() },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            ) { Text("重启", fontSize = 12.sp, color = fg) }
            TextButton(
                onClick = { vm.clearOutput() },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            ) { Text("清屏", fontSize = 12.sp, color = fg) }
            TextButton(
                onClick = { autoFollow = !autoFollow },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)
            ) {
                Text(if (autoFollow) "跟随" else "暂停跟随", fontSize = 12.sp, color = fg.copy(alpha = 0.8f))
            }
        }

        // 标签页（每个标签 = 一个独立 shell 窗口；同一 rootfs 可开多个）
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ui.termTabs.forEach { t ->
                TabChip(
                    title = t.title,
                    selected = t.active,
                    onSelect = { vm.switchTermTab(t.id) },
                    onClose = { vm.closeTermTab(t.id) },
                    fg = fg
                )
            }
            // ＋ 新标签（开在当前默认 rootfs 上）
            Surface(
                onClick = { vm.newTermTab() },
                shape = RoundedCornerShape(10.dp),
                color = fg.copy(alpha = 0.05f)
            ) {
                Text(
                    "＋",
                    color = fg.copy(alpha = 0.7f),
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // 输入行：真 pty 模式隐藏（按键实时转发，tty 回显直接出现在输出底部提示符后，Termux 式）；
        // 管道回退模式保留可见输入行
        Row(
            Modifier
                .fillMaxWidth()
                .then(
                    if (ui.termPtyMode) Modifier.height(0.dp)
                    else Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
                )
                .clickable(
                    indication = null,
                    interactionSource = outputInteraction,
                    onClick = { showKeyboard() }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!ui.termPtyMode) {
                Text(
                    text = "#",
                    color = fg,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            BasicTextField(
                value = ui.command,
                onValueChange = { v ->
                    if (v.endsWith("\n")) {
                        vm.setCommand(v.dropLast(1))
                        vm.termEnter()
                    } else {
                        vm.liveInput(v)
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .focusRequester(focusRequester)
                    .weight(1f),
                textStyle = LocalTextStyle.current.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = fg
                ),
                cursorBrush = SolidColor(fg),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { vm.termEnter() })
            )
        }

        // 输出区：点空白弹键盘
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scroll)
                .clickable(
                    indication = null,
                    interactionSource = outputInteraction,
                    onClick = { showKeyboard() }
                )
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = ui.termText.ifBlank { "（持久 shell · 点屏幕任意处弹出键盘输入命令，⏎ 发送；没有 rootfs 时先在「工作区」页下载安装）" },
                color = if (ui.termText.isBlank()) fg.copy(alpha = 0.45f) else fg,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // 额外键位（Termux extra-keys 风格）
        val keyBg = fg.copy(alpha = 0.08f)
        val keyFg = fg.copy(alpha = 0.85f)
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            TermKey("ESC", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B") }
            TermKey("/", keyBg, keyFg, Modifier.weight(1f)) { vm.appendInput("/") }
            TermKey("—", keyBg, keyFg, Modifier.weight(1f)) { vm.appendInput("—") }
            TermKey("HOME", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[H") }
            TermKey("↑", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[A") }
            TermKey("END", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[F") }
            TermKey("PGUP", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[5~") }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            TermKey("⏎", keyBg, keyFg, Modifier.weight(1.3f)) { vm.termEnter() }
            TermKey("⌃C", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u0003") }
            TermKey("ALT", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B") }
            TermKey("←", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[D") }
            TermKey("↓", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[B") }
            TermKey("→", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[C") }
            TermKey("PGDN", keyBg, keyFg, Modifier.weight(1f)) { vm.sendRaw("\u001B[6~") }
        }
    }
}

@Composable
private fun TabChip(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    fg: Color
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) fg.copy(alpha = 0.18f) else fg.copy(alpha = 0.05f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect() }
            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = if (selected) fg else fg.copy(alpha = 0.6f),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = FontFamily.Monospace
        )
        if (!title.isBlank()) {
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .size(16.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Text("×", color = fg.copy(alpha = if (selected) 0.9f else 0.5f), fontSize = 10.sp)
            }
        }
    }
}

@Composable
private fun TermKey(label: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
    }
}
