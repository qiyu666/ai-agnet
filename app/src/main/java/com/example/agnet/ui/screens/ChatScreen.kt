package com.example.agnet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agnet.data.AgentMode
import com.example.agnet.data.TokenCounter
import com.example.agnet.ui.MarkdownText
import com.example.agnet.viewmodel.AgentViewModel
import com.example.agnet.viewmodel.UiMessage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: AgentViewModel) {
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var showLog by remember { mutableStateOf(false) }
    var confirmNew by remember { mutableStateOf(false) }

    LaunchedEffect(vm.messages.size, vm.streamingText.length) {
        val count = vm.messages.size + if (vm.streamingText.isNotEmpty()) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("Agnet", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        vm.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (vm.agentMode == AgentMode.PLAN)
                        MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clickable {
                        vm.setMode(if (vm.agentMode == AgentMode.PLAN) AgentMode.AUTO else AgentMode.PLAN)
                    }
                ) {
                    Text(
                        if (vm.agentMode == AgentMode.PLAN) "PLAN 只读" else "AUTO",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (vm.agentMode == AgentMode.PLAN)
                            MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    "≈${vm.currentTokenEstimate()} tok",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 4.dp)
                )
                IconButton(onClick = { confirmNew = true }) {
                    Icon(Icons.Filled.AddComment, contentDescription = "新会话")
                }
                IconButton(onClick = { vm.clearConversation() }) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = "清空对话")
                }
                IconButton(onClick = { showLog = true }) {
                    Icon(Icons.Filled.Description, contentDescription = "日志")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        vm.errorBanner?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.15f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "⚠ $err",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Spacer(Modifier.padding(top = 6.dp)) }
            items(vm.messages.size) { idx ->
                MessageBubble(vm.messages[idx])
            }
            if (vm.streamingText.isNotEmpty()) {
                item { StreamingBubble(vm.streamingText) }
            }
            if (vm.messages.isEmpty() && !vm.running) {
                item { WelcomeHint() }
            }
            item { Spacer(Modifier.padding(bottom = 4.dp)) }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("告诉 Agnet 要做什么…", fontSize = 13.sp) },
                maxLines = 4,
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            FilledIconButton(
                onClick = {
                    if (vm.running) {
                        vm.stop()
                    } else {
                        val text = input.trim()
                        input = ""
                        vm.send(text)
                    }
                }
            ) {
                Icon(
                    if (vm.running) Icons.Filled.Stop else Icons.Filled.Send,
                    contentDescription = if (vm.running) "停止" else "发送"
                )
            }
        }
    }

    if (showLog) {
        val lines = remember(showLog) { vm.sessionLog.tail(150) }
        AlertDialog(
            onDismissRequest = { showLog = false },
            title = { Text("运行日志") },
            text = {
                Text(
                    if (lines.isEmpty()) "(暂无日志)" else lines.joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { showLog = false }) { Text("关闭") } }
        )
    }

    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            title = { Text("开始新会话？") },
            text = { Text("将清空当前对话与统计，但保留设置与已安装 rootfs。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmNew = false
                    vm.newSession()
                }) { Text("新会话") }
            },
            dismissButton = { TextButton(onClick = { confirmNew = false }) { Text("取消") } }
        )
    }
}

@Composable
private fun MessageBubble(m: UiMessage) {
    when (m) {
        is UiMessage.User -> Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    m.text,
                    modifier = Modifier.padding(10.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 14.sp
                )
            }
        }

        is UiMessage.Assistant -> Row(Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                MarkdownText(
                    m.text,
                    modifier = Modifier.padding(10.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        is UiMessage.Tool -> ToolCard(m)

        is UiMessage.Note -> Text(
            m.text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun StreamingBubble(text: String) {
    Row(Modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(Modifier.padding(10.dp)) {
                MarkdownText(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (text.isNotEmpty()) {
                    Text("▌", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ToolCard(m: UiMessage.Tool) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(
                "🛠 ${m.call.name}",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            val argStr = m.call.arguments.entries.joinToString(", ") { "${it.key}=${it.value}" }
            if (argStr.isNotEmpty()) {
                Text(
                    argStr.take(400),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (m.result == null) {
                Text(
                    "执行中…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    if (m.result.isError) "✗ 出错" else "✓ 完成",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (m.result.isError) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
                Text(
                    m.result.content.take(700),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 12,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WelcomeHint() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "👋 我是 Agnet，你的安卓本地 Agent",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "我能读写删除文件、搜索、执行终端/ proot 命令、读写剪贴板、抓取网页、统计 token。\n" +
                    "先在「设置」里填好 API Key 和模型，然后直接告诉我要做什么。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
