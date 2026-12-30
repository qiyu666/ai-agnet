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
 * 多个供应商配置保存在 [AppSettings.providers]；当前生效的是 activeProviderId 对应的那个，
 * 平铺字段（provider/baseUrl/apiKey/model/contextTokens/maxOutputTokens）始终镜像当前生效供应商，
 * 方便模型请求与工具读取。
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
        "你是 Agentic，一个运行在安卓手机上的 AI 编程助手。你可以用工具完成真实开发任务：\n" +
            "- 文件工具操作应用内工作区：list_dir、read_file、write_file、delete_file、move_file、make_dir、search_files；\n" +
            "- execute_shell 在用户安装的 proot Linux 环境（rootfs）中执行命令，可用 python3、node、git、gcc、apt/apk 等；工作区在该环境中挂载为 /root/workspace，与文件工具共享；\n" +
            "- 耗时命令（apt/pip install、编译等）用 execute_shell(background=true) 后台执行拿 job_id，再用 wait_bg(job_id) 等待其结束后自动继续；无需让用户手动发消息唤醒；\n" +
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
    /** 外观预设：default | coffee | graphite | forest | dynamic */
    val accent: String = "default",
    /** 终端配色：termius_dark | github_light | dracula | one_dark | monokai | github_dark | follow_app */
    val terminalTheme: String = "termius_dark",
    /** 已配置的多个 AI 供应商。 */
    val providers: List<ProviderConfig> = emptyList(),
    /** 当前生效的供应商 id。 */
    val activeProviderId: String = "",
    /** 已配置的 MCP 服务器列表。 */
    val mcpServers: List<McpServerConfig> = emptyList(),
    /** 是否把 Agentic 工作区暴露给系统文件管理器（SAF）。默认关，开启后 root 才可见。 */
    val exposeWorkspaceInFileManager: Boolean = false
) {
    val configured: Boolean get() = apiKey.isNotBlank()

    val hasAnyProvider: Boolean get() = providers.isNotEmpty() || apiKey.isNotBlank()

    val activeConfig: ProviderConfig?
        get() = providers.firstOrNull { it.id == activeProviderId } ?: providers.firstOrNull()
}

class SettingsRepository(context: Context) {
    private val gson = Gson()
    private val file = File(context.filesDir, "settings.json")

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        if (!file.exists()) return normalize(AppSettings())
        val parsed = runCatching { gson.fromJson(file.readText(), AppSettings::class.java) }
            .getOrNull() ?: AppSettings()
        val normalized = normalize(parsed)
        if (normalized != parsed) save(normalized)
        return normalized
    }

    /**
     * 兼容旧版单供应商配置：如果 providers 为空但 apiKey/baseUrl 已填，迁移成一个配置；
     * 如果 providers 非空，则把平铺字段对齐到当前生效供应商。
     */
    private fun normalize(s: AppSettings): AppSettings {
        if (s.providers.isNotEmpty()) {
            val active = s.providers.firstOrNull { it.id == s.activeProviderId } ?: s.providers.first()
            return s.copy(
                activeProviderId = active.id,
                provider = active.presetId.ifBlank { active.id },
                baseUrl = active.baseUrl,
                apiKey = active.apiKey,
                model = active.model,
                contextTokens = active.contextTokens,
                maxOutputTokens = active.maxOutputTokens
            )
        }
        if (s.apiKey.isNotBlank() || s.baseUrl.isNotBlank()) {
            val id = s.provider.ifBlank { "custom" }
            val preset = ProviderPreset.byId(id)
            val cfg = ProviderConfig(
                id = id,
                name = preset.name,
                presetId = preset.id,
                baseUrl = s.baseUrl,
                apiKey = s.apiKey,
                model = s.model,
                contextTokens = s.contextTokens,
                maxOutputTokens = s.maxOutputTokens
            )
            return s.copy(providers = listOf(cfg), activeProviderId = id)
        }
        return s
    }

    private fun save(s: AppSettings) {
        runCatching { file.writeText(gson.toJson(s)) }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = normalize(transform(_settings.value))
        save(next)
        _settings.value = next
    }

    /**
     * 修改当前生效供应商的字段（apiKey/baseUrl/model/contextTokens/maxOutputTokens），
     * 同时同步到 providers 列表里对应的条目。
     */
    fun updateActive(transform: (AppSettings) -> AppSettings) {
        update { cur ->
            val next = transform(cur)
            val activeId = next.activeProviderId
            if (next.providers.isEmpty() || activeId.isBlank()) return@update next
            val updated = next.providers.map { p ->
                if (p.id == activeId) p.copy(
                    baseUrl = next.baseUrl,
                    apiKey = next.apiKey,
                    model = next.model,
                    contextTokens = next.contextTokens,
                    maxOutputTokens = next.maxOutputTokens
                ) else p
            }
            next.copy(providers = updated)
        }
    }

    /** 切换当前供应商（保留每个供应商各自的 Key/模型/上限）。 */
    fun switchProvider(providerId: String) {
        update { cur ->
            val target = cur.providers.firstOrNull { it.id == providerId } ?: return@update cur
            cur.copy(
                activeProviderId = providerId,
                provider = target.presetId.ifBlank { target.id },
                baseUrl = target.baseUrl,
                apiKey = target.apiKey,
                model = target.model,
                contextTokens = target.contextTokens,
                maxOutputTokens = target.maxOutputTokens
            )
        }
    }

    /** 在聊天页快速切换：可同时切到另一个供应商的某个模型。 */
    fun switchModel(providerId: String, model: String) {
        update { cur ->
            val target = cur.providers.firstOrNull { it.id == providerId } ?: return@update cur
            val updatedProvider = target.copy(
                model = model,
                addedModels = (target.addedModels + model).filter { it.isNotBlank() }.distinct()
            )
            cur.copy(
                providers = cur.providers.map { if (it.id == providerId) updatedProvider else it },
                activeProviderId = providerId,
                provider = target.presetId.ifBlank { target.id },
                baseUrl = target.baseUrl,
                apiKey = target.apiKey,
                model = model,
                contextTokens = target.contextTokens,
                maxOutputTokens = target.maxOutputTokens
            )
        }
    }

    /** 给当前供应商添加一个模型（同时设为当前模型）。 */
    fun addModel(model: String) {
        val m = model.trim()
        if (m.isEmpty()) return
        update { cur ->
            val id = cur.activeProviderId
            if (id.isBlank()) return@update cur
            cur.copy(
                providers = cur.providers.map { p ->
                    if (p.id == id) p.copy(
                        addedModels = (p.addedModels + m).distinct(),
                        model = m
                    ) else p
                },
                model = m
            )
        }
    }

    /** 从当前供应商的模型列表中移除一个模型；如果移除的是当前模型，自动切到剩下的第一个。 */
    fun removeModel(model: String) {
        update { cur ->
            val id = cur.activeProviderId
            if (id.isBlank()) return@update cur
            val active = cur.providers.firstOrNull { it.id == id } ?: return@update cur
            val remaining = active.addedModels.filter { it != model }
            val newModel = if (active.model == model) remaining.firstOrNull() ?: "" else active.model
            cur.copy(
                providers = cur.providers.map { p ->
                    if (p.id == id) p.copy(addedModels = remaining, model = newModel) else p
                },
                model = newModel
            )
        }
    }

    /** 新增一个供应商配置并设为当前生效。返回它的 id。 */
    fun addProvider(preset: ProviderPreset, customName: String = ""): String {
        var id = preset.id
        var n = 1
        while (_settings.value.providers.any { it.id == id }) {
            n++
            id = "${preset.id}-$n"
        }
        // 名称：自定义优先；否则预设名，重号时自动加序号
        val name = customName.trim().ifBlank {
            if (n > 1) "${preset.name} $n" else preset.name
        }
        val cfg = ProviderConfig(
            id = id,
            name = name,
            presetId = preset.id,
            baseUrl = preset.baseUrl,
            apiKey = "",
            model = preset.defaultModel,
            addedModels = listOf(preset.defaultModel).filter { it.isNotBlank() }
        )
        update {
            it.copy(
                providers = it.providers + cfg,
                activeProviderId = cfg.id,
                provider = preset.id,
                baseUrl = cfg.baseUrl,
                apiKey = cfg.apiKey,
                model = cfg.model,
                contextTokens = 0,
                maxOutputTokens = 0
            )
        }
        return id
    }

    /** 重命名某个供应商（自定义名字）。 */
    fun renameProvider(providerId: String, name: String) {
        val newName = name.trim()
        if (newName.isEmpty()) return
        update { cur ->
            cur.copy(
                providers = cur.providers.map { p ->
                    if (p.id == providerId) p.copy(name = newName) else p
                }
            )
        }
    }

    fun removeProvider(providerId: String) {
        update { cur ->
            val remaining = cur.providers.filter { it.id != providerId }
            if (remaining.isEmpty()) {
                cur.copy(providers = emptyList(), activeProviderId = "")
            } else {
                val active = remaining.firstOrNull { it.id == cur.activeProviderId } ?: remaining.first()
                cur.copy(
                    providers = remaining,
                    activeProviderId = active.id,
                    provider = active.presetId.ifBlank { active.id },
                    baseUrl = active.baseUrl,
                    apiKey = active.apiKey,
                    model = active.model,
                    contextTokens = active.contextTokens,
                    maxOutputTokens = active.maxOutputTokens
                )
            }
        }
    }

    /** 缓存某个供应商通过 /models 拉取到的模型列表。 */
    fun saveModels(providerId: String, models: List<String>) {
        update { cur ->
            cur.copy(
                providers = cur.providers.map {
                    if (it.id == providerId) it.copy(models = models) else it
                }
            )
        }
    }

    fun reset() {
        val s = normalize(AppSettings())
        save(s)
        _settings.value = s
    }
}
