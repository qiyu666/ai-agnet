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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agnet.app.App
import com.agnet.app.api.ModelLimits
import com.agnet.app.api.ProviderPreset
import com.agnet.app.api.RemoteModel
import com.agnet.app.ui.theme.LocalPalette
import com.agnet.app.ui.theme.TerminalThemes
import com.agnet.app.ui.theme.ThemePresets
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

private val THEMES = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(app: App, onBack: () -> Unit) {
    val p = LocalPalette.current
    val s by app.settings.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val backup = rememberBackupActions(app)
    var showKey by remember { mutableStateOf(false) }
    var tokensText by remember(s.maxTokens) { mutableStateOf(s.maxTokens.toString()) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var fetchingModels by remember { mutableStateOf(false) }
    var modelList by remember { mutableStateOf<List<RemoteModel>>(emptyList()) }
    var modelFetchMsg by remember { mutableStateOf<String?>(null) }
    var contextText by remember(s.contextTokens) {
        mutableStateOf(if (s.contextTokens > 0) s.contextTokens.toString() else "")
    }
    var outputText by remember(s.maxOutputTokens) {
        mutableStateOf(if (s.maxOutputTokens > 0) s.maxOutputTokens.toString() else "")
    }
    var addProviderOpen by remember { mutableStateOf(false) }
    var removeProviderOpen by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("设置", fontWeight = FontWeight.SemiBold) },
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionLabel("模型服务")
            CardBox {
                val providers = s.providers
                if (providers.isEmpty()) {
                    Text(
                        "还没有配置供应商，点下面「添加供应商」开始。",
                        color = p.sub,
                        fontSize = 12.sp
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    providers.forEach { cfg ->
                        val selected = cfg.id == s.activeProviderId
                        Surface(
                            onClick = {
                                modelList = emptyList()
                                modelFetchMsg = null
                                app.settings.switchProvider(cfg.id)
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                                Text(
                                    text = cfg.name,
                                    fontSize = 12.5.sp,
                                    color = if (selected) p.accent else p.sub,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    text = cfg.model.ifBlank { "未设置模型" },
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = p.sub,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { addProviderOpen = true }) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("添加供应商", fontSize = 12.sp)
                    }
                    if (providers.size > 1) {
                        TextButton(onClick = { removeProviderOpen = true }) {
                            Text("删除当前", color = p.danger, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "当前：${s.activeConfig?.name ?: "未选择"}",
                        color = p.sub,
                        fontSize = 10.5.sp
                    )
                }
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = s.apiKey,
                    onValueChange = { v -> app.settings.updateActive { it.copy(apiKey = v) } },
                    label = { Text("API Key") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None
                    else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff
                                else Icons.Rounded.Visibility,
                                contentDescription = if (showKey) "隐藏" else "显示"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = s.baseUrl,
                    onValueChange = { v -> app.settings.updateActive { it.copy(baseUrl = v) } },
                    label = { Text("Base URL（OpenAI 兼容）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = s.model,
                    onValueChange = { v -> app.settings.updateActive { it.copy(model = v) } },
                    label = { Text("模型名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                val activePresetId = s.activeConfig?.presetId?.ifBlank { s.provider } ?: s.provider
                val preset = ProviderPreset.byId(activePresetId)
                if (preset.models.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        preset.models.forEach { m ->
                            val selected = s.model == m
                            Surface(
                                onClick = { app.settings.updateActive { it.copy(model = m) } },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel,
                            ) {
                                Text(
                                    text = m,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (selected) p.accent else p.sub
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            if (fetchingModels) return@Button
                            fetchingModels = true
                            modelFetchMsg = null
                            scope.launch {
                                runCatching { app.llm().listModels(app.settings.settings.value) }
                                    .onSuccess { list ->
                                        modelList = list
                                        if (list.isEmpty()) {
                                            modelFetchMsg = "接口返回了空列表"
                                        } else {
                                            modelFetchMsg = "获取到 ${list.size} 个模型，点一下即可选择"
                                            val sid = app.settings.settings.value
                                            if (sid.activeProviderId.isNotBlank()) {
                                                app.settings.saveModels(
                                                    sid.activeProviderId,
                                                    list.map { it.id }.take(200)
                                                )
                                            }
                                            val cur = sid.model
                                            val hit = list.firstOrNull { it.id == cur }
                                            if (hit != null) {
                                                val ctx = hit.contextTokens ?: 0
                                                val out = hit.maxOutputTokens ?: 0
                                                if (ctx > 0 || out > 0) {
                                                    app.settings.updateActive {
                                                        it.copy(
                                                            contextTokens = if (ctx > 0) ctx else it.contextTokens,
                                                            maxOutputTokens = if (out > 0) out else it.maxOutputTokens
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    .onFailure { modelFetchMsg = "获取失败：${it.message}" }
                                fetchingModels = false
                            }
                        },
                        enabled = s.baseUrl.isNotBlank() && s.apiKey.isNotBlank() && !fetchingModels,
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(if (fetchingModels) "获取中…" else "获取模型列表", fontSize = 13.sp) }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        modelFetchMsg ?: "输入 Base URL 和 API Key 后点此获取",
                        color = p.sub,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (modelList.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        modelList.take(80).forEach { rm ->
                            val selected = s.model == rm.id
                            Surface(
                                onClick = {
                                    app.settings.updateActive { cur ->
                                        val (ctx0, out0) = ModelLimits.lookup(rm.id)
                                        cur.copy(
                                            model = rm.id,
                                            contextTokens = rm.contextTokens
                                                ?: if (ctx0 > 0) ctx0 else cur.contextTokens,
                                            maxOutputTokens = rm.maxOutputTokens
                                                ?: if (out0 > 0) out0 else cur.maxOutputTokens
                                        )
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel,
                            ) {
                                Text(
                                    text = rm.id,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (selected) p.accent else p.sub
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("模型 token 上限", color = p.text, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = contextText,
                        onValueChange = { v ->
                            val digits = v.filter { it.isDigit() }
                            contextText = digits
                            digits.toIntOrNull()?.let { n ->
                                app.settings.updateActive { it.copy(contextTokens = n) }
                            }
                        },
                        label = { Text("上下文（输入）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                    OutlinedTextField(
                        value = outputText,
                        onValueChange = { v ->
                            val digits = v.filter { it.isDigit() }
                            outputText = digits
                            digits.toIntOrNull()?.let { n ->
                                app.settings.updateActive { it.copy(maxOutputTokens = n) }
                            }
                        },
                        label = { Text("最大输出") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        val model = app.settings.settings.value.model
                        val hit = modelList.firstOrNull { it.id == model }
                        val (ctx0, out0) = ModelLimits.lookup(model)
                        val ctx = hit?.contextTokens ?: (if (ctx0 > 0) ctx0 else 0)
                        val out = hit?.maxOutputTokens ?: (if (out0 > 0) out0 else 0)
                        app.settings.updateActive { it.copy(contextTokens = ctx, maxOutputTokens = out) }
                        contextText = if (ctx > 0) ctx.toString() else ""
                        outputText = if (out > 0) out.toString() else ""
                        modelFetchMsg = if (ctx > 0 || out > 0) "已检测：上下文 $ctx / 输出 $out"
                        else "未知模型上限，请手动填写"
                    }) { Text("自动检测上限", fontSize = 12.sp) }
                    Text(
                        "上下文用于自动压缩判断；最大输出会限制每次请求的 max_tokens。",
                        color = p.sub,
                        fontSize = 10.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            SectionLabel("对话参数")
            CardBox {
                ParamSlider(
                    label = "温度 temperature",
                    valueText = String.format("%.1f", s.temperature),
                    value = s.temperature.toFloat(),
                    range = 0f..2f,
                    onChange = { v ->
                        app.settings.update { it.copy(temperature = (v * 10).roundToInt() / 10.0) }
                    }
                )
                ParamSlider(
                    label = "Top P",
                    valueText = String.format("%.2f", s.topP),
                    value = s.topP.toFloat(),
                    range = 0f..1f,
                    onChange = { v ->
                        app.settings.update { it.copy(topP = (v * 100).roundToInt() / 100.0) }
                    }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("最大 Token（标准模式）", color = p.text, fontSize = 13.sp)
                        Text(
                            "默认 10,000,000，可按需调小；标准与 Agent 模式共用。",
                            color = p.sub,
                            fontSize = 10.5.sp
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        value = tokensText,
                        onValueChange = { v ->
                            val digits = v.filter { it.isDigit() }
                            tokensText = digits
                            digits.toIntOrNull()?.let { n ->
                                app.settings.update { it.copy(maxTokens = n) }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(132.dp),
                        shape = RoundedCornerShape(14.dp),
                        textStyle = androidx.compose.material3.LocalTextStyle.current.copy(
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = s.systemPrompt,
                    onValueChange = { v -> app.settings.update { it.copy(systemPrompt = v) } },
                    label = { Text("系统提示词") },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            }

            SectionLabel("Agent 模式")
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("启用工具调用", color = p.text, fontSize = 13.5.sp)
                        Text(
                            "编程 · 终端 · 计算 · 搜索 · 读网页",
                            color = p.sub,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = s.agentMode,
                        onCheckedChange = { v -> app.settings.update { it.copy(agentMode = v) } }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("最大代理步数", color = p.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            app.settings.update {
                                it.copy(maxAgentSteps = (it.maxAgentSteps - 1).coerceIn(1, 16))
                            }
                        },
                        enabled = s.maxAgentSteps > 1
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "减少")
                    }
                    Text(
                        "${s.maxAgentSteps}",
                        color = p.text,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    IconButton(
                        onClick = {
                            app.settings.update {
                                it.copy(maxAgentSteps = (it.maxAgentSteps + 1).coerceIn(1, 16))
                            }
                        },
                        enabled = s.maxAgentSteps < 16
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "增加")
                    }
                }
                OutlinedTextField(
                    value = s.searxngUrl,
                    onValueChange = { v -> app.settings.update { it.copy(searxngUrl = v) } },
                    label = { Text("SearXNG 搜索实例") },
                    supportingText = {
                        Text("web_search 使用，需要实例开启 JSON 输出；留空则用 searx.be", fontSize = 10.5.sp)
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
            }

            SectionLabel("上下文与记忆")
            CardBox {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("自动压缩上下文", color = p.text, fontSize = 13.5.sp)
                        Text(
                            "对话接近上下文窗口时，自动把较早消息总结为摘要",
                            color = p.sub,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = s.autoCompress,
                        onCheckedChange = { v -> app.settings.update { it.copy(autoCompress = v) } }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("启用长期记忆", color = p.text, fontSize = 13.5.sp)
                        Text(
                            "把记忆注入系统提示词，允许 AI 用 save_memory 等工具读写",
                            color = p.sub,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = s.memoryEnabled,
                        onCheckedChange = { v -> app.settings.update { it.copy(memoryEnabled = v) } }
                    )
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = s.workDir,
                    onValueChange = { v -> app.settings.update { it.copy(workDir = v) } },
                    label = { Text("工作目录（绝对路径；留空=默认工作区）") },
                    supportingText = {
                        Text(
                            "默认：${app.workspace.absolutePath}；在 proot 中挂载为 /root/workspace",
                            fontSize = 10.5.sp
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { app.settings.update { it.copy(workDir = "") } }) {
                        Text("恢复默认工作目录", fontSize = 12.sp)
                    }
                }
            }

            SectionLabel("外观")
            CardBox {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    THEMES.forEach { (id, label) ->
                        val selected = s.theme == id
                        Surface(
                            onClick = { app.settings.update { it.copy(theme = id) } },
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel,
                        ) {
                            Text(
                                text = label,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                fontSize = 12.5.sp,
                                color = if (selected) p.accent else p.sub,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("主题预设", color = p.text, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemePresets.ALL.forEach { preset ->
                        val selected = s.accent == preset.id
                        val (swatchPrimary, swatchBg) =
                            if (s.theme == "light") preset.preview(dark = false)
                            else preset.preview(dark = true)
                        Surface(
                            onClick = { app.settings.update { it.copy(accent = preset.id) } },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(swatchBg)
                                        .border(1.dp, p.border, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(swatchPrimary)
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    preset.name,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) p.accent else p.text
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("终端配色", color = p.text, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TerminalThemes.ALL.forEach { tt ->
                        val selected = s.terminalTheme == tt.id
                        Surface(
                            onClick = { app.settings.update { it.copy(terminalTheme = tt.id) } },
                            shape = RoundedCornerShape(20.dp),
                            color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel,
                        ) {
                            Text(
                                text = tt.name,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                fontSize = 12.sp,
                                color = if (selected) p.accent else p.sub,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            SectionLabel("数据")
            CardBox {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { backup.export() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("导出备份") }
                    OutlinedButton(
                        onClick = { backup.restore() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("导入备份") }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(
                    onClick = { confirmClear = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("清空所有对话", color = p.danger) }
                TextButton(
                    onClick = { confirmReset = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("恢复默认设置", color = p.danger) }
            }

            SectionLabel("关于")
            CardBox {
                Text("Agentic 1.1.0", color = p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "一个轻量的安卓 AI Agent：支持任意 OpenAI 兼容端点、流式回复、" +
                        "Markdown 渲染、工具调用与多对话管理。API Key 只保存在本机。",
                    color = p.sub,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = p.card,
            title = { Text("清空所有对话？") },
            text = { Text("所有对话与消息都会被删除，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { app.chatRepo.clearAll() }
                }) { Text("全部清空", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            }
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = p.card,
            title = { Text("恢复默认设置？") },
            text = { Text("包括清空 API Key、模型与外观设置，对话记录不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    app.settings.reset()
                }) { Text("恢复默认", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("取消") }
            }
        )
    }

    if (addProviderOpen) {
        AlertDialog(
            onDismissRequest = { addProviderOpen = false },
            containerColor = p.card,
            title = { Text("添加供应商") },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProviderPreset.ALL.forEach { preset ->
                        Surface(
                            onClick = {
                                addProviderOpen = false
                                modelList = emptyList()
                                modelFetchMsg = null
                                app.settings.addProvider(preset)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = p.monoPanel
                        ) {
                            Text(
                                preset.name,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                fontSize = 13.sp,
                                color = p.text
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addProviderOpen = false }) { Text("取消") }
            }
        )
    }

    if (removeProviderOpen) {
        val active = app.settings.settings.value.activeConfig
        AlertDialog(
            onDismissRequest = { removeProviderOpen = false },
            containerColor = p.card,
            title = { Text("删除供应商？") },
            text = { Text("将删除「${active?.name ?: ""}」及其 Key 配置，不会删除对话。") },
            confirmButton = {
                TextButton(onClick = {
                    removeProviderOpen = false
                    active?.id?.let { app.settings.removeProvider(it) }
                }) { Text("删除", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { removeProviderOpen = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    val p = LocalPalette.current
    Text(
        text = text,
        color = p.accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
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
private fun ParamSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val p = LocalPalette.current
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = p.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(
                valueText,
                color = p.accent,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.border
            )
        )
    }
}
