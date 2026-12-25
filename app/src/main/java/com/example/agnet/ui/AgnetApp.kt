package com.example.agnet.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.agnet.ui.screens.ChatScreen
import com.example.agnet.ui.screens.FilesScreen
import com.example.agnet.ui.screens.SettingsScreen
import com.example.agnet.ui.screens.StatsScreen
import com.example.agnet.ui.screens.TerminalScreen
import com.example.agnet.viewmodel.AgentViewModel

enum class Tab(val label: String, val icon: ImageVector) {
    CHAT("对话", Icons.Filled.Chat),
    FILES("文件", Icons.Filled.Folder),
    TERMINAL("终端", Icons.Filled.Terminal),
    STATS("Token", Icons.Filled.Analytics),
    SETTINGS("设置", Icons.Filled.Settings)
}

@Composable
fun AgnetRoot(vm: AgentViewModel) {
    var tab by remember { mutableStateOf(Tab.CHAT) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = t.label) },
                        label = { Text(t.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.CHAT -> ChatScreen(vm)
                Tab.FILES -> FilesScreen(vm)
                Tab.TERMINAL -> TerminalScreen(vm)
                Tab.STATS -> StatsScreen(vm)
                Tab.SETTINGS -> SettingsScreen(vm)
            }
        }
    }
}
