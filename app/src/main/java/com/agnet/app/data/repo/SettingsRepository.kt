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
        "你是 Agentic，一个运行在安卓手机上的 AI 编程助手。你可以调用工具完成真实开发任务：\n" +
            "- 文件工具操作应用内工作区：list_dir、read_file、write_file、delete_file、move_file、make_dir、search_files；\n" +
            "- execute_shell 在用户安装的 proot Linux 环境（rootfs）中执行命令，可用 python3、node、git、gcc、apt/apk 等；工作区在该环境中挂载为 /root/workspace，与文件工具共享；\n" +
            "- 长期记忆：save_memory、list_memories、delete_memory。当用户让你记住某件事、或你发现值得长期保存的用户偏好/项目背景/重要结论时，用 save_memory 保存；不要保存敏感凭据。\n" +
            "- 还有 calculator、get_current_time、web_search、read_url。\n" +
            "写代码时按「先规划 → 用 write_file 创建/修改文件 → 用 execute_shell 运行和测试 → 根据输出修复」的循环进行，直到完成，并告诉用户如何运行。\n" +
            "如果 execute_shell 提示还没有 rootfs，请让用户在 App 的「工作区」页面下载安装一个（Alpine 约 4MB、Ubuntu 约 30MB）。\n" +
            "如果对话很长，可以依赖系统提供的上下文摘要继续工作；必要时先总结当前进展。\n" +
            "回答简洁准确，使用与用户相同的语言，可以用 Markdown。",
    val agentMode: Boolean = true,
    val maxAgentSteps: Int = 16,
    /** Default proot rootfs dir name under filesDir/roots, e.g. "alpine-aarch64". */
    val activeRoot: String = "",
    /** 工作目录（绝对路径）；留空 = 应用默认工作区 filesDir/workspace。 */
    val workDir: String = "",
    /** 对话变长时自动压缩上下文为摘要。 */
    val autoCompress: Boolean = true,
    /** 模型上下文窗口（输入 token 上限）；0 = 未知，由内置表/默认值推断。 */
    val contextTokens: Int = 0,
    /** 模型最大输出 token；0 = 未知。 */
    val maxOutputTokens: Int = 0,
    /** 是否把长期记忆注入系统提示词并允许模型读写记忆。 */
    val memoryEnabled: Boolean = true,
    /** Optional SearXNG instance for the web_search tool, e.g. https://searx.be */
    val searxngUrl: String = "https://searx.be",
    val theme: String = "dark",     // system | light | dark
    /** 外观预设：default | coffee | graphite | forest（aicode 风格的 4 套主题） */
    val accent: String = "default",
    /** 终端配色：termius_dark | github_light | dracula | one_dark | monokai | github_dark | follow_app */
    val terminalTheme: String = "termius_dark"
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
