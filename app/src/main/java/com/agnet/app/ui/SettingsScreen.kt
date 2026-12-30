package com.agnet.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agnet.app.App
import com.agnet.app.CrashReporter
import com.agnet.app.api.ModelLimits
import com.agnet.app.api.ProviderPreset
import com.agnet.app.api.RemoteModel
import com.agnet.app.data.repo.AppSettings
import com.agnet.app.data.repo.ProviderConfig
import com.agnet.app.ui.theme.LocalPalette
import com.agnet.app.ui.theme.TerminalThemes
import com.agnet.app.ui.theme.ThemePresets
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val THEMES = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色")

/**
 * 设置：先是一个分类目录（每项带摘要），点进各分类的独立详情页，避免一页堆太多内容。
 */
@Composable
fun SettingsScreen(app: App, onBack: () -> Unit) {
    val s by app.settings.settings.collectAsState()
    var page by rememberSaveable { mutableStateOf("") }

    if (page.isBlank()) {
        SettingsRoot(app, s, onBack = onBack, onOpen = { page = it })
        return
    }
    BackHandler { page = "" }
    when (page) {
        "model" -> SettingsModelPage(app, s, onBack = { page = "" })
        "chat" -> SettingsChatPage(app, s, onBack = { page = "" })
        "agent" -> SettingsAgentPage(app, s, onBack = { page = "" })
        "context" -> SettingsContextPage(app, s, onBack = { page = "" })
        "mcp" -> SettingsMcpPage(app, s, onBack = { page = "" })
        "appearance" -> SettingsAppearancePage(app, s, onBack = { page = "" })
        "data" -> SettingsDataPage(app, onBack = { page = "" })
        "about" -> SettingsAboutPage(onBack = { page = "" })
        "crash" -> SettingsCrashPage(app, onBack = { page = "" })
        else -> SettingsRoot(app, s, onBack = onBack, onOpen = { page = it })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsPageScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPalette.current
    Scaffold(
        containerColor = p.bg,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title, fontWeight = FontWeight.SemiBold) },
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsRoot(
    app: App,
    s: AppSettings,
    onBack: () -> Unit,
    onOpen: (String) -> Unit
) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val themeName = THEMES.firstOrNull { it.first == s.theme }?.second ?: "跟随系统"
    val activeName = s.activeConfig?.name ?: "未配置"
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingsGroupLabel("AI 与对话")
            SettingsRow(
                Icons.Rounded.SmartToy,
                "模型服务",
                "$activeName · ${s.model.ifBlank { "未设置模型" }}"
            ) { onOpen("model") }
            SettingsRow(
                Icons.Rounded.Tune,
                "对话参数",
                "温度 ${String.format("%.1f", s.temperature)} · Top P ${String.format("%.2f", s.topP)}"
            ) { onOpen("chat") }
            SettingsRow(
                Icons.Rounded.Psychology,
                "Agent 模式",
                if (s.agentMode) "已开启" else "已关闭"
            ) { onOpen("agent") }
            SettingsRow(
                Icons.Rounded.Memory,
                "上下文与记忆",
                "自动压缩 ${if (s.autoCompress) "开" else "关"} · 长期记忆 ${if (s.memoryEnabled) "开" else "关"}"
            ) { onOpen("context") }
            SettingsRow(
                Icons.Rounded.Link,
                "MCP 服务器",
                if (s.mcpServers.isEmpty()) "未配置" else "${s.mcpServers.count { it.enabled }} 个已启用"
            ) { onOpen("mcp") }

            SettingsGroupLabel("外观")
            SettingsRow(
                Icons.Rounded.Palette,
                "主题与终端配色",
                "$themeName · ${ThemePresets.byId(s.accent).name} · ${TerminalThemes.byId(s.terminalTheme).name}"
            ) { onOpen("appearance") }

            SettingsGroupLabel("文件与工作区")
            SettingsSwitchRow(
                Icons.Rounded.Folder,
                "通过安卓文件管理器查看工作目录",
                if (s.exposeWorkspaceInFileManager) {
                    "已开启 · 系统文件管理器里可浏览 / 复制 Agentic 工作区"
                } else {
                    "开启后可在系统文件管理器浏览、复制工作区文件；开启时会自动跳转到'所有文件访问'权限页"
                },
                checked = s.exposeWorkspaceInFileManager,
                onCheckedChange = { v ->
                    app.settings.update { it.copy(exposeWorkspaceInFileManager = v) }
                    if (v) openAllFilesAccess(ctx)
                }
            )

            SettingsGroupLabel("数据与信息")
            SettingsRow(Icons.Rounded.Storage, "备份与重置", "导出 / 导入备份、清空对话、恢复默认") {
                onOpen("data")
            }
            SettingsRow(Icons.Rounded.Info, "关于 Agentic", "版本 1.1.0") { onOpen("about") }
            SettingsRow(
                Icons.Rounded.Warning,
                "闪退报告",
                "查看 / 复制上次崩溃日志"
            ) { onOpen("crash") }
        }
    }
}

@Composable
private fun SettingsGroupLabel(text: String) {
    val p = LocalPalette.current
    Text(
        text = text,
        color = p.sub,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 2.dp)
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(p.soft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(1.dp))
            Text(
                subtitle,
                color = p.sub,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = p.sub.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.card)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(p.soft),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(1.dp))
            Text(
                subtitle,
                color = p.sub,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 跳转到系统"所有文件访问"权限页（授予 MANAGE_EXTERNAL_STORAGE）。 */
fun openAllFilesAccess(ctx: Context) {
    runCatching {
        val pkg = ctx.packageName
        val intent = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$pkg"))
        } else {
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        }
        ctx.startActivity(intent)
    }.onFailure {
        // 兜底：打不开专门页就进应用详情页
        runCatching {
            ctx.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${ctx.packageName}")
                )
            )
        }
    }
}

// ------------------------------------------------------------ 模型服务

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsModelPage(app: App, s: AppSettings, onBack: () -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    var showKey by remember { mutableStateOf(false) }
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
    var renameOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProviderConfig?>(null) }
    /** 重命名实时预览草稿：输入即改、清空回旧名、不动不改。 */
    var renameLive by remember { mutableStateOf("") }

    SettingsPageScaffold("模型服务", onBack) {
        CardBox {
            Text("供应商", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            val providers = s.providers
            if (providers.isEmpty()) {
                Text("还没有配置供应商，点下面「添加供应商」开始。", color = p.sub, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    providers.forEach { cfg ->
                        ProviderRow(
                            cfg = cfg,
                            displayName = if (renameTarget?.id == cfg.id && renameLive.isNotBlank()) renameLive else cfg.name,
                            selected = cfg.id == s.activeProviderId,
                            onSelect = {
                                modelList = emptyList()
                                modelFetchMsg = null
                                app.settings.switchProvider(cfg.id)
                            },
                            onRename = {
                                renameLive = cfg.name
                                renameTarget = cfg
                                renameOpen = true
                            }
                        )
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
            }
        }

        CardBox {
            Text("当前供应商设置", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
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
            val activeCfg = s.activeConfig
            val addedModels = activeCfg?.addedModels.orEmpty()
            Spacer(Modifier.height(12.dp))
            Text("已添加的模型", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            if (addedModels.isEmpty()) {
                Text("还没有添加模型，可在下面手动添加或从接口获取。", color = p.sub, fontSize = 11.sp)
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    addedModels.forEach { m ->
                        val selected = s.model == m
                        Surface(
                            onClick = {
                                app.settings.switchModel(activeCfg?.id ?: s.activeProviderId, m)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 2.dp)
                            ) {
                                Text(
                                    text = m,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (selected) p.accent else p.sub
                                )
                                IconButton(
                                    onClick = { app.settings.removeModel(m) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "移除",
                                        tint = p.sub,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            var newModel by remember { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newModel,
                    onValueChange = { newModel = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("添加模型，如 deepseek-chat", color = p.sub, fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    textStyle = LocalTextStyle.current.copy(
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val m = newModel.trim()
                        if (m.isNotEmpty()) {
                            app.settings.addModel(m)
                            newModel = ""
                        }
                    },
                    enabled = newModel.isNotBlank(),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("添加", fontSize = 13.sp) }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = {
                        if (fetchingModels) return@OutlinedButton
                        fetchingModels = true
                        modelFetchMsg = null
                        scope.launch {
                            runCatching { app.llm().listModels(app.settings.settings.value) }
                                .onSuccess { list ->
                                    modelList = list
                                    if (list.isEmpty()) {
                                        modelFetchMsg = "接口返回了空列表"
                                    } else {
                                        modelFetchMsg = "获取到 ${list.size} 个模型，点击即可添加到当前供应商"
                                        val sid = app.settings.settings.value
                                        if (sid.activeProviderId.isNotBlank()) {
                                            app.settings.saveModels(
                                                sid.activeProviderId,
                                                list.map { it.id }.take(200)
                                            )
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
            }
            if (modelFetchMsg != null) {
                Spacer(Modifier.height(6.dp))
                Text(modelFetchMsg ?: "", color = p.sub, fontSize = 11.sp)
            }
            if (modelList.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    modelList.take(80).forEach { rm ->
                        val alreadyAdded = addedModels.contains(rm.id)
                        val selected = s.model == rm.id
                        Surface(
                            onClick = {
                                app.settings.addModel(rm.id)
                                val (ctx0, out0) = ModelLimits.lookup(rm.id)
                                val ctx = rm.contextTokens ?: ctx0
                                val out = rm.maxOutputTokens ?: out0
                                if (ctx > 0 || out > 0) {
                                    app.settings.updateActive { cur ->
                                        cur.copy(
                                            contextTokens = if (ctx > 0) ctx else cur.contextTokens,
                                            maxOutputTokens = if (out > 0) out else cur.maxOutputTokens
                                        )
                                    }
                                    contextText = if (ctx > 0) ctx.toString() else contextText
                                    outputText = if (out > 0) out.toString() else outputText
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (alreadyAdded) p.accent.copy(alpha = 0.18f) else p.monoPanel
                        ) {
                            Text(
                                text = rm.id + if (alreadyAdded) " ✓" else "",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (selected) p.accent else p.sub
                            )
                        }
                    }
                }
            }
        }

        CardBox {
            Text("模型 token 上限", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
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
            }
            Text(
                "上下文用于自动压缩判断；最大输出会限制每次请求的 max_tokens。留 0 表示未知。",
                color = p.sub,
                fontSize = 10.5.sp
            )
        }
    }

    if (addProviderOpen) {
        var addName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addProviderOpen = false },
            containerColor = p.card,
            title = { Text("添加供应商") },
            text = {
                Column {
                    OutlinedTextField(
                        value = addName,
                        onValueChange = { addName = it },
                        label = { Text("名称（可选，默认用预设名）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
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
                                app.settings.addProvider(preset, addName)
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

    if (renameOpen) {
        val target = renameTarget
        // 输入框直接绑定 renameLive：边输入边在列表里预览；清空则列表回旧名
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            containerColor = p.card,
            title = { Text("重命名「${target?.name ?: ""}」") },
            text = {
                OutlinedTextField(
                    value = renameLive,
                    onValueChange = { renameLive = it },
                    label = { Text("新名称（留空保持原名）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        renameOpen = false
                        target?.let { t ->
                            // 不输入（空或没改动）就不改名；只有输入了不同名字才应用
                            if (renameLive.isNotBlank() && renameLive != t.name) {
                                app.settings.renameProvider(t.id, renameLive)
                            }
                            renameTarget = null
                        }
                    },
                    enabled = renameLive.isNotBlank()
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    renameOpen = false
                    renameTarget = null
                }) { Text("取消") }
            }
        )
    }
}

/** 供应商列表行：选中指示 + 名称 + 模型 + 铅笔（重命名）。 */
@Composable
private fun ProviderRow(
    cfg: ProviderConfig,
    displayName: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) p.accent.copy(alpha = 0.14f) else p.monoPanel)
            .clickable { onSelect() }
            .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 选中指示：小圆点
        Box(
            Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(if (selected) p.accent else p.border)
                .border(1.dp, if (selected) p.accent else p.sub.copy(alpha = 0.4f), CircleShape)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = displayName,
                fontSize = 13.sp,
                color = if (selected) p.accent else p.text,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
            Text(
                text = cfg.model.ifBlank { "未设置模型" },
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                color = p.sub,
                maxLines = 1
            )
        }
        Spacer(Modifier.width(6.dp))
        IconButton(onClick = onRename, modifier = Modifier.size(30.dp)) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = "重命名",
                tint = p.sub,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun SettingsChatPage(app: App, s: AppSettings, onBack: () -> Unit) {
    val p = LocalPalette.current
    var tokensText by remember(s.maxTokens) { mutableStateOf(s.maxTokens.toString()) }
    SettingsPageScaffold("对话参数", onBack) {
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
                    textStyle = LocalTextStyle.current.copy(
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
    }
}

// ------------------------------------------------------------ Agent 模式

@Composable
private fun SettingsAgentPage(app: App, s: AppSettings, onBack: () -> Unit) {
    val p = LocalPalette.current
    SettingsPageScaffold("Agent 模式", onBack) {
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
                    Text("编程 · 终端 · 计算 · 搜索 · 读网页", color = p.sub, fontSize = 11.sp)
                }
                Switch(
                    checked = s.agentMode,
                    onCheckedChange = { v -> app.settings.update { it.copy(agentMode = v) } }
                )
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
    }
}

// ------------------------------------------------------------ 上下文与记忆

@Composable
private fun SettingsContextPage(app: App, s: AppSettings, onBack: () -> Unit) {
    val p = LocalPalette.current
    SettingsPageScaffold("上下文与记忆", onBack) {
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
        }
        CardBox {
            Text("工作目录", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = s.workDir,
                onValueChange = { v -> app.settings.update { it.copy(workDir = v) } },
                label = { Text("绝对路径（留空 = 默认工作区）") },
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
            TextButton(onClick = { app.settings.update { it.copy(workDir = "") } }) {
                Text("恢复默认工作目录", fontSize = 12.sp)
            }
        }
    }
}

// ------------------------------------------------------------ 外观

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsAppearancePage(app: App, s: AppSettings, onBack: () -> Unit) {
    val p = LocalPalette.current
    SettingsPageScaffold("外观", onBack) {
        CardBox {
            Text("深浅模式", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                THEMES.forEach { (id, label) ->
                    val selected = s.theme == id
                    Surface(
                        onClick = { app.settings.update { it.copy(theme = id) } },
                        shape = RoundedCornerShape(20.dp),
                        color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel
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
        }
        CardBox {
            Text("主题预设", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                        color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel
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
        }
        CardBox {
            Text("终端配色", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                        color = if (selected) p.accent.copy(alpha = 0.18f) else p.monoPanel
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
    }
}

// ------------------------------------------------------------ 数据

@Composable
private fun SettingsDataPage(app: App, onBack: () -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val backup = rememberBackupActions(app)
    var confirmClear by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    SettingsPageScaffold("备份与重置", onBack) {
        CardBox {
            Text("对话备份", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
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
            Text(
                "备份文件包含对话、消息与记忆（JSON）。",
                color = p.sub,
                fontSize = 10.5.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        CardBox {
            Text("危险操作", color = p.danger, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
}

// ------------------------------------------------------------ 关于

// ------------------------------------------------------------ 闪退报告

@Composable
private fun SettingsCrashPage(app: App, onBack: () -> Unit) {
    val p = LocalPalette.current
    var copied by remember { mutableStateOf(false) }
    val crash = remember { CrashReporter.lastCrash(app) }
    SettingsPageScaffold("闪退报告", onBack) {
        CardBox {
            if (crash.isNullOrBlank()) {
                Text("暂无闪退记录。", color = p.text, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    "发生闪退时会自动把崩溃日志复制到剪贴板，并存在这里；下次正常打开 App 也能再取。",
                    color = p.sub, fontSize = 11.sp, lineHeight = 16.sp
                )
            } else {
                Text(
                    crash,
                    color = p.text,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = 15.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            CrashReporter.copyToClipboard(app, crash)
                            copied = true
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text(if (copied) "已复制到剪贴板" else "复制到剪贴板", fontSize = 12.sp) }
                    OutlinedButton(
                        onClick = {
                            CrashReporter.clear(app)
                            copied = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("清除记录", fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun SettingsAboutPage(onBack: () -> Unit) {
    val p = LocalPalette.current
    SettingsPageScaffold("关于", onBack) {
        CardBox {
            Text("Agentic 1.1.0", color = p.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "一个安卓 AI 开发 Agent：多供应商 / 流式对话 / Markdown、" +
                    "内置 proot 与 rootfs 下载、文件管理、长期记忆、上下文压缩、Git、模型列表与 token 上限。",
                color = p.sub,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "界面设计参考 jieapi/AiCode（MIT）；API Key 只保存在本机。",
                color = p.sub,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
        }
    }
}

// ------------------------------------------------------------ 共用组件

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

// ------------------------------------------------------------ MCP 服务器设置

@Composable
private fun SettingsMcpPage(app: App, s: AppSettings, onBack: () -> Unit) {
    val p = LocalPalette.current
    SettingsPageScaffold("MCP 服务器", onBack) {
        Text(
            "配置 MCP (Model Context Protocol) 服务器。AI 会自动使用服务器提供的工具。",
            color = p.sub,
            fontSize = 11.5.sp
        )

        // 已配置的服务器列表
        s.mcpServers.forEach { srv ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.card)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (srv.enabled) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                    contentDescription = null,
                    tint = if (srv.enabled) p.accent else p.sub,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(srv.name.ifBlank { srv.url }, color = p.text, fontSize = 13.sp)
                    Text(srv.url, color = p.sub, fontSize = 10.5.sp)
                }
                IconButton(
                    onClick = {
                        app.settings.update {
                            it.copy(mcpServers = it.mcpServers.map { x ->
                                if (x.id == srv.id) x.copy(enabled = !x.enabled) else x
                            })
                        }
                    }
                ) {
                    Icon(
                        if (srv.enabled) Icons.Rounded.Check else Icons.Rounded.Close,
                        contentDescription = null,
                        tint = if (srv.enabled) p.good else p.sub,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = {
                        app.settings.update {
                            it.copy(mcpServers = it.mcpServers.filter { x -> x.id != srv.id })
                        }
                    }
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = p.danger, modifier = Modifier.size(16.dp))
                }
            }
        }

        // 添加新服务器
        Text("添加 MCP 服务器", color = p.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        val newId = remember { java.util.UUID.randomUUID().toString() }
        var newName by remember { mutableStateOf("") }
        var newUrl by remember { mutableStateOf("") }
        var newKey by remember { mutableStateOf("") }

        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("名称（如：我的服务器）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newUrl,
            onValueChange = { newUrl = it },
            label = { Text("URL（如 http://192.168.1.100:3000/mcp）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = newKey,
            onValueChange = { newKey = it },
            label = { Text("API Key / Bearer Token（可选）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                if (newUrl.isBlank()) return@Button
                app.settings.update {
                    it.copy(mcpServers = it.mcpServers + com.agnet.app.data.repo.McpServerConfig(
                        id = newId,
                        name = newName.ifBlank { newUrl },
                        url = newUrl.trim(),
                        apiKey = newKey.trim()
                    ))
                }
                newName = ""; newUrl = ""; newKey = ""
            },
            enabled = newUrl.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("添加")
        }

        Spacer(Modifier.height(24.dp))
    }
}
