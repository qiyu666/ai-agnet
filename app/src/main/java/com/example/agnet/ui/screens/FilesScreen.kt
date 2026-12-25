package com.example.agnet.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import com.example.agnet.viewmodel.AgentViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(vm: AgentViewModel) {
    val rootDir = vm.workDir
    var cwd by remember { mutableStateOf(rootDir) }
    var files by remember { mutableStateOf(listFiles(cwd)) }
    var preview by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var newContent by remember { mutableStateOf("") }

    fun reload() {
        files = listFiles(cwd)
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                if (cwd != rootDir) {
                    IconButton(onClick = {
                        cwd = File(cwd).parentFile?.absolutePath ?: rootDir
                        reload()
                    }) { Icon(Icons.Filled.ArrowBack, contentDescription = "上级") }
                }
            },
            title = {
                Column {
                    Text("文件", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        cwd,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            actions = {
                IconButton(onClick = {
                    cwd = rootDir
                    reload()
                }) { Icon(Icons.Filled.Refresh, contentDescription = "回到工作目录") }
                IconButton(onClick = { showNew = true }) {
                    Icon(Icons.Filled.Add, contentDescription = "新建文件")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        LazyColumn(Modifier.fillMaxSize()) {
            items(files.size) { idx ->
                val f = files[idx]
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (f.isDirectory) Icons.Filled.Folder else Icons.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = if (f.isDirectory) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(start = 10.dp)
                                .clickable {
                                    if (f.isDirectory) {
                                        cwd = f.absolutePath
                                        reload()
                                    } else {
                                        val text = runCatching {
                                            f.readText().take(30_000)
                                        }.getOrElse { "读取失败: ${it.message}" }
                                        preview = f.absolutePath to text
                                    }
                                }
                        ) {
                            Text(
                                f.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!f.isDirectory) {
                                Text(
                                    "${f.length()} bytes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = {
                            if (f.isDirectory) f.deleteRecursively() else f.delete()
                            reload()
                        }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "删除",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
            if (files.isEmpty()) {
                item {
                    Text(
                        "（空目录）",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    preview?.let { (path, text) ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(File(path).name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Text(
                    text,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { preview = null }) { Text("关闭") } }
        )
    }

    if (showNew) {
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("新建文件") },
            text = {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("文件名") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newContent,
                        onValueChange = { newContent = it },
                        label = { Text("内容（可留空）") },
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) {
                        File(cwd, newName).apply {
                            parentFile?.mkdirs()
                            writeText(newContent)
                        }
                        newName = ""
                        newContent = ""
                        showNew = false
                        reload()
                    }
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNew = false }) { Text("取消") }
            }
        )
    }
}

private fun listFiles(dir: String): List<File> {
    val d = File(dir)
    if (!d.exists()) d.mkdirs()
    return d.listFiles()
        ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        ?: emptyList()
}
