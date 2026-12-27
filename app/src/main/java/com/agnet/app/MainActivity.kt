package com.agnet.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.agnet.app.ui.AppDrawerContent
import com.agnet.app.ui.DevScreen
import com.agnet.app.ui.HomeScreen
import com.agnet.app.ui.MemoryScreen
import com.agnet.app.ui.SettingsScreen
import com.agnet.app.ui.WelcomeScreen
import com.agnet.app.ui.TermScreen
import com.agnet.app.ui.chat.ChatScreen
import com.agnet.app.ui.files.FilesScreen
import com.agnet.app.ui.theme.AgenticTheme
import java.util.UUID
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as App
        setContent {
            val settings by app.settings.settings.collectAsState()
            AgenticTheme(themeMode = settings.theme, presetId = settings.accent) {
                AppRoot(app)
            }
        }
    }
}

private val SUB_SCREENS = setOf("chat", "settings", "dev", "term", "files", "memory")

@Composable
private fun AppRoot(app: App) {
    val settings by app.settings.settings.collectAsState()
    var screen by rememberSaveable {
        mutableStateOf(if (settings.hasAnyProvider) "home" else "welcome")
    }
    var chatId by rememberSaveable { mutableStateOf("") }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val convos by app.chatRepo.observeConversations().collectAsState(initial = emptyList())

    BackHandler(enabled = screen in SUB_SCREENS) {
        screen = "home"
    }

    if (screen == "welcome") {
        WelcomeScreen(app, onDone = { screen = "home" })
        return
    }

    fun openChat(id: String) {
        chatId = id
        screen = "chat"
        scope.launch { drawerState.close() }
    }

    fun newChat() {
        scope.launch {
            val id = UUID.randomUUID().toString().replace("-", "")
            app.chatRepo.createConversation(id)
            chatId = id
            screen = "chat"
            drawerState.close()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = screen == "home",
        drawerContent = {
            AppDrawerContent(
                conversations = convos,
                currentChatId = if (screen == "chat") chatId else null,
                onNewChat = { newChat() },
                onOpenChat = { openChat(it) },
                onOpenFiles = {
                    screen = "files"
                    scope.launch { drawerState.close() }
                },
                onOpenDev = {
                    screen = "dev"
                    scope.launch { drawerState.close() }
                },
                onOpenTerm = {
                    screen = "term"
                    scope.launch { drawerState.close() }
                },
                onOpenMemory = {
                    screen = "memory"
                    scope.launch { drawerState.close() }
                },
                onOpenSettings = {
                    screen = "settings"
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        val current = if (screen == "chat" && chatId.isBlank()) "home" else screen
        when (current) {
            "chat" -> ChatScreen(
                app,
                chatId,
                onBack = { screen = "home" },
                onOpenSettings = { screen = "settings" }
            )
            "settings" -> SettingsScreen(app, onBack = { screen = "home" })
            "dev" -> DevScreen(
                app,
                onBack = { screen = "home" },
                onOpenTerm = { screen = "term" }
            )
            "term" -> TermScreen(app, onBack = { screen = "home" })
            "files" -> FilesScreen(app, onBack = { screen = "home" })
            "memory" -> MemoryScreen(app, onBack = { screen = "home" })
            else -> HomeScreen(
                app,
                onOpenChat = { openChat(it) },
                onSettings = { screen = "settings" },
                onOpenDev = { screen = "dev" },
                onOpenTerm = { screen = "term" },
                onOpenFiles = { screen = "files" },
                onOpenMemory = { screen = "memory" },
                onOpenDrawer = { scope.launch { drawerState.open() } }
            )
        }
    }
}
