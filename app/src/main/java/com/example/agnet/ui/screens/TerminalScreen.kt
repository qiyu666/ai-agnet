package com.example.agnet.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agnet.viewmodel.AgentViewModel
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerminalScreen(vm: AgentViewModel) {
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var lines by remember {
        mutableStateOf(
            listOf(
                "Agnet 终端 · shell=${vm.settings.shellBin.ifBlank { "自动探测" }}",
                "工作目录: ${vm.workDir}"
            )
        )
    }
    var busy by remember { mutableStateOf(false) }
    var useProot by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()

    LaunchedEffect(lines.size) {
        runCatching { scroll.animateScrollTo(scroll.maxValue) }
    }

    fun run(cmd: String) {
        val c = cmd.trim()
        if (c.isEmpty() || busy) return
        lines = lines + "$ $c"
        busy = true
        scope.launch {
            val prootOn = useProot && vm.activeRootPath.isNotBlank()
            val res = vm.runShell(c, useProot = prootOn)
            lines = lines + res.render(20_000)
            busy = false
        }
        input = ""
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("终端", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        if (busy) "执行中…" else "就绪",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                IconButton(onClick = { lines = emptyList<String>() }) {
                    Icon(Icons.Filled.ClearAll, contentDescription = "清屏")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(10.dp)
            ) {
                lines.forEach { line ->
                    Text(
                        line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                if (busy) {
                    Text(
                        "▌",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            listOf("ls -la", "pwd", "uname -a", "proot --version", "id").forEach { q ->
                TextButton(onClick = { run(q) }, enabled = !busy) {
                    Text(q, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (vm.activeRootPath.isBlank()) "proot：未安装 rootfs（去设置下载/用内置 Alpine）"
                else "proot（当前 root: ${File(vm.activeRootPath).name}）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = useProot && vm.activeRootPath.isNotBlank(),
                onCheckedChange = { useProot = it },
                enabled = vm.activeRootPath.isNotBlank()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("输入 shell 命令…", fontSize = 13.sp) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
            )
            IconButton(onClick = { run(input) }, enabled = !busy) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "执行")
            }
        }
    }
}
