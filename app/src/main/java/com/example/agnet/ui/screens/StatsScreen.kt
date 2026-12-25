package com.example.agnet.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agnet.data.Role
import com.example.agnet.data.TokenCounter
import com.example.agnet.viewmodel.AgentViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(vm: AgentViewModel) {
    val key = vm.messages.size
    val sessionTokens = remember(key) { TokenCounter.estimate(vm.history) }
    val byRole = remember(key) {
        vm.history.groupBy { it.role }
            .mapValues { (_, msgs) -> msgs.sumOf { TokenCounter.estimate(it.content) } }
    }
    val totalPrompt = vm.totalPromptTokens
    val totalCompletion = vm.totalCompletionTokens

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Token 统计", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("当前会话", "≈$sessionTokens", "tokens", Modifier.weight(1f))
                MetricCard("LLM 调用", vm.llmCalls.toString(), "次", Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("累计 Prompt", totalPrompt.toString(), "tokens", Modifier.weight(1f))
                MetricCard("累计 Completion", totalCompletion.toString(), "tokens", Modifier.weight(1f))
            }

            SectionCard("按角色分布") {
                val total = byRole.values.sum().coerceAtLeast(1)
                listOf(Role.USER, Role.ASSISTANT, Role.TOOL).forEach { role ->
                    val v = byRole[role] ?: 0
                    Column(Modifier.padding(vertical = 3.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                roleLabel(role),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "$v (${v * 100 / total}%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        LinearProgressIndicator(
                            progress = { v.toFloat() / total },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            SectionCard("工具调用次数") {
                if (vm.toolCallCounts.isEmpty()) {
                    Text(
                        "还没有调用过工具",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                } else {
                    val max = vm.toolCallCounts.values.maxOrNull()?.coerceAtLeast(1) ?: 1
                    vm.toolCallCounts.entries.sortedByDescending { it.value }.forEach { (name, count) ->
                        Column(Modifier.padding(vertical = 3.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "$count 次",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            LinearProgressIndicator(
                                progress = { count.toFloat() / max },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            SectionCard("最近消息 token") {
                val recent = remember(key) {
                    vm.history.takeLast(12).map { it to TokenCounter.estimate(it.content) }
                }
                if (recent.isEmpty()) {
                    Text(
                        "还没有消息",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                } else {
                    recent.forEach { (msg, tokens) ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                roleLabel(msg.role),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "≈$tokens tok",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Text(
                "注：token 为本地启发式估算（中文≈1.3/字，拉丁≈4字符/词），与真实计费可能有偏差。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun roleLabel(role: Role): String = when (role) {
    Role.SYSTEM -> "System"
    Role.USER -> "用户"
    Role.ASSISTANT -> "助手"
    Role.TOOL -> "工具"
}

@Composable
private fun MetricCard(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                Text(
                    value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    " $unit",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            content()
        }
    }
}
