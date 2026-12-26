package com.example.agnet.viewmodel

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agnet.agent.Agent
import com.example.agnet.agent.AgentEvent
import com.example.agnet.data.AgentMode
import com.example.agnet.data.ChatMessage
import com.example.agnet.data.PrefStore
import com.example.agnet.data.Role
import com.example.agnet.data.SessionLog
import com.example.agnet.data.TokenCounter
import com.example.agnet.data.UserSettings
import com.example.agnet.llm.OpenAiClient
import com.example.agnet.llm.OpenAiModel
import com.example.agnet.llm.OpenAiModelInfo
import com.example.agnet.tools.InstalledRoot
import com.example.agnet.tools.RootfsManager
import com.example.agnet.tools.ShellExecutor
import com.example.agnet.tools.ShellResult
import com.example.agnet.tools.ToolContext
import com.example.agnet.tools.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Single source of truth for the chat session, settings, live tool events and token stats. */
class AgentViewModel(app: Application) : AndroidViewModel(app) {

    private val prefStore = PrefStore(app)
    val sessionLog = SessionLog(File(app.filesDir, "log"))
    private val registry = ToolRegistry()
    private val llmClient = OpenAiClient()
    private val agent = Agent(llmClient, registry)
    private val rootfs = RootfsManager(app)

    var settings by mutableStateOf(prefStore.settings)
        private set

    init {
        // Point proot at an already-installed root without touching the network / heavy I/O on the
        // main thread. Any failure is swallowed so startup can never crash.
        runCatching {
            val s = prefStore.settings
            val active = rootfs.listInstalled().firstOrNull { it.name == s.activeRoot }
                ?: rootfs.listInstalled().firstOrNull()
            if (active != null && s.prootRootfs.isBlank()) {
                settings = s.copy(prootRootfs = active.path, activeRoot = active.name)
                prefStore.settings = settings
                prefStore.save()
            }
        }
        // Extract the bundled Alpine rootfs in the background so first launch is smooth and safe.
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) { rootfs.ensureBundledAlpine() }
                installedRoots = rootfs.listInstalled()
                if (r != null && settings.prootRootfs.isBlank()) {
                    updateSettings(settings.copy(prootRootfs = r.path, activeRoot = r.name))
                }
            } catch (_: Throwable) {
                // never let rootfs setup take the app down
            }
        }
    }

    /** UI transcript (user / assistant / tool / notes). */
    val messages: SnapshotStateList<UiMessage> = mutableStateListOf()

    /** Protocol-level conversation fed to the LLM. */
    val history: MutableList<ChatMessage> = mutableListOf()

    var running by mutableStateOf(false)
        private set
    var streamingText by mutableStateOf("")
        private set
    var status by mutableStateOf("就绪")
        private set
    var errorBanner by mutableStateOf<String?>(null)
        private set

    var totalPromptTokens by mutableStateOf(0)
        private set
    var totalCompletionTokens by mutableStateOf(0)
        private set
    var llmCalls by mutableStateOf(0)
        private set
    val toolCallCounts = mutableStateMapOf<String, Int>()

    /** Model ids fetched from the provider, plus capability info for the current model. */
    val modelOptions = mutableStateListOf<OpenAiModel>()
    var fetchingModels by mutableStateOf(false)
        private set
    var modelInfoLine by mutableStateOf<String?>(null)
        private set

    /** Rootfs state: installed list, in-progress download progress and status text. */
    var installedRoots by mutableStateOf<List<InstalledRoot>>(emptyList())
        private set
    var rootfsBusy by mutableStateOf(false)
        private set
    var rootfsProgress by mutableStateOf(0L to 0L)
        private set
    var rootfsMsg by mutableStateOf<String?>(null)
        private set

    /** Current execution mode (AUTO / PLAN). PLAN intercepts all mutating tools. */
    var agentMode by mutableStateOf(
        runCatching { AgentMode.valueOf(settings.agentMode) }.getOrDefault(AgentMode.AUTO)
    )
        private set

    private var job: Job? = null

    /** Effective working directory: configured path, else app-specific external dir. */
    val workDir: String
        get() = settings.workDir.ifBlank {
            getApplication<Application>().getExternalFilesDir(null)?.absolutePath
                ?: getApplication<Application>().filesDir.absolutePath
        }

    private fun toolCtx() = ToolContext(settings, getApplication(), readOnly = agentMode == AgentMode.PLAN)

    /** Switch between AUTO (full) and PLAN (read-only) modes; persists the choice. */
    fun setMode(mode: AgentMode) {
        agentMode = mode
        val s = settings
        if (s.agentMode != mode.name) updateSettings(s.copy(agentMode = mode.name))
    }

    fun updateSettings(new: UserSettings) {
        settings = new
        prefStore.settings = new
        prefStore.save()
    }

    fun send(text: String) {
        if (running || text.isBlank()) return
        errorBanner = null
        messages.add(UiMessage.User(text))
        history.add(ChatMessage(Role.USER, text))
        running = true
        streamingText = ""
        status = "思考中…"

        job = viewModelScope.launch {
            try {
                agent.run(
                    history = history,
                    config = settings.llm,
                    ctx = toolCtx(),
                    onEvent = ::handleEvent,
                    onUsage = { prompt, completion ->
                        totalPromptTokens += prompt
                        totalCompletionTokens += completion
                        llmCalls += 1
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                messages.add(UiMessage.Note("已停止生成"))
                throw e
            } finally {
                running = false
                streamingText = ""
                status = "就绪"
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun clearConversation() {
        if (running) return
        messages.clear()
        history.clear()
        streamingText = ""
        totalPromptTokens = 0
        totalCompletionTokens = 0
        llmCalls = 0
        toolCallCounts.clear()
        status = "就绪"
    }

    /** Start a brand-new conversation (keeps settings, resets history and stats). */
    fun newSession() {
        clearConversation()
        modelInfoLine = null
        sessionLog.log("SESSION", "new conversation started")
    }

    /** The rootfs directory the active proot root currently points to (blank if none installed). */
    val activeRootPath: String
        get() = settings.prootRootfs.ifBlank {
            rootfs.rootPath(settings.activeRoot).absolutePath
        }

    /** Pull the provider's model list into [modelOptions]. */
    fun fetchModels() {
        if (fetchingModels) return
        fetchingModels = true
        modelInfoLine = null
        viewModelScope.launch {
            val cfg = settings.llm
            val models = runCatching { llmClient.listModels(cfg) }.getOrDefault(emptyList())
            modelOptions.clear()
            modelOptions.addAll(models)
            if (models.isEmpty() && cfg.apiKey.isBlank()) {
                rootfsMsg = null
                status = "未设置 API Key，无法拉取模型列表"
            } else {
                status = "已拉取 ${models.size} 个模型"
            }
            fetchingModels = false
        }
    }

    /** Fetch context / max-output for the currently configured model and auto-fill max_tokens. */
    fun fetchModelInfo() {
        viewModelScope.launch {
            status = "查询模型信息…"
            val info = runCatching { llmClient.getModelInfo(settings.llm, settings.llm.model) }.getOrNull()
            if (info == null) {
                modelInfoLine = "未能获取模型信息（该 API 可能不支持 /models/{id}）"
            } else {
                val ctx = info.contextLength
                val out = info.maxOutput
                modelInfoLine = "上下文 " + (ctx?.toString() ?: "未知") +
                    " · 最大输出 " + (out?.toString() ?: "未知")
                // Auto-fill max_tokens from the provider's max output when it's set.
                val newMax = out?.takeIf { it > 0 } ?: settings.llm.maxTokens
                if (newMax != settings.llm.maxTokens) {
                    updateSettings(settings.copy(
                        llm = settings.llm.copy(maxTokens = newMax, contextLength = ctx ?: 0, maxOutput = out ?: 0)
                    ))
                }
            }
            status = "就绪"
        }
    }

    /** Download a distro rootfs, extract it, refresh the list and report result in [rootfsMsg]. */
    fun downloadRoot(distro: String, mirror: String, customUrl: String, target: String) {
        if (rootfsBusy) return
        rootfsBusy = true
        rootfsProgress = 0L to 0L
        rootfsMsg = "开始下载 $distro …"
        viewModelScope.launch {
            val r = rootfs.download(distro, mirror, customUrl, target) { done, total ->
                rootfsProgress = done to total
            }
            rootfsBusy = false
            r.fold(
                onSuccess = { root ->
                    installedRoots = rootfs.listInstalled()
                    rootfsMsg = "已安装 ${root.name} (${root.distro})"
                    activateRoot(root.name)
                },
                onFailure = { e ->
                    rootfsMsg = "下载失败: ${e.message ?: e}"
                }
            )
        }
    }

    /** Mark a root as the active proot root and persist it. */
    fun activateRoot(name: String) {
        val path = rootfs.rootPath(name).absolutePath
        updateSettings(settings.copy(activeRoot = name, prootRootfs = path))
        rootfsMsg = "已设为默认: $name"
    }

    fun deleteRoot(name: String) {
        if (settings.activeRoot == name) return
        if (rootfs.delete(name)) {
            installedRoots = rootfs.listInstalled()
            rootfsMsg = "已删除 $name"
        } else {
            rootfsMsg = "删除失败 $name"
        }
    }

    private fun handleEvent(e: AgentEvent) {
        when (e) {
            is AgentEvent.Delta -> streamingText += e.text
            is AgentEvent.ToolStart -> {
                streamingText = ""
                messages.add(UiMessage.Tool(e.call, null))
                status = "调用工具 ${e.call.name}…"
                toolCallCounts[e.call.name] = (toolCallCounts[e.call.name] ?: 0) + 1
                sessionLog.log("TOOL", "${e.call.name} ${e.call.arguments}")
            }
            is AgentEvent.ToolEnd -> {
                val idx = messages.indexOfLast { it is UiMessage.Tool && it.call.id == e.call.id }
                if (idx >= 0) messages[idx] = UiMessage.Tool(e.call, e.result)
                status = "工具 ${e.call.name} 完成"
                sessionLog.log(
                    "TOOL_END",
                    "${e.call.name} err=${e.result.isError} ${e.result.content.take(200)}"
                )
            }
            is AgentEvent.Note -> status = e.message
            is AgentEvent.Error -> {
                errorBanner = e.message
                messages.add(UiMessage.Note("⚠ " + e.message))
                sessionLog.log("ERROR", e.message)
            }
            is AgentEvent.Done -> {
                streamingText = ""
                messages.add(UiMessage.Assistant(e.content))
                sessionLog.log("DONE", e.content.take(300))
            }
        }
    }

    /** Run one terminal command from the terminal screen (optionally inside proot). */
    suspend fun runShell(command: String, timeoutSec: Int = 120, useProot: Boolean = false): ShellResult =
        ShellExecutor.run(
            command = command,
            shell = settings.shellBin,
            cwd = File(workDir),
            timeoutSec = timeoutSec,
            prootRootfs = if (useProot) settings.prootRootfs else "",
            prootBinary = settings.prootBinary
        )

    fun currentTokenEstimate(): Int = TokenCounter.estimate(history)
}
