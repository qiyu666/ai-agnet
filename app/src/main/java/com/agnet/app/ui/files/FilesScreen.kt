package com.agnet.app.ui.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.agnet.app.App
import com.agnet.app.ui.theme.LocalPalette
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(app: App, onBack: () -> Unit) {
    val vm: FilesViewModel = viewModel(
        key = "files",
        factory = viewModelFactory { initializer { FilesViewModel(app) } }
    )
    val ui by vm.ui.collectAsState()
    val p = LocalPalette.current
    val context = LocalContext.current
    LaunchedEffect(Unit) { vm.onEnter() }

    var actionTarget by remember { mutableStateOf<File?>(null) }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    /** 重命名实时预览草稿：输入即改、清空回旧名、不动不改。 */
    var renameLive by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<File?>(null) }
    var newFileOpen by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }
    var newFolderOpen by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val previewFile = ui.preview?.let { File(it) }

    LaunchedEffect(ui.message) {
        if (ui.message != null) {
            val m = ui.message
            delay(2500)
            if (vm.ui.value.message == m) vm.clearMessage()
        }
    }
    LaunchedEffect(ui.error) {
        if (ui.error != null) {
            val e = ui.error
            delay(4000)
            if (vm.ui.value.error == e) vm.clearMessage()
        }
    }

    Scaffold(
        containerColor = p.bg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = previewFile?.name ?: ui.titlePath(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (ui.preview != null) vm.closePreview() else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (ui.preview == null) {
                        IconButton(onClick = { newFileName = ""; newFileOpen = true }) {
                            Icon(Icons.Rounded.NoteAdd, contentDescription = "新建文件")
                        }
                        IconButton(onClick = { newFolderName = ""; newFolderOpen = true }) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "新建文件夹")
                        }
                        IconButton(onClick = { vm.refresh() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新")
                        }
                    } else {
                        IconButton(onClick = { actionTarget = previewFile }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = p.bg,
                    titleContentColor = p.text,
                    navigationIconContentColor = p.text,
                    actionIconContentColor = p.sub
                )
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (previewFile != null) {
                Box(Modifier.fillMaxSize()) {
                    FilePreview(previewFile, ui, vm)
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = vm::goUp, enabled = vm.canGoUp()) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("上一级", fontSize = 12.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${ui.items.size} 项",
                        color = p.sub,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                ui.error?.let {
                    Text(
                        it,
                        color = p.danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                    )
                }
                ui.message?.let {
                    Text(
                        it,
                        color = p.good,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                    )
                }
                when {
                    ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = p.accent)
                    }
                    ui.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("这个目录是空的", color = p.sub, fontSize = 13.sp)
                    }
                    else -> LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(ui.items, key = { it.file.absolutePath }) { item ->
                            FileRow(
                                item = item,
                                displayName = if (renameTarget == item.file && renameLive.isNotBlank()) renameLive else item.name,
                                onClick = {
                                    if (item.isDir) vm.openDir(item.file) else vm.openFile(item.file)
                                },
                                onLongClick = { actionTarget = item.file }
                            )
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            containerColor = p.card,
            title = { Text(target.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = {
                        renameLive = target.name
                        renameTarget = target
                        actionTarget = null
                    }) { Text("重命名") }
                    TextButton(onClick = {
                        deleteTarget = target
                        actionTarget = null
                    }) { Text("删除", color = p.danger) }
                    TextButton(onClick = {
                        vm.copyFile(target)
                        actionTarget = null
                    }) { Text("复制") }
                    if (ui.copiedPath != null) {
                        TextButton(onClick = {
                            vm.paste()
                            actionTarget = null
                        }) { Text("粘贴到当前目录") }
                    }
                    TextButton(onClick = {
                        vm.touch(target)
                        actionTarget = null
                    }) { Text("修改时间为现在") }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionTarget = null }) { Text("取消") }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = p.card,
            title = { Text("重命名「${target.name}」") },
            text = {
                OutlinedTextField(
                    value = renameLive,
                    onValueChange = { renameLive = it },
                    label = { Text("新名称（清空保持原名）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renameTarget = null
                    // 清空（回到旧名）或没改 → 不重命名；输入了新名字才应用
                    if (renameLive.isNotBlank() && renameLive != target.name) {
                        vm.rename(target, renameLive)
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = p.card,
            title = { Text("删除「${target.name}」？") },
            text = { Text(if (target.isDirectory) "目录及其全部内容将被删除，无法恢复。" else "文件将被删除，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    vm.delete(target)
                }) { Text("删除", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }

    if (newFileOpen) {
        AlertDialog(
            onDismissRequest = { newFileOpen = false },
            containerColor = p.card,
            title = { Text("新建文件") },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    label = { Text("文件名") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    newFileOpen = false
                    vm.createFile(newFileName)
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { newFileOpen = false }) { Text("取消") }
            }
        )
    }

    if (newFolderOpen) {
        AlertDialog(
            onDismissRequest = { newFolderOpen = false },
            containerColor = p.card,
            title = { Text("新建文件夹") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("文件夹名") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    newFolderOpen = false
                    vm.createDir(newFolderName)
                }) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { newFolderOpen = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    item: FileItem,
    displayName: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            fileIcon(item),
            contentDescription = null,
            tint = if (item.isDir) p.accent else p.sub,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                displayName,
                color = p.text,
                fontSize = 13.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (item.isDir) "文件夹 · ${fileTime(item.modified)}"
                else "${humanFileSize(item.size)} · ${fileTime(item.modified)}",
                color = p.sub,
                fontSize = 10.5.sp
            )
        }
    }
}

private fun fileIcon(item: FileItem): ImageVector = if (item.isDir) {
    Icons.Rounded.Folder
} else when (kindOf(item.file)) {
    FileKind.IMAGE -> Icons.Rounded.Image
    FileKind.AUDIO -> Icons.Rounded.AudioFile
    FileKind.VIDEO -> Icons.Rounded.VideoFile
    FileKind.TEXT -> Icons.Rounded.Description
    FileKind.OTHER -> Icons.Rounded.InsertDriveFile
}

private fun humanFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1073741824.0)
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1048576.0)
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun fileTime(ts: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts))

@Composable
private fun FilePreview(file: File, ui: FilesUiState, vm: FilesViewModel) {
    val p = LocalPalette.current
    when (kindOf(file)) {
        FileKind.IMAGE -> ImagePreview(file)
        FileKind.AUDIO -> AudioPlayer(file)
        FileKind.VIDEO -> VideoPlayer(file)
        else -> {
            if (ui.previewTextFile()) {
                Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                    when {
                        ui.editorTooBig -> Box(
                            Modifier.fillMaxWidth().weight(1f),
                            contentAlignment = Alignment.Center
                        ) { Text("文件超过 2MB，无法在编辑器中打开", color = p.sub) }
                        ui.editorError != null -> Box(
                            Modifier.fillMaxWidth().weight(1f),
                            contentAlignment = Alignment.Center
                        ) { Text(ui.editorError ?: "", color = p.danger) }
                        else -> OutlinedTextField(
                            value = ui.editorText,
                            onValueChange = vm::setEditorText,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            textStyle = LocalTextStyle.current.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp
                            ),
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = p.accent,
                                unfocusedBorderColor = p.hairline,
                                focusedContainerColor = p.card,
                                unfocusedContainerColor = p.card,
                                cursorColor = p.accent,
                                focusedTextColor = p.text,
                                unfocusedTextColor = p.text
                            )
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = vm::saveEditor,
                            enabled = ui.editorDirty && !ui.editorTooBig && ui.editorError == null,
                            shape = RoundedCornerShape(12.dp)
                        ) { Text(if (ui.editorDirty) "保存" else "已保存", fontSize = 13.sp) }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "${humanFileSize(file.length())} · 可编辑文本",
                            color = p.sub,
                            fontSize = 11.sp
                        )
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.InsertDriveFile,
                        contentDescription = null,
                        tint = p.sub,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(file.name, color = p.text, fontSize = 14.sp)
                    Text(
                        "${humanFileSize(file.length())} · 不支持预览此类型文件",
                        color = p.sub,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ImagePreview(file: File) {
    val p = LocalPalette.current
    var bitmap by remember(file.absolutePath) { mutableStateOf<ImageBitmap?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    LaunchedEffect(file.absolutePath) {
        val res = withContext(Dispatchers.IO) {
            runCatching { decodeSampled(file, 2048) }.getOrNull()
        }
        if (res != null) bitmap = res.asImageBitmap() else error = "无法加载图片"
    }
    Column(
        Modifier.fillMaxSize().padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center
        ) {
            when {
                error != null -> Text(error ?: "无法加载图片", color = p.danger)
                bitmap == null -> CircularProgressIndicator(color = p.accent)
                else -> Image(
                    bitmap = bitmap!!,
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(humanFileSize(file.length()), color = p.sub, fontSize = 11.sp)
    }
}

private fun decodeSampled(file: File, maxSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxSize || bounds.outHeight / sample > maxSize) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeFile(file.absolutePath, opts)
}

@Composable
private fun AudioPlayer(file: File) {
    val p = LocalPalette.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf(0) }
    var duration by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(file.absolutePath) {
        val mp = MediaPlayer()
        val ok = runCatching {
            mp.setDataSource(file.absolutePath)
            mp.prepare()
            duration = mp.duration.coerceAtLeast(0)
            true
        }.onFailure { error = "无法播放：${it.message}" }.getOrDefault(false)
        if (ok) {
            mp.setOnCompletionListener {
                playing = false
                position = 0
            }
            player = mp
        } else {
            runCatching { mp.release() }
        }
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }

    LaunchedEffect(playing, player) {
        while (playing) {
            val mp = player ?: break
            position = runCatching { mp.currentPosition }.getOrDefault(0)
            val d = runCatching { mp.duration }.getOrDefault(0)
            if (d > 0) duration = d
            delay(300)
        }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Rounded.AudioFile,
            contentDescription = null,
            tint = p.accent,
            modifier = Modifier.size(72.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            file.name,
            color = p.text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(20.dp))
        Slider(
            value = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
            onValueChange = { v ->
                if (duration > 0) {
                    val pos = (v * duration).toInt()
                    runCatching { player?.seekTo(pos) }
                    position = pos
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = p.accent,
                activeTrackColor = p.accent,
                inactiveTrackColor = p.hairline
            )
        )
        Row(Modifier.fillMaxWidth()) {
            Text(fmtTime(position), color = p.sub, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            Text(fmtTime(duration), color = p.sub, fontSize = 11.sp)
        }
        Spacer(Modifier.height(16.dp))
        FilledIconButton(
            onClick = {
                val mp = player
                if (mp == null) {
                    error = "播放器未就绪"
                    return@FilledIconButton
                }
                if (playing) {
                    runCatching { mp.pause() }
                    playing = false
                } else {
                    runCatching {
                        if (duration > 0 && position >= duration) mp.seekTo(0)
                        mp.start()
                    }.onFailure { error = "播放失败：${it.message}" }
                    playing = true
                }
            },
            enabled = error == null,
            modifier = Modifier.size(56.dp),
            shape = CircleShape
        ) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "暂停" else "播放"
            )
        }
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = p.danger, fontSize = 12.sp)
        }
    }
}

private fun fmtTime(ms: Int): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return String.format("%d:%02d", m, s)
}

@Composable
private fun VideoPlayer(file: File) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { ctx ->
                VideoView(ctx).apply {
                    setVideoPath(file.absolutePath)
                    val mc = MediaController(ctx)
                    mc.setAnchorView(this)
                    setMediaController(mc)
                    setOnPreparedListener { mp -> mp.isLooping = false }
                    start()
                }
            }
        )
        Text(
            file.name,
            color = p.sub,
            fontSize = 12.sp,
            modifier = Modifier.padding(12.dp)
        )
    }
}
