package com.agnet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.agnet.app.App
import com.agnet.app.ui.theme.TerminalTheme
import com.agnet.app.ui.theme.TerminalThemes

/**
 * 全屏终端（Termux 风格）：整屏输出区 + 底部输入行 + 双排额外键位。
 * 与「工作区」页共享同一个持久 shell 会话（DevViewModel key = "dev"）。
 */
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

    LaunchedEffect(ui.termText) {
        if (!autoFollow) return@LaunchedEffect
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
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
                .padding(horizontal = 8.dp, vertical = 2.dp),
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
                Text(
                    if (ui.termAlive) "● ${ui.termShell}" else "未启动（发命令自动开 shell）",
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

        // 输出区
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = ui.termText.ifBlank { "（持久 shell · 输入命令，回车发送；没有 rootfs 时先在「工作区」页下载安装）" },
                color = if (ui.termText.isBlank()) fg.copy(alpha = 0.45f) else fg,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        // 输入行
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("λ", color = fg, fontSize = 14.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f)) {
                androidx.compose.material3.OutlinedTextField(
                    value = ui.command,
                    onValueChange = { v ->
                        if (v.endsWith("\n")) {
                            vm.setCommand(v.dropLast(1))
                            vm.termEnter()
                        } else {
                            vm.setCommand(v)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    singleLine = true,
                    placeholder = { Text("命令…", color = fg.copy(alpha = 0.4f), fontSize = 13.sp) },
                    textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = fg
                    ),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = fg,
                        unfocusedTextColor = fg.copy(alpha = 0.85f),
                        focusedIndicatorColor = fg,
                        unfocusedIndicatorColor = fg.copy(alpha = 0.3f),
                        focusedPlaceholderColor = fg.copy(alpha = 0.4f),
                        unfocusedPlaceholderColor = fg.copy(alpha = 0.4f),
                        focusedContainerColor = fg.copy(alpha = 0.06f),
                        unfocusedContainerColor = fg.copy(alpha = 0.04f),
                        cursorColor = fg
                    )
                )
            }
            Spacer(Modifier.width(6.dp))
            FilledIconButton(
                onClick = { vm.sendTermLine() },
                enabled = ui.command.isNotBlank(),
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(10.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = fg,
                    contentColor = term.background,
                    disabledContainerColor = fg.copy(alpha = 0.25f),
                    disabledContentColor = fg.copy(alpha = 0.4f)
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "发送")
            }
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
