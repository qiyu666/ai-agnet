package com.agnet.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.agnet.app.ui.DevScreen
import com.agnet.app.ui.HomeScreen
import com.agnet.app.ui.SettingsScreen
import com.agnet.app.ui.WelcomeScreen
import com.agnet.app.ui.chat.ChatScreen
import com.agnet.app.ui.theme.AgenticTheme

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

@Composable
private fun AppRoot(app: App) {
    val settings by app.settings.settings.collectAsState()
    var screen by rememberSaveable {
        mutableStateOf(if (settings.configured) "home" else "welcome")
    }
    var chatId by rememberSaveable { mutableStateOf("") }

    BackHandler(enabled = screen == "chat" || screen == "settings" || screen == "dev") {
        screen = "home"
    }

    when (screen) {
        "welcome" -> WelcomeScreen(app, onDone = { screen = "home" })
        "settings" -> SettingsScreen(app, onBack = { screen = "home" })
        "dev" -> DevScreen(app, onBack = { screen = "home" })
        "chat" -> if (chatId.isNotBlank()) {
            ChatScreen(app, chatId, onBack = { screen = "home" })
        } else {
            HomeScreen(
                app,
                onOpenChat = { chatId = it; screen = "chat" },
                onSettings = { screen = "settings" },
                onOpenDev = { screen = "dev" }
            )
        }
        else -> HomeScreen(
            app,
            onOpenChat = { chatId = it; screen = "chat" },
            onSettings = { screen = "settings" },
            onOpenDev = { screen = "dev" }
        )
    }
}
