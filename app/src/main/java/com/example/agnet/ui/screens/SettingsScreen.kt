package com.example.agnet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agnet.data.LlmConfig
import com.example.agnet.data.UserSettings
import com.example.agnet.tools.RootfsManager
import com.example.agnet.viewmodel.AgentViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AgentViewModel) {
    val initial = vm.settings
    var baseUrl by remember { mutableStateOf(initial.llm.baseUrl) }
    var apiKey by remember { mutableStateOf(initial.llm.apiKey) }
    var model by remember { mutableStateOf(initial.llm.model) }
    var temperature by remember { mutableStateOf(initial.llm.temperature.toString()) }
    var maxTokens by remember { mutableStateOf(initial.llm.maxTokens.toString()) }
    var maxIterations by remember { mutableStateOf(initial.llm.maxIterations.toString()) }
    var systemPrompt by remember { mutableStateOf(initial.llm.systemPrompt) }
    var workDir by remember { mutableStateOf(initial.workDir) }
    var shellBin by remember { mutableStateOf(initial.shellBin) }
    var prootRootfs by remember { mutableStateOf(initial.prootRootfs) }
    var prootBinary by remember { mutableStateOf(initial.prootBinary) }
    var autoApprove by remember { mutableStateOf(initial.autoApproveShell) }
    var maxOutput by remember { mutableStateOf(initial.maxToolOutputChars.toString()) }
    var savedHint by remember { mutableStateOf<String?>(null) }
    var showLog by remember { mutableStateOf(false) }

    // model picker + capability
    var showModelPicker by remember { mutableStateOf(false) }
    // rootfs management
    var showRootfsDialog by remember { mutableStateOf(false) }
    var rfsDistro by remember { mutableStateOf("Alpine") }
    var rfsMirror by remember { mutableStateOf(initial.mirror) }
    var rfsCustomUrl by remember { mutableStateOf("") }
    var rfsTarget by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("设置", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionTitle("模型 / API")
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("Base URL") },
                placeholder = { Text("https://api.openai.com/v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API Key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("模型名称") },
                placeholder = { Text("gpt-4o-mini / deepseek-chat …") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = temperature,
                    onValueChange = { temperature = it },
                    label = { Text("temperature") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = maxTokens,
                    onValueChange = { maxTokens = it },
                    label = { Text("max_tokens") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedTextField(
                value = maxIterations,
                onValueChange = { maxIterations = it },
                label = { Text("最大工具迭代次数") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                label = { Text("系统提示词（留空用默认）") },
                placeholder = { Text(LlmConfig.DEFAULT_SYSTEM) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 200.dp),
                textStyle = MaterialTheme.typography.bodySmall
            )

            // 模型自动拉取 / 能力
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "已拉取 ${vm.modelOptions.size} 个模型",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { vm.fetchModels() }, enabled = !vm.fetchingModels) {
                    Text(if (vm.fetchingModels) "拉取中…" else "拉取模型列表")
                }
            }
            if (vm.modelOptions.isNotEmpty()) {
                TextButton(onClick = { showModelPicker = true }) {
                    Text("选择模型: ${model}", style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = { vm.fetchModelInfo() }) { Text("查询模型信息") }
            }
            vm.modelInfoLine?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SectionTitle("环境")
            OutlinedTextField(
                value = workDir,
                onValueChange = { workDir = it },
                label = { Text("工作目录（留空=应用私有目录）") },
                placeholder = { Text(vm.workDir) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = shellBin,
                onValueChange = { shellBin = it },
                label = { Text("Shell 路径（留空=自动探测）") },
                placeholder = { Text("/system/bin/sh 或 proot 里的 bash") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = prootRootfs,
                onValueChange = { prootRootfs = it },
                label = { Text("proot rootfs 目录（留空=不用 proot）") },
                placeholder = { Text("/data/data/…/files/ubuntu") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = prootBinary,
                onValueChange = { prootBinary = it },
                label = { Text("proot 可执行文件") },
                placeholder = { Text("proot") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )

            // ---- rootfs / proot 发行版管理 ----
            SectionTitle("Rootfs（proot 发行版）")
            Text(
                "当前默认: " + (if (vm.activeRootPath.isBlank()) "（无）" else File(vm.activeRootPath).name),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
            Button(onClick = { showRootfsDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("下载 rootfs（清华 / 阿里 · Debian/Ubuntu/Arch/Alpine）")
            }
            if (vm.rootfsBusy) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = {
                        val (done, total) = vm.rootfsProgress
                        if (total <= 0) 0.4f else done.toFloat() / total.toFloat()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            vm.rootfsMsg?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            vm.installedRoots.forEach { r ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${r.name} (${r.distro} / ${r.arch})",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        if (vm.settings.activeRoot == r.name) {
                            Text("默认", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        TextButton(onClick = { vm.activateRoot(r.name) }, enabled = r.builtin == false || vm.settings.activeRoot != r.name) {
                            Text("设为默认")
                        }
                        TextButton(onClick = { vm.deleteRoot(r.name) }, enabled = vm.settings.activeRoot != r.name) {
                            Text("删除")
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("自动批准 shell 命令", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "关闭时 shell 工具仍可执行，仅作标记",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = autoApprove, onCheckedChange = { autoApprove = it })
            }
            OutlinedTextField(
                value = maxOutput,
                onValueChange = { maxOutput = it },
                label = { Text("工具输出最大字符数") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodySmall
            )

            Spacer(Modifier.height(4.dp))
            Button(
                onClick = {
                    val n = UserSettings(
                        llm = initial.llm.copy(
                            baseUrl = baseUrl.trim().ifBlank { "https://api.openai.com/v1" },
                            apiKey = apiKey.trim(),
                            model = model.trim().ifBlank { "gpt-4o-mini" },
                            temperature = temperature.toFloatOrNull() ?: 0.2f,
                            maxTokens = maxTokens.toIntOrNull()?.coerceIn(0, 200_000) ?: 4096,
                            maxIterations = maxIterations.toIntOrNull()?.coerceIn(1, 50) ?: 12,
                            systemPrompt = systemPrompt.trim()
                        ),
                        workDir = workDir.trim(),
                        shellBin = shellBin.trim(),
                        prootRootfs = prootRootfs.trim(),
                        prootBinary = prootBinary.trim().ifBlank { "proot" },
                        autoApproveShell = autoApprove,
                        maxToolOutputChars = maxOutput.toIntOrNull()?.coerceIn(1000, 500_000) ?: 20_000
                    )
                    vm.updateSettings(n)
                    savedHint = "已保存 ✓"
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("保存设置") }

            savedHint?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            TextButton(onClick = { showLog = true }) { Text("查看运行日志") }
            FileToolsHint()
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showLog) {
        val lines = remember(showLog) { vm.sessionLog.tail(200) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("运行日志") },
            text = {
                Text(
                    if (lines.isEmpty()) "(暂无日志)" else lines.joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { vm.sessionLog.clear(); showLog = false }) {
                        Text("清空日志")
                    }
                    TextButton(onClick = { showLog = false }) { Text("关闭") }
                }
            }
        )
    }

    if (showModelPicker) {
        AlertDialog(
            onDismissRequest = { showModelPicker = false },
            title = { Text("选择模型") },
            text = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    vm.modelOptions.forEach { m ->
                        Text(
                            m.id,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { model = m.id; showModelPicker = false }
                                .padding(vertical = 6.dp)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPicker = false }) { Text("关闭") }
            }
        )
    }

    if (showRootfsDialog) {
        AlertDialog(
            onDismissRequest = { if (!vm.rootfsBusy) showRootfsDialog = false },
            title = { Text("下载 rootfs") },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                    Text("发行版", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RootfsManager.DISTROS.forEach { d ->
                            Surface(
                                color = if (rfsDistro == d) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable { rfsDistro = d }
                            ) {
                                Text(
                                    d,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("镜像源", style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RootfsManager.MIRROR_NAMES.forEach { (id, label) ->
                            Surface(
                                color = if (rfsMirror == id) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                modifier = Modifier.clickable { rfsMirror = id }
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rfsTarget,
                        onValueChange = { rfsTarget = it },
                        label = { Text("保存名（留空=发行版名）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = rfsCustomUrl,
                        onValueChange = { rfsCustomUrl = it },
                        label = { Text("自定义下载地址（留空=用上面的镜像）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        textStyle = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = rfsTarget.ifBlank { rfsDistro.lowercase() }
                        showRootfsDialog = false
                        vm.downloadRoot(rfsDistro, rfsMirror, rfsCustomUrl, target)
                    },
                    enabled = !vm.rootfsBusy
                ) { Text("下载并安装") }
            },
            dismissButton = {
                TextButton(onClick = { showRootfsDialog = false }, enabled = !vm.rootfsBusy) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun FileToolsHint() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            "可用工具：read_file / write_file / delete_file / list_dir / move_file / make_dir / " +
                "execute_shell / search_files / clipboard_get / clipboard_set / count_tokens / web_fetch",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp)
        )
    }
}
