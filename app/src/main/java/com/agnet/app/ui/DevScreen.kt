package com.agnet.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.agnet.app.App
import com.agnet.app.dev.RootfsPresets
import com.agnet.app.ui.theme.LocalPalette
import com.agnet.app.ui.theme.TerminalTheme
import com.agnet.app.ui.theme.TerminalThemes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DevScreen(app: App, onBack: () -> Unit, onOpenTerm: () -> Unit = {}) {
    val vm: DevViewModel = viewModel(
        key = "dev",
        factory = viewModelFactory { initializer { DevViewModel(app) } }
    )
    val ui by vm.ui.collectAsState()
    val s by app.settings.settings.collectAsState()
    val p = LocalPalette.current
    val term = TerminalThemes.byId(s.terminalTheme)
    val listState = rememberLazyListState()

    LaunchedEffect(ui.termText.isEmpty(), ui.running) {
        if (listState.layoutInfo.totalItemsCount == 0) return@LaunchedEffect
        withFrameNanos { }
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) listState.scrollToItem(total - 1)
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("工作区", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = p.bg,
                    titleContentColor = p.text,
                    navigationIconContentColor = p.text
                )
            )
        }
    ) { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { RootfsCard(ui, vm) }
            item { InstallCard(ui, vm) }
            item { CommandCard(ui, vm, onOpenTerm) }
            item { GitCard(ui, vm) }
            if (ui.termText.isNotEmpty() || ui.running) {
                item { TermOutput(ui, term) }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(p.card)
            .padding(16.dp),
        content = content
    )
}

@Composable
private fun SectionTitle(text: String) {
    val p = LocalPalette.current
    Text(text, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Text(text, color = p.sub, fontSize = 11.sp, lineHeight = 16.sp, modifier = modifier)
}

@Composable
private fun RootfsCard(ui: DevUiState, vm: DevViewModel) {
    val p = LocalPalette.current
    CardBox {
        SectionTitle("Linux 环境（proot）")
        Spacer(Modifier.height(4.dp))
        Hint(
            "AI 会在这个 Linux 环境里执行终端命令；工作区在 Linux 中挂载为 /root/workspace。" +
                "内置容器运行时（tawcroot/proot）只支持 arm64 设备。"
        )
        if (!ui.prootAvailable) {
            Spacer(Modifier.height(6.dp))
            Text("当前设备内置容器运行时不可用（仅 arm64 设备支持）。", color = p.warn, fontSize = 11.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (ui.roots.isEmpty()) {
            Hint("还没有安装 rootfs，先在下方下载一个（Alpine 最小，约 4MB）。")
        } else {
            ui.roots.forEach { root ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                root.name,
                                color = p.text,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            if (root.active) {
                                Spacer(Modifier.size(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = p.accent.copy(alpha = 0.25f)
                                ) {
                                    Text(
                                        "默认",
                                        color = p.accent,
                                        fontSize = 10.sp,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        Text("${root.label} · ${root.sizeText}", color = p.sub, fontSize = 11.sp)
                    }
                    if (!root.active) {
                        TextButton(
                            onClick = { vm.setActive(root.name) },
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) { Text("设为默认", fontSize = 12.sp) }
                    }
                    TextButton(
                        onClick = { vm.delete(root.name) },
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) { Text("删除", color = p.danger, fontSize = 12.sp) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun InstallCard(ui: DevUiState, vm: DevViewModel) {
    val p = LocalPalette.current
    CardBox {
        SectionTitle("下载 rootfs")
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (RootfsPresets.all + RootfsPresets.custom).forEach { preset ->
                Chip(
                    label = if (preset.approxMb > 0) "${preset.label} · ${preset.approxMb}MB" else preset.label,
                    selected = ui.presetId == preset.id,
                    onClick = { vm.setPreset(preset.id) }
                )
            }
        }
        val preset = RootfsPresets.byId(ui.presetId)
        if (preset.urls.size > 1) {
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                preset.urls.keys.forEach { key ->
                    Chip(
                        label = RootfsPresets.mirrorNames[key] ?: key,
                        selected = ui.mirror == key,
                        onClick = { vm.setMirror(key) }
                    )
                }
            }
        }
        if (preset.id == RootfsPresets.custom.id) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = ui.customUrl,
                onValueChange = vm::setCustomUrl,
                label = { Text("rootfs 下载地址（.tar.gz / .tar.xz / .tar.bz2）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = vm::install,
                enabled = !ui.installing,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = p.accent,
                    contentColor = Color.White,
                    disabledContainerColor = p.border,
                    disabledContentColor = p.sub
                )
            ) { Text(if (ui.installing) "安装中…" else "下载并安装") }
            Spacer(Modifier.size(10.dp))
            Hint(if (preset.id == RootfsPresets.custom.id) "任何 arm64 rootfs 压缩包"
            else "安装后自动设为默认")
        }
        if (ui.installing) {
            Spacer(Modifier.height(8.dp))
            val prog = ui.progress
            if (prog != null) {
                LinearProgressIndicator(
                    progress = { prog },
                    modifier = Modifier.fillMaxWidth(),
                    color = p.accent,
                    trackColor = p.border
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = p.accent,
                    trackColor = p.border
                )
            }
            Spacer(Modifier.height(4.dp))
            Hint(ui.status + if (prog != null) " ${(prog * 100).toInt()}%" else "")
        } else if (ui.status.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Hint(ui.status)
        }
        Spacer(Modifier.height(6.dp))
        Hint("提示：Alpine 最小最快；Ubuntu 带 apt 适合开发；Arch 约 830MB 较慢。")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            fontSize = 12.sp,
            color = if (selected) p.accent else p.sub,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CommandCard(ui: DevUiState, vm: DevViewModel, onOpenTerm: () -> Unit) {
    val p = LocalPalette.current
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("终端（持久 shell）", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f))
            if (ui.termAlive) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = p.accent.copy(alpha = 0.25f)
                ) {
                    Text(
                        "● ${ui.termTabs.firstOrNull { it.active }?.title ?: ""}",
                        color = p.accent,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = ui.command,
                onValueChange = { v ->
                    // 物理回车也会把 \n 塞进来：去掉并直接发送；其余实时转发（pty 模式 tty 即时回显）
                    if (v.endsWith("\n")) {
                        vm.setCommand(v.dropLast(1))
                        vm.sendTermLine()
                    } else {
                        vm.liveInput(v)
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { vm.sendTermLine() }),
                modifier = Modifier.weight(1f),
                placeholder = { Text("输入命令，回车发送", color = p.sub, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                textStyle = LocalTextStyle.current.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                )
            )
            Spacer(Modifier.size(8.dp))
            FilledIconButton(
                onClick = { vm.sendTermLine() },
                enabled = ui.command.isNotBlank(),
                modifier = Modifier.size(46.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = p.accent,
                    contentColor = Color.White,
                    disabledContainerColor = p.border,
                    disabledContentColor = p.sub
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "发送")
            }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TermBtn("重启 shell") { vm.termRestart() }
            TermBtn("清屏") { vm.clearOutput() }
            TermBtn("全屏终端") { onOpenTerm() }
        }
        Spacer(Modifier.height(6.dp))
        Hint(
            "同一 shell 进程跨命令保留目录与环境；输出实时显示。" +
                "非真终端（无提示符），命令卡住时用「重启 shell」。" +
                "下方 Git 面板与 AI 的 execute_shell 仍走一次性执行。"
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TermBtn(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = p.monoPanel
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            fontSize = 11.sp,
            color = if (enabled) p.text else p.sub
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitCard(ui: DevUiState, vm: DevViewModel) {
    val p = LocalPalette.current
    var message by remember { mutableStateOf("") }
    CardBox {
        SectionTitle("Git")
        Spacer(Modifier.height(4.dp))
        Hint("在默认 rootfs 中操作当前工作目录（/root/workspace）。没装 git 就先点「安装 git」。")
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GitAction("安装 git", !ui.running) {
                vm.runNow(
                    "command -v git >/dev/null 2>&1 && echo 'git 已安装' || " +
                        "(apk add --no-cache git 2>/dev/null || (apt-get update -y && apt-get install -y git))"
                )
            }
            GitAction("初始化", !ui.running) { vm.runNow("git init") }
            GitAction("状态", !ui.running) { vm.runNow("git status -sb") }
            GitAction("暂存全部", !ui.running) { vm.runNow("git add -A") }
            GitAction("日志", !ui.running) { vm.runNow("git log --oneline -15") }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("提交说明，如：init project", color = p.sub, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
            )
            Spacer(Modifier.size(8.dp))
            TextButton(
                onClick = {
                    val msg = message.trim()
                    if (msg.isNotEmpty() && !ui.running) {
                        val safe = msg.replace("'", "'\\''")
                        vm.runNow(
                            "git add -A && git -c user.name=Agentic -c user.email=agentic@local commit -m '$safe'"
                        )
                        message = ""
                    }
                },
                enabled = message.isNotBlank() && !ui.running
            ) { Text("提交", fontSize = 13.sp) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GitAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = p.monoPanel
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            fontSize = 12.sp,
            color = if (enabled) p.text else p.sub
        )
    }
}

@Composable
private fun TermOutput(ui: DevUiState, term: TerminalTheme) {
    val p = LocalPalette.current
    val scroll = rememberScrollState()
    var auto by remember { mutableStateOf(true) }
    LaunchedEffect(ui.termText) {
        if (!auto) return@LaunchedEffect
        withFrameNanos { }
        scroll.scrollTo(scroll.maxValue)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(term.background)
            .border(1.dp, p.border, RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (ui.termAlive) "终端输出 · ${ui.termTabs.firstOrNull { it.active }?.title ?: ""}" else "终端输出",
                color = term.foreground.copy(alpha = 0.55f),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = { auto = !auto },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
            ) {
                Text(
                    if (auto) "跟随底部" else "停止跟随",
                    fontSize = 10.sp,
                    color = term.foreground.copy(alpha = 0.75f)
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(scroll)
        ) {
            Text(
                text = ui.termText.ifBlank { "（暂无输出；在上方输入命令，回车发送）" },
                color = if (ui.termText.isBlank()) term.foreground.copy(alpha = 0.5f) else term.foreground,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
