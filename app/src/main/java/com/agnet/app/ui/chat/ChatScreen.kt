package com.agnet.app.ui.chat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.agnet.app.App
import com.agnet.app.api.ProviderPreset
import com.agnet.app.data.MessageEntity
import com.agnet.app.data.repo.ExtraJson
import com.agnet.app.data.repo.TcJson
import com.agnet.app.ui.MarkdownText
import com.agnet.app.ui.TypingDots
import com.agnet.app.ui.theme.LocalPalette
import com.agnet.app.ui.theme.Palette
import com.google.gson.Gson
import kotlinx.coroutines.launch

private val SUGGESTIONS = listOf(
    "帮我写一段周报模板",
    "用三句话解释什么是大语言模型",
    "用 Python 写一个猜数字游戏并在终端里运行",
    "把“今天天气真好”翻译成英文和日文"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    app: App,
    convId: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val vm: ChatViewModel = viewModel(
        key = "chat_$convId",
        factory = viewModelFactory { initializer { ChatViewModel(app, convId) } }
    )
    val ui by vm.ui.collectAsState()
    val settings by app.settings.settings.collectAsState()
    val p = LocalPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var deleteConvOpen by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var optionMsg by remember { mutableStateOf<MessageEntity?>(null) }
    var modelMenuOpen by remember { mutableStateOf(false) }
    /** 进入对话后是否已自动滚到最新一次（避免重复）。 */
    var hasAutoScrolled by remember { mutableStateOf(false) }

    /** 是否贴近列表底部（用于决定是否显示「↓」按钮）。 */
    val isAtBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            if (info.totalItemsCount == 0) return@derivedStateOf true
            val last = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
            last.index >= info.totalItemsCount - 2
        }
    }

    // 进入对话：等消息加载且 LazyColumn 测量完成后，滚到最新消息（底部）
    LaunchedEffect(ui.messages.size) {
        if (hasAutoScrolled) return@LaunchedEffect
        if (ui.messages.isEmpty()) return@LaunchedEffect
        // 等 3 帧让 LazyColumn 完成首次测量，scrollToItem 才可靠
        repeat(3) { withFrameNanos { } }
        val total = listState.layoutInfo.totalItemsCount
        if (total > 1) {
            listState.scrollToItem(total - 1)
        }
        hasAutoScrolled = true
    }

    // 新消息 / 流式追加时自动跟随到底
    LaunchedEffect(ui.messages.size, ui.isStreaming, ui.streamText.length, ui.streamReasoning.length) {
        if (ui.messages.isEmpty()) return@LaunchedEffect
        withFrameNanos { }
        val total = listState.layoutInfo.totalItemsCount
        if (total == 0) return@LaunchedEffect
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (lastVisible >= total - 3 || ui.isStreaming) {
            listState.scrollToItem(total - 1)
        }
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = p.bg,
                    titleContentColor = p.text,
                    navigationIconContentColor = p.text,
                    actionIconContentColor = p.sub
                ),
                title = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = ui.title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box {
                                Row(
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(p.soft)
                                        .clickable { modelMenuOpen = true }
                                        .padding(start = 8.dp, end = 3.dp, top = 2.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = settings.model.ifBlank { "选择模型" },
                                        fontSize = 10.sp,
                                        color = p.accent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 110.dp)
                                    )
                                    Icon(
                                        Icons.Rounded.ArrowDropDown,
                                        contentDescription = "切换模型",
                                        tint = p.accent,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = modelMenuOpen,
                                    onDismissRequest = { modelMenuOpen = false },
                                    containerColor = p.card
                                ) {
                                    if (settings.providers.isEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("还没有配置供应商", fontSize = 12.sp, color = p.sub) },
                                            onClick = {
                                                modelMenuOpen = false
                                                onOpenSettings()
                                            }
                                        )
                                    }
                                    settings.providers.forEach { cfg ->
                                        val presetModels = ProviderPreset.byId(
                                            cfg.presetId.ifBlank { cfg.id }
                                        ).models
                                        val added = (cfg.addedModels + cfg.model)
                                            .filter { it.isNotBlank() }
                                            .distinct()
                                        val models = added.ifEmpty { presetModels }
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    cfg.name + if (cfg.apiKey.isBlank()) "（未填 Key）" else "",
                                                    fontSize = 11.sp,
                                                    color = p.sub
                                                )
                                            },
                                            onClick = {},
                                            enabled = false
                                        )
                                        models.forEach { m ->
                                            val current = cfg.id == settings.activeProviderId &&
                                                m == settings.model
                                            DropdownMenuItem(
                                                text = {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (current) {
                                                            Icon(
                                                                Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = p.accent,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                            Spacer(Modifier.width(5.dp))
                                                        }
                                                        Text(
                                                            text = m,
                                                            fontSize = 13.sp,
                                                            fontFamily = FontFamily.Monospace,
                                                            color = if (current) p.accent else p.text
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    modelMenuOpen = false
                                                    app.settings.switchModel(cfg.id, m)
                                                }
                                            )
                                        }
                                    }
                                    if (settings.providers.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text("管理供应商…", fontSize = 12.sp, color = p.accent) },
                                            onClick = {
                                                modelMenuOpen = false
                                                onOpenSettings()
                                            }
                                        )
                                    }
                                }
                            }
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.monoPanel)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${ui.modeLabel} · ${fmtTokens(ui.usedTokens)}/${fmtTokens(ui.budgetTokens)}",
                                    fontSize = 10.sp,
                                    color = p.sub
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = p.card
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名对话") },
                            onClick = {
                                menuOpen = false
                                renameText = ui.title
                                renameOpen = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("重新生成最后一条") },
                            onClick = {
                                menuOpen = false
                                vm.regenerate()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("压缩上下文（生成摘要）") },
                            onClick = {
                                menuOpen = false
                                vm.compressContext()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除对话", color = p.danger) },
                            onClick = {
                                menuOpen = false
                                deleteConvOpen = true
                            }
                        )
                    }
                }
            )
        },
        bottomBar = {
            InputBar(
                ui = ui,
                onInput = vm::setInput,
                onSend = { vm.send() },
                onStop = vm::stop,
                onMicResult = vm::appendInput
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (ui.summaryActive) {
                item(key = "summary") {
                    SummaryBanner(summary = ui.summary)
                }
            }
            if (ui.isCompressing) {
                item(key = "compressing") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 2.dp,
                            color = p.accent
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("正在压缩上下文…", color = p.sub, fontSize = 11.sp)
                    }
                }
            }
            if (ui.messages.isEmpty() && !ui.isStreaming) {
                item(key = "empty") {
                    EmptyState(agentMode = settings.agentMode, onSuggestion = { vm.send(it) })
                }
            }
            items(ui.messages.filter { it.role != "tool" }, key = { it.id }) { msg ->
                MessageRow(
                    msg = msg,
                    all = ui.messages,
                    onLongPress = { optionMsg = msg }
                )
            }
            if (ui.isStreaming) {
                item(key = "streaming") { StreamingRow(ui) }
            }
            ui.error?.let { err ->
                item(key = "error") {
                    ErrorBanner(err, onDismiss = vm::clearError)
                }
            }
        }
        // 「↓」跳最新：不在底部时显示，点一下滚到最新消息
        if (!isAtBottom && ui.messages.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 14.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(p.card)
                    .border(1.dp, p.border, CircleShape)
                    .clickable {
                        scope.launch {
                            listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.ArrowDownward,
                    contentDescription = "到最新",
                    tint = p.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        }
    }

    if (renameOpen) {
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            containerColor = p.card,
            title = { Text("重命名对话") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renameOpen = false
                    scope.launch {
                        app.chatRepo.renameConversation(convId, renameText.trim().ifBlank { DEFAULT_TITLE })
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text("取消") }
            }
        )
    }

    if (deleteConvOpen) {
        AlertDialog(
            onDismissRequest = { deleteConvOpen = false },
            containerColor = p.card,
            title = { Text("删除这个对话？") },
            text = { Text("删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteConvOpen = false
                    scope.launch { app.chatRepo.deleteConversation(convId) }
                    onBack()
                }) { Text("删除", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteConvOpen = false }) { Text("取消") }
            }
        )
    }

    optionMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { optionMsg = null },
            containerColor = p.card,
            title = {
                Text(
                    when (msg.role) {
                        "user" -> "用户消息"
                        "assistant" -> "助手消息"
                        else -> "消息"
                    }
                )
            },
            text = {
                Column {
                    if (msg.content.isNotBlank()) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(msg.content))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                            optionMsg = null
                        }) { Text("复制文本") }
                    }
                    TextButton(onClick = {
                        vm.deleteMessage(msg.id)
                        optionMsg = null
                    }) { Text("删除这条消息", color = p.danger) }
                }
            },
            confirmButton = {
                TextButton(onClick = { optionMsg = null }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun EmptyState(agentMode: Boolean, onSuggestion: (String) -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(p.bubble)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text("有什么可以帮你？", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = p.text)
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (agentMode) "Agent 模式已开启：可以写代码、跑 Linux 终端、联网搜索"
            else "标准模式：直接回答，不调用工具",
            fontSize = 12.sp,
            color = p.sub,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        SuggestionFlow(onSuggestion)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SuggestionFlow(onSuggestion: (String) -> Unit) {
    val p = LocalPalette.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SUGGESTIONS.forEach { s ->
            Surface(
                onClick = { onSuggestion(s) },
                shape = RoundedCornerShape(20.dp),
                color = p.card
            ) {
                Text(
                    s,
                    fontSize = 13.sp,
                    color = p.text,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    msg: MessageEntity,
    all: List<MessageEntity>,
    onLongPress: () -> Unit
) {
    val p = LocalPalette.current
    val gson = remember { Gson() }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val extra = remember(msg.extra) {
        runCatching { gson.fromJson(msg.extra, ExtraJson::class.java) }.getOrNull()
    }

    when (msg.role) {
        "user" -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(p.userPill)
                        .combinedClickable(onClick = {}, onLongClick = onLongPress)
                ) {
                    Text(
                        text = msg.content,
                        color = p.onUserPill,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
        "assistant" -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                AssistantAvatar()
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    extra?.reasoning?.takeIf { it.isNotBlank() }?.let { r ->
                        ReasoningPanel(reasoning = r, defaultExpanded = false, live = false)
                        Spacer(Modifier.height(6.dp))
                    }
                    val calls = extra?.toolCalls.orEmpty()
                    if (calls.isNotEmpty()) {
                        ToolCallsPanel(calls, all)
                        Spacer(Modifier.height(6.dp))
                    }
                    if (msg.content.isNotBlank()) {
                        MarkdownText(msg.content)
                    } else if (calls.isEmpty() && extra?.reasoning.isNullOrBlank()) {
                        Text("（空回复）", color = p.sub, fontSize = 12.sp)
                    }
                    if (extra?.stopped == true) {
                        Text("已手动停止", color = p.sub, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = timeLabel(msg.createdAt),
                            color = p.sub.copy(alpha = 0.7f),
                            fontSize = 10.sp
                        )
                        Spacer(Modifier.weight(1f))
                        SmallAction("复制") {
                            clipboard.setText(AnnotatedString(msg.content))
                            Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        else -> {
            // Tool results are rendered inside the assistant's ToolCallsPanel.
            Spacer(Modifier.height(0.dp))
        }
    }
}

@Composable
private fun AssistantAvatar(size: Dp = 28.dp) {
    val p = LocalPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(p.bubble)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(size * 0.55f)
        )
    }
}

@Composable
private fun ReasoningPanel(reasoning: String, defaultExpanded: Boolean, live: Boolean) {
    val p = LocalPalette.current
    var expanded by remember { mutableStateOf(defaultExpanded) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Psychology,
                contentDescription = null,
                tint = p.accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (live) "深度思考中…" else "深度思考",
                color = p.sub,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.weight(1f))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = p.sub,
                modifier = Modifier.size(16.dp)
            )
        }
        if (expanded) {
            Text(
                text = reasoning,
                color = p.sub,
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            )
        }
    }
}

@Composable
private fun ToolCallsPanel(calls: List<TcJson>, all: List<MessageEntity>) {
    val p = LocalPalette.current
    val results = remember(calls, all) {
        val map = mutableMapOf<String, String>()
        all.forEach { if (it.role == "tool") map[it.toolCallId] = it.content }
        map
    }
    // 单个工具直接展开；多个可折叠（默认收起，点头部展开）
    if (calls.size == 1) {
        ToolCallCard(calls[0], results[calls[0].id], p)
    } else {
        var expanded by remember { mutableStateOf(false) }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(p.card)
                .padding(10.dp)
        ) {
            Row(
                Modifier.clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Build, null, tint = p.accent, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    "已执行 ${calls.size} 步",
                    color = p.accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                CollapsibleArrow(expanded, p)
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                calls.forEachIndexed { i, call ->
                    if (i > 0) Spacer(Modifier.height(4.dp))
                    ToolCallCard(call, results[call.id], p)
                }
            } else {
                Spacer(Modifier.height(4.dp))
                val last = calls.last()
                Text(
                    "${toolDisplayName(last.name)}  ${toolArgsSummary(last)}",
                    color = p.sub, fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 折叠/展开箭头，点击切换状态（由外层 remember 控制）。 */
@Composable
private fun CollapsibleArrow(expanded: Boolean, p: Palette) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 0f else 180f,
        label = "collapseArrow"
    )
    Box(
        Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(p.accent.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Rounded.ExpandLess,
            contentDescription = "展开/折叠",
            tint = p.accent,
            modifier = Modifier
                .size(14.dp)
                .rotate(rotation)
        )
    }
}

@Composable
private fun ToolCallCard(call: TcJson, result: String?, p: Palette) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg)
            .padding(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(toolDisplayName(call.name), color = p.accent, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(6.dp))
            Text(
                toolArgsSummary(call),
                color = p.sub, fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = result?.take(400) ?: "（未执行）",
            color = p.text.copy(alpha = 0.85f),
            fontSize = 11.5.sp, lineHeight = 16.sp,
            maxLines = 4, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StreamingRow(ui: ChatUiState) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        AssistantAvatar()
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            if (ui.streamReasoning.isNotBlank()) {
                ReasoningPanel(ui.streamReasoning, defaultExpanded = true, live = true)
                Spacer(Modifier.height(6.dp))
            }
            if (ui.liveTools.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ui.liveTools.forEach { t ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.card)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Build,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                toolDisplayName(t.name),
                                color = p.accent,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.width(8.dp))
                            if (t.running) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(11.dp),
                                    strokeWidth = 1.5.dp,
                                    color = p.accent
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("执行中…", color = p.sub, fontSize = 11.sp)
                            } else {
                                Text("完成", color = p.sub, fontSize = 11.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
            if (ui.streamText.isNotBlank()) {
                MarkdownText(ui.streamText)
            } else if (ui.liveTools.isEmpty()) {
                TypingDots(Modifier.padding(top = 4.dp, bottom = 4.dp))
            }
            if (ui.streamNotice.isNotBlank()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.warn.copy(alpha = 0.12f))
                        .border(1.dp, p.warn.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.HourglassBottom,
                        contentDescription = null,
                        tint = p.warn,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = ui.streamNotice,
                        color = p.warn,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.danger.copy(alpha = 0.12f))
            .border(1.dp, p.danger.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = p.danger,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            message,
            color = p.text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = null,
                tint = p.sub,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun SmallAction(label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        text = label,
        fontSize = 11.sp,
        color = p.sub,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun InputBar(
    ui: ChatUiState,
    onInput: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onMicResult: (String) -> Unit
) {
    val p = LocalPalette.current
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    val recognizer = remember { SpeechRecognizer.createSpeechRecognizer(context) }
    DisposableEffect(Unit) {
        onDispose { runCatching { recognizer.destroy() } }
    }
    val listener = remember(recognizer) {
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                listening = false
            }
            override fun onError(error: Int) {
                listening = false
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) onMicResult(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        }
    }

    fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "本机没有可用的语音识别服务", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
        }
        recognizer.setRecognitionListener(listener)
        runCatching { recognizer.startListening(intent) }
        listening = true
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening()
        else Toast.makeText(context, "需要麦克风权限才能语音输入", Toast.LENGTH_SHORT).show()
    }

    Column(
        Modifier
            .fillMaxWidth()
            .background(p.bg)
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            IconButton(onClick = {
                if (listening) {
                    runCatching { recognizer.stopListening() }
                    listening = false
                } else if (
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                ) {
                    startListening()
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }) {
                Icon(
                    imageVector = if (listening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    contentDescription = "语音输入",
                    tint = if (listening) p.accent else p.sub
                )
            }
            TextField(
                value = ui.input,
                onValueChange = onInput,
                modifier = Modifier.weight(1f),
                placeholder = { Text("给 Agentic 发消息…", color = p.sub, fontSize = 14.sp) },
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, lineHeight = 21.sp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = p.card,
                    unfocusedContainerColor = p.card,
                    disabledContainerColor = p.card,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    cursorColor = p.accent,
                    focusedTextColor = p.text,
                    unfocusedTextColor = p.text
                )
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = if (ui.isStreaming) onStop else onSend,
                enabled = ui.isStreaming || ui.input.isNotBlank(),
                modifier = Modifier.size(46.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = p.accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    disabledContainerColor = p.hairline,
                    disabledContentColor = p.sub
                )
            ) {
                Icon(
                    imageVector = if (ui.isStreaming) Icons.Rounded.Stop else Icons.Rounded.ArrowUpward,
                    contentDescription = if (ui.isStreaming) "停止" else "发送"
                )
            }
        }
        if (listening) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = p.accent
                )
                Spacer(Modifier.width(8.dp))
                Text("正在聆听…", color = p.sub, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun SummaryBanner(summary: String) {
    val p = LocalPalette.current
    var expanded by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.monoPanel)
            .clickable { expanded = !expanded }
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Summarize,
                contentDescription = null,
                tint = p.accent,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "较早的对话已压缩为摘要",
                color = p.sub,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = p.sub,
                modifier = Modifier.size(16.dp)
            )
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            Text(summary, color = p.text, fontSize = 12.sp, lineHeight = 18.sp)
        }
    }
}

private fun fmtTokens(n: Int): String = when {
    n <= 0 -> "0"
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1000 -> String.format("%.1fk", n / 1000.0)
    else -> n.toString()
}

private fun toolDisplayName(name: String): String = when (name) {
    "calculator" -> "计算器"
    "get_current_time" -> "当前时间"
    "web_search" -> "联网搜索"
    "read_url" -> "读取网页"
    "list_dir" -> "列目录"
    "read_file" -> "读文件"
    "write_file" -> "写文件"
    "delete_file" -> "删除文件"
    "move_file" -> "移动文件"
    "make_dir" -> "新建目录"
    "search_files" -> "搜索文件"
    "execute_shell" -> "终端"
    "list_roots" -> "查看 rootfs"
    "save_memory" -> "保存记忆"
    "list_memories" -> "查看记忆"
    "delete_memory" -> "删除记忆"
    else -> name
}

/** 工具卡头的人类可读参数摘要，避免直接吐原始 JSON。取该工具的主参数字段，
 *  move_file 追加目标。解析失败/无参数时返回空（卡头只显示工具名）。 */
private fun toolArgsSummary(call: TcJson): String {
    val o = runCatching { org.json.JSONObject(call.args) }.getOrNull() ?: return ""
    val key = when (call.name) {
        "execute_shell" -> "command"
        "search_files" -> "query"
        "web_search" -> "query"
        "read_url" -> "url"
        "move_file" -> "from"
        else -> "path"
    }
    val main = o.optString(key, "").trim()
    if (main.isEmpty()) return ""
    if (call.name == "move_file") {
        val to = o.optString("to", "").trim()
        if (to.isNotEmpty()) return "$main → $to"
    }
    return main
}

private fun timeLabel(ts: Long): String {
    val diff = System.currentTimeMillis() - ts
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000} 分钟前"
        diff < 86_400_000 -> "${diff / 3_600_000} 小时前"
        else -> java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(ts))
    }
}
