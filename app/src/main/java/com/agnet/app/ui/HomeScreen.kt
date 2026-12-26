package com.agnet.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agnet.app.App
import com.agnet.app.data.ConversationEntity
import com.agnet.app.ui.theme.LocalPalette
import java.util.UUID
import kotlinx.coroutines.launch

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    app: App,
    onOpenChat: (String) -> Unit,
    onSettings: () -> Unit,
    onOpenDev: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenDrawer: () -> Unit
) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val convos by app.chatRepo.observeConversations().collectAsState(initial = emptyList())
    val settings by app.settings.settings.collectAsState()
    val backup = rememberBackupActions(app)

    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var moreTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var renameTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ConversationEntity?>(null) }
    var clearAllConfirm by remember { mutableStateOf(false) }

    val filtered = remember(convos, query) {
        if (query.isBlank()) convos
        else convos.filter { it.title.contains(query.trim(), ignoreCase = true) }
    }

    Scaffold(
        containerColor = p.bg,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    scope.launch {
                        val id = UUID.randomUUID().toString().replace("-", "")
                        app.chatRepo.createConversation(id)
                        onOpenChat(id)
                    }
                },
                containerColor = p.accent,
                contentColor = Color.White,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("新建对话", fontWeight = FontWeight.Medium) }
            )
        },
        topBar = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Rounded.Menu, contentDescription = "菜单", tint = p.text)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Agentic",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (settings.configured) p.good else p.danger)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "${settings.model} · ${if (settings.agentMode) "Agent 模式" else "标准模式"}",
                                fontSize = 11.sp,
                                color = p.sub,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) query = ""
                    }) {
                        Icon(Icons.Rounded.Search, contentDescription = "搜索", tint = p.sub)
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多", tint = p.sub)
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = p.card
                        ) {
                            DropdownMenuItem(
                                text = { Text("设置") },
                                onClick = { menuOpen = false; onSettings() }
                            )
                            DropdownMenuItem(
                                text = { Text("工作区 / Linux 环境") },
                                onClick = { menuOpen = false; onOpenDev() }
                            )
                            DropdownMenuItem(
                                text = { Text("文件管理") },
                                onClick = { menuOpen = false; onOpenFiles() }
                            )
                            DropdownMenuItem(
                                text = { Text("长期记忆") },
                                onClick = { menuOpen = false; onOpenMemory() }
                            )
                            DropdownMenuItem(
                                text = { Text("导出备份") },
                                onClick = { menuOpen = false; backup.export() }
                            )
                            DropdownMenuItem(
                                text = { Text("导入备份") },
                                onClick = { menuOpen = false; backup.restore() }
                            )
                            DropdownMenuItem(
                                text = { Text("清空所有对话", color = p.danger) },
                                onClick = { menuOpen = false; clearAllConfirm = true }
                            )
                        }
                    }
                }
                if (searchOpen) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().padding(end = 10.dp),
                        placeholder = { Text("搜索对话", color = p.sub, fontSize = 14.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = p.sub)
                        }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.card)
                            .border(1.dp, p.border, RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.ChatBubbleOutline,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = if (convos.isEmpty()) "开始你的第一个对话" else "没有找到匹配的对话",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (convos.isEmpty()) "点右下角「新建对话」，和你的 AI Agent 聊点什么。"
                        else "换个关键词试试。",
                        fontSize = 12.sp,
                        color = p.sub
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.id }) { c ->
                        ConversationRow(
                            conv = c,
                            onClick = { onOpenChat(c.id) },
                            onLongClick = { moreTarget = c }
                        )
                    }
                }
            }
        }
    }

    moreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { moreTarget = null },
            containerColor = p.card,
            title = { Text(target.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    TextButton(onClick = {
                        moreTarget = null
                        renameText = target.title
                        renameTarget = target
                    }) { Text("重命名") }
                    TextButton(onClick = {
                        moreTarget = null
                        deleteTarget = target
                    }) { Text("删除", color = p.danger) }
                }
            },
            confirmButton = {
                TextButton(onClick = { moreTarget = null }) { Text("取消") }
            }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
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
                    val title = renameText.trim().ifBlank { "新对话" }
                    renameTarget = null
                    scope.launch { app.chatRepo.renameConversation(target.id, title) }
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
            title = { Text("删除这个对话？") },
            text = { Text("「${target.title}」及其全部消息将被删除，无法恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch { app.chatRepo.deleteConversation(target) }
                }) { Text("删除", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }

    if (clearAllConfirm) {
        AlertDialog(
            onDismissRequest = { clearAllConfirm = false },
            containerColor = p.card,
            title = { Text("清空所有对话？") },
            text = { Text("所有对话与消息都会被删除，无法恢复。建议先导出备份。") },
            confirmButton = {
                TextButton(onClick = {
                    clearAllConfirm = false
                    scope.launch { app.chatRepo.clearAll() }
                }) { Text("全部清空", color = p.danger) }
            },
            dismissButton = {
                TextButton(onClick = { clearAllConfirm = false }) { Text("取消") }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conv: ConversationEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.card)
            .border(1.dp, p.border, RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.accent.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.ChatBubbleOutline,
                contentDescription = null,
                tint = p.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = conv.title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = p.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(text = timeAgo(conv.updatedAt), fontSize = 11.sp, color = p.sub)
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = p.sub.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun timeAgo(ts: Long): String {
    val diff = System.currentTimeMillis() - ts
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000} 分钟前"
        diff < 86_400_000 -> "${diff / 3_600_000} 小时前"
        diff < 86_400_000 * 7 -> "${diff / 86_400_000} 天前"
        else -> java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(ts))
    }
}
