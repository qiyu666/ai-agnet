package com.agnet.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.agnet.app.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BackupActions(
    val export: () -> Unit,
    val restore: () -> Unit
)

@Composable
fun rememberBackupActions(app: App): BackupActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val json = withContext(Dispatchers.IO) { app.chatRepo.exportAll() }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                }
                Toast.makeText(
                    context,
                    if (result.isSuccess) "备份已导出" else "导出失败：${result.exceptionOrNull()?.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()?.use { it.readText() } ?: ""
                    }
                    withContext(Dispatchers.IO) {
                        app.chatRepo.importAll(text, replace = false)
                    }
                }
                Toast.makeText(
                    context,
                    if (result.isSuccess) "已导入 ${result.getOrNull()} 条消息"
                    else "导入失败：${result.exceptionOrNull()?.message}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    return BackupActions(
        export = { createLauncher.launch("agentic-backup.json") },
        restore = { openLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
    )
}
