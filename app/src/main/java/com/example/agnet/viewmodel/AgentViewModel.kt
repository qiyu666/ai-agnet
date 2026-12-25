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
import com.example.agnet.data.ChatMessage
import com.example.agnet.data.PrefStore
import com.example.agnet.data.Role
import com.example.agnet.data.SessionLog
import com.example.agnet.data.TokenCounter
import com.example.agnet.data.UserSettings
import com.example.agnet.llm.OpenAiClient
import com.example.agnet.tools.ShellExecutor
import com.example.agnet.tools.ShellResult
import com.example.agnet.tools.ToolContext
import com.example.agnet.tools.ToolRegistry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/** Single source of truth for the chat session, settings, live tool events and token stats. */
class AgentViewModel(app: Application) : AndroidViewModel(app) {

    private val prefStore = PrefStore(app)
    val sessionLog = SessionLog(File(app.filesDir, "log"))
    private val registry = ToolRegistry()
    private val llmClient = OpenAiClient()
    private val agent = Agent(llmClient, registry)

    var settings by mutableStateOf(prefStore.settings)
        private set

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

    private var job: Job? = null

    /** Effective working directory: configured path, else app-specific external dir. */
    val workDir: String
        get() = settings.workDir.ifBlank {
            getApplication<Application>().getExternalFilesDir(null)?.absolutePath
                ?: getApplication<Application>().filesDir.absolutePath
        }

    private fun toolCtx() = ToolContext(settings, getApplication())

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
