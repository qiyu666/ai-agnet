package com.agnet.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agnet.app.data.ConversationEntity
import com.agnet.app.ui.theme.LocalPalette

/** 侧边抽屉：新建对话、功能入口、历史对话（类似 DSH Go 的抽屉导航）。 */
@Composable
fun AppDrawerContent(
    conversations: List<ConversationEntity>,
    currentChatId: String?,
    onNewChat: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenFiles: () -> Unit,
    onOpenDev: () -> Unit,
    onOpenTerm: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val p = LocalPalette.current
    ModalDrawerSheet(drawerContainerColor = p.bg, drawerContentColor = p.text) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.padding(start = 18.dp, end = 16.dp, top = 18.dp, bottom = 8.dp)) {
                Text("Agentic", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = p.text)
                Text("AI 开发 Agent", fontSize = 11.sp, color = p.sub)
            }
            DrawerItem(
                icon = Icons.Rounded.Add,
                label = "新建对话",
                onClick = onNewChat,
                highlight = true
            )
            Spacer(Modifier.height(4.dp))
            DrawerItem(Icons.Rounded.FolderOpen, "文件管理", onOpenFiles)
            DrawerItem(Icons.Rounded.Terminal, "终端", onOpenTerm)
            DrawerItem(Icons.Rounded.Memory, "工作区 / Linux 环境", onOpenDev)
            DrawerItem(Icons.Rounded.Psychology, "长期记忆", onOpenMemory)
            DrawerItem(Icons.Rounded.Settings, "设置", onOpenSettings)
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = p.hairline)
            Text(
                "对话（${conversations.size}）",
                color = p.sub,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 4.dp)
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)
            ) {
                items(conversations, key = { it.id }) { c ->
                    val selected = c.id == currentChatId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) p.accent.copy(alpha = 0.14f) else p.bg)
                            .clickable { onOpenChat(c.id) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = c.title,
                                color = if (selected) p.accent else p.text,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(drawerTimeAgo(c.updatedAt), color = p.sub, fontSize = 10.sp)
                        }
                        if (c.summary.isNotBlank()) {
                            Text("摘要", color = p.sub, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    highlight: Boolean = false
) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlight) p.accent.copy(alpha = 0.14f) else p.bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (highlight) p.accent else p.sub,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            color = if (highlight) p.accent else p.text,
            fontSize = 13.5.sp,
            fontWeight = if (highlight) FontWeight.Medium else FontWeight.Normal
        )
    }
}

private fun drawerTimeAgo(ts: Long): String {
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
