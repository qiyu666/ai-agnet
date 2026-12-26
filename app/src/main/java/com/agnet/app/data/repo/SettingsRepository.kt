package com.agnet.app.data.repo

import android.content.Context
import com.agnet.app.BuildConfig
import com.agnet.app.api.ProviderPreset
import com.google.gson.Gson
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-wide settings, persisted as JSON in filesDir.
 *
 * Standard-mode (chat) token limit is 10,000,000 as requested;
 * agent mode reuses the same cap.
 */
data class AppSettings(
    val provider: String = BuildConfig.DEFAULT_PROVIDER.ifBlank { ProviderPreset.DEEPSEEK.id },
    val baseUrl: String = BuildConfig.DEFAULT_BASE_URL.ifBlank { ProviderPreset.DEEPSEEK.baseUrl },
    val apiKey: String = BuildConfig.DEFAULT_API_KEY,
    val model: String = BuildConfig.DEFAULT_MODEL.ifBlank { ProviderPreset.DEEPSEEK.defaultModel },
    val temperature: Double = 0.7,
    val topP: Double = 0.9,
    /** Max output tokens per reply — standard mode cap. */
    val maxTokens: Int = 10_000_000,
    val systemPrompt: String =
        "你是 Agentic，一个运行在用户手机上的 AI 助手。回答简洁、准确，使用与用户相同的语言。" +
            "可以用 Markdown 组织内容；涉及代码时给出完整可运行的示例。",
    val agentMode: Boolean = true,
    val maxAgentSteps: Int = 8,
    /** Optional SearXNG instance for the web_search tool, e.g. https://searx.be */
    val searxngUrl: String = "https://searx.be",
    val theme: String = "dark",   // system | light | dark
    val accent: String = "violet" // violet | blue | cyan | green | orange | pink
) {
    val configured: Boolean get() = apiKey.isNotBlank()
}

class SettingsRepository(context: Context) {
    private val gson = Gson()
    private val file = File(context.filesDir, "settings.json")

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        if (!file.exists()) return AppSettings()
        return runCatching { gson.fromJson(file.readText(), AppSettings::class.java) }
            .getOrNull() ?: AppSettings()
    }

    private fun save(s: AppSettings) {
        runCatching { file.writeText(gson.toJson(s)) }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        save(next)
        _settings.value = next
    }

    fun reset() {
        save(AppSettings())
        _settings.value = AppSettings()
    }
}
