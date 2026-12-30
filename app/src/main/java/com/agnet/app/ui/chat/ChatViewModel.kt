package com.agnet.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agnet.app.App
import com.agnet.app.api.ApiMsg
import com.agnet.app.api.Fn
import com.agnet.app.api.ModelLimits
import com.agnet.app.api.StreamEvent
import com.agnet.app.api.ToolCall
import com.agnet.app.data.MessageEntity
import com.agnet.app.data.repo.AppSettings
import com.agnet.app.data.repo.ExtraJson
import com.agnet.app.data.repo.TcJson
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val DEFAULT_TITLE = "新对话"

data class LiveTool(
    val name: String,
    val running: Boolean = true
)

data class ChatUiState(
    val title: String = DEFAULT_TITLE,
    val messages: List<MessageEntity> = emptyList(),
    val input: String = "",
    val isStreaming: Boolean = false,
    val streamText: String = "",
    val streamReasoning: String = "",
    /** 429 限流自动重试提示（重试中显示，出内容后清除）。 */
    val streamNotice: String = "",
    val liveTools: List<LiveTool> = emptyList(),
    val error: String? = null,
    /** 正在压缩上下文（调用模型生成摘要）。 */
    val isCompressing: Boolean = false,
    /** 当前会话是否已有生效的摘要。 */
    val summaryActive: Boolean = false,
    val summary: String = "",
    val summaryUntilId: Long = 0L,
    /** 估算的已用 token 与模型上下文窗口。 */
    val usedTokens: Int = 0,
    val budgetTokens: Int = 0,
    val modeLabel: String = "Agent 模式"
)

data class ToolNameExtra(val name: String = "")

class ChatViewModel(private val app: App, private val convId: String) : ViewModel() {
    private val gson = Gson()

    /**
     * tool call 的 arguments 必须是合法 JSON，否则 OpenAI 兼容 API 报 400
     * （"tool call arguments must be valid JSON"）。空串或残缺 JSON 一律兜底成 {}，
     * 这样即使历史里存了脏数据（流被截断的半成品），也不会把整轮卡死。
     */
    private fun safeToolArgs(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty()) return "{}"
        // 只有能解析成非空 JSON 对象才保留；残缺 / null / 非对象 一律兜底成 {}
        val parsed = runCatching { gson.fromJson(s, JsonObject::class.java) }.getOrNull()
        return if (parsed != null) s else "{}"
    }
    private val client = app.llm()
    private val tools = app.tools()
    private val _ui = MutableStateFlow(ChatUiState())
    val ui: StateFlow<ChatUiState> = _ui.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch {
            app.chatRepo.observeTitle(convId).collect { t ->
                _ui.update { it.copy(title = t ?: DEFAULT_TITLE) }
            }
        }
        viewModelScope.launch {
            app.chatRepo.observeMessages(convId).collect { list ->
                _ui.update { it.copy(messages = list) }
                refreshStats()
            }
        }
        viewModelScope.launch {
            app.chatRepo.observeConversation(convId).collect { c ->
                _ui.update {
                    it.copy(
                        summaryActive = !c?.summary.isNullOrBlank(),
                        summary = c?.summary ?: "",
                        summaryUntilId = c?.summaryUntilId ?: 0L
                    )
                }
                refreshStats()
            }
        }
        viewModelScope.launch {
            app.settings.settings.collect { refreshStats() }
        }
    }

    fun setInput(value: String) = _ui.update { it.copy(input = value) }

    fun appendInput(value: String) = _ui.update { it.copy(input = it.input + value) }

    fun clearError() = _ui.update { it.copy(error = null) }

    fun send(raw: String? = null) {
        val text = (raw ?: _ui.value.input).trim()
        if (text.isEmpty() || _ui.value.isStreaming) return
        if (app.settings.settings.value.apiKey.isBlank()) {
            _ui.update { it.copy(error = "还没有配置 API Key，请到设置里填写模型服务。") }
            return
        }
        _ui.update { it.copy(input = "", error = null) }
        startJob {
            app.chatRepo.append(
                convId,
                MessageEntity(
                    conversationId = convId,
                    role = "user",
                    content = text,
                    extra = "{}",
                    createdAt = System.currentTimeMillis()
                )
            )
            if (_ui.value.title == DEFAULT_TITLE) {
                app.chatRepo.renameConversation(convId, titleFrom(text))
            }
            runAgentLoop()
        }
    }

    fun regenerate() {
        if (_ui.value.isStreaming) return
        startJob {
            val last = app.chatRepo.lastUser(convId)
            if (last == null) {
                _ui.update { it.copy(error = "没有可以重新生成的用户消息") }
                return@startJob
            }
            app.chatRepo.wipeAfterLastUser(convId)
            runAgentLoop()
        }
    }

    /** 手动压缩上下文：把较早的消息交给模型生成摘要。 */
    fun compressContext() {
        if (_ui.value.isStreaming || _ui.value.isCompressing) return
        startJob {
            maybeCompress(force = true)
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _ui.update {
            it.copy(
                isStreaming = false,
                streamText = "",
                streamReasoning = "",
                liveTools = emptyList(),
                isCompressing = false
            )
        }
    }

    fun deleteMessage(id: Long) {
        if (_ui.value.isStreaming) {
            _ui.update { it.copy(error = "正在生成，请先停止再删除") }
            return
        }
        viewModelScope.launch {
            app.chatRepo.deleteMessageCascade(convId, id)
        }
    }

    // ------------------------------------------------------------ stats / compression

    private fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        var cjk = 0
        var other = 0
        for (ch in text) {
            if (ch.code >= 0x2E80) cjk++ else other++
        }
        return (cjk * 1.0 + other / 3.5).toInt().coerceAtLeast(1)
    }

    private fun refreshStats() {
        val s = app.settings.settings.value
        val cur = _ui.value
        val context = ModelLimits.guessContext(s.model, s.contextTokens)
        val active = cur.messages.filter { it.id > cur.summaryUntilId }
        val used = estimateTokens(s.systemPrompt) + estimateTokens(cur.summary) +
            active.sumOf { estimateTokens(it.content) + 24 }
        _ui.update {
            it.copy(
                usedTokens = used,
                budgetTokens = context,
                modeLabel = if (s.agentMode) "Agent 模式" else "标准模式"
            )
        }
    }

    /**
     * 把较早的消息压缩成摘要并写入会话。返回 true 表示确实压缩了。
     * [force] 为 true 时忽略阈值直接压缩（手动触发）。
     */
    private suspend fun maybeCompress(force: Boolean): Boolean {
        val s = app.settings.settings.value
        val conv = app.chatRepo.conversation(convId) ?: return false
        val all = app.chatRepo.history(convId).filter { it.id > conv.summaryUntilId }
        val keep = if (force) 4 else 6
        if (all.size <= keep) {
            if (force) _ui.update { it.copy(error = "消息太少，暂不需要压缩") }
            return false
        }
        val context = ModelLimits.guessContext(s.model, s.contextTokens)
        val reserve = ModelLimits.effectiveMaxOutput(s.maxOutputTokens, s.maxTokens, s.model).coerceAtMost(16000)
        val threshold = ((context - reserve) * 0.72f).toInt().coerceAtLeast(2000)
        val used = estimateTokens(s.systemPrompt) + estimateTokens(conv.summary) +
            all.sumOf { estimateTokens(it.content) + 24 }
        if (!force && used < threshold) return false

        val toCompress = all.dropLast(keep)
        val transcript = buildString {
            toCompress.forEach { m ->
                val role = when (m.role) {
                    "user" -> "用户"
                    "assistant" -> "助手"
                    else -> "工具"
                }
                append("[$role] ")
                    .append(m.content.replace(Regex("\\s+"), " ").take(1500))
                    .append('\n')
            }
        }
        val prompt = buildString {
            append("请把下面的对话压缩成一段简洁、信息完整的中文摘要，用于后续对话继续工作。\n")
            append("必须保留：用户的明确要求与目标、已经确认的方案、关键事实与数据、关键文件路径/命令/代码位置、已完成与未完成的步骤。\n")
            append("不要编造未出现的信息，不要输出多余解释，只输出摘要正文（不超过 400 字）。\n\n")
            if (conv.summary.isNotBlank()) {
                append("【已有摘要（请合并）】\n").append(conv.summary).append("\n\n")
            }
            append("【需要压缩的对话】\n").append(transcript)
        }
        _ui.update { it.copy(isCompressing = true, error = null) }
        return try {
            val summary = withContext(Dispatchers.IO) {
                client.complete(
                    s,
                    listOf(
                        ApiMsg(role = "system", content = "你是对话压缩器，只输出摘要正文。"),
                        ApiMsg(role = "user", content = prompt)
                    ),
                    2048
                )
            }
            val text = summary.trim().ifBlank { "（摘要为空，历史消息已被省略）" }
            app.chatRepo.setSummary(convId, text, toCompress.last().id)
            _ui.update { it.copy(isCompressing = false) }
            refreshStats()
            true
        } catch (e: CancellationException) {
            _ui.update { it.copy(isCompressing = false) }
            throw e
        } catch (e: Exception) {
            _ui.update {
                it.copy(
                    isCompressing = false,
                    error = "上下文压缩失败：${e.message ?: e.javaClass.simpleName}"
                )
            }
            false
        }
    }

    private suspend fun buildSystemPrompt(s: AppSettings): String {
        val sb = StringBuilder(s.systemPrompt)
        if (s.agentMode && s.memoryEnabled) {
            val memories = app.memoryRepo.all()
            if (memories.isNotEmpty()) {
                sb.append("\n\n【长期记忆】以下是你之前记住的信息，请作为背景参考：\n")
                var budget = 3000
                for (m in memories) {
                    val line = "- ${m.content}\n"
                    if (line.length > budget) {
                        sb.append("- …（其余记忆省略）\n")
                        break
                    }
                    sb.append(line)
                    budget -= line.length
                }
            }
        }
        return sb.toString()
    }

    private fun startJob(block: suspend () -> Unit) {
        job?.cancel()
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        isStreaming = false,
                        isCompressing = false,
                        streamText = "",
                        streamReasoning = "",
                        liveTools = emptyList(),
                        error = e.message ?: "出错了：${e.javaClass.simpleName}"
                    )
                }
            }
        }
    }

    private suspend fun runAgentLoop() {
        val s = app.settings.settings.value
        val useTools = s.agentMode && tools.list().isNotEmpty()
        // 无硬性步数上限：由上下文窗口（auto-compress）和用户手动停止自然兜底
        val maxSteps = Int.MAX_VALUE
        var gotFinalAnswer = false
        val maxOut = ModelLimits.effectiveMaxOutput(s.maxOutputTokens, s.maxTokens, s.model)
        val requestSettings = s.copy(maxTokens = maxOut)

        for (step in 1..maxSteps) {
            if (s.autoCompress) maybeCompress(force = false)

            val conv = app.chatRepo.conversation(convId)
            val summary = conv?.summary.orEmpty()
            val untilId = conv?.summaryUntilId ?: 0L
            val sysPrompt = buildSystemPrompt(s)
            val history = app.chatRepo.history(convId).filter { it.id > untilId }
            val apiMessages = buildList {
                if (sysPrompt.isNotBlank()) add(ApiMsg(role = "system", content = sysPrompt))
                if (summary.isNotBlank()) {
                    add(ApiMsg(role = "system", content = "【更早对话的摘要】\n$summary"))
                }
                history.forEach { m ->
                    when (m.role) {
                        "user" -> add(ApiMsg(role = "user", content = m.content))
                        "assistant" -> {
                            val extra = parseExtra(m.extra)
                            val calls = extra?.toolCalls.orEmpty().map { tc ->
                                ToolCall(
                                    id = tc.id,
                                    function = Fn(tc.name, safeToolArgs(tc.args))
                                )
                            }
                            add(
                                ApiMsg(
                                    role = "assistant",
                                    content = m.content.ifBlank { null },
                                    toolCalls = calls.ifEmpty { null }
                                )
                            )
                        }
                        "tool" -> add(
                            ApiMsg(
                                role = "tool",
                                content = m.content,
                                toolCallId = m.toolCallId.ifBlank { null },
                                name = toolNameOf(m.extra)
                            )
                        )
                    }
                }
            }

            _ui.update {
                it.copy(
                    isStreaming = true,
                    streamText = "",
                    streamReasoning = "",
                    streamNotice = "",
                    liveTools = emptyList(),
                    error = null
                )
            }

            val content = StringBuilder()
            val reasoning = StringBuilder()
            val acc = sortedMapOf<Int, ToolAcc>()
            var finishReason: String? = null

            try {
                client.chatStream(requestSettings, apiMessages, if (useTools) tools.list() else null).collect { ev ->
                    when (ev) {
                        is StreamEvent.Text -> {
                            content.append(ev.text)
                            _ui.update { it.copy(streamText = content.toString(), streamNotice = "") }
                        }
                        is StreamEvent.Reasoning -> {
                            reasoning.append(ev.text)
                            _ui.update { it.copy(streamReasoning = reasoning.toString(), streamNotice = "") }
                        }
                        is StreamEvent.ToolDelta -> {
                            val a = acc.getOrPut(ev.index) { ToolAcc() }
                            if (!ev.id.isNullOrBlank()) a.id = ev.id
                            if (!ev.name.isNullOrBlank()) {
                                if (a.name.isBlank()) a.name = ev.name
                                else if (!a.name.endsWith(ev.name)) a.name += ev.name
                            }
                            if (!ev.argsChunk.isNullOrEmpty()) a.args.append(ev.argsChunk)
                            _ui.update {
                                it.copy(
                                    liveTools = acc.values.map { t ->
                                        LiveTool(t.name.ifBlank { "工具" }, true)
                                    }
                                )
                            }
                        }
                        is StreamEvent.Done -> finishReason = ev.finishReason
                        is StreamEvent.RetryNotice -> {
                            _ui.update {
                                it.copy(
                                    streamNotice = "触发限流（429），第 ${ev.attempt}/${ev.maxAttempts} 次自动重试，${ev.waitSec}s 后继续…"
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                // User stopped mid-stream: keep whatever was generated.
                val calls = acc.values.filter { it.name.isNotBlank() }.map { t ->
                    TcJson(t.id.ifBlank { newCallId() }, t.name, safeToolArgs(t.args.toString()))
                }
                withContext(NonCancellable) {
                    persistAssistant(content.toString(), reasoning.toString(), calls, stopped = true)
                }
                throw e
            }

            val calls = acc.values.filter { it.name.isNotBlank() }.map { t ->
                TcJson(t.id.ifBlank { newCallId() }, t.name, safeToolArgs(t.args.toString()))
            }
            persistAssistant(content.toString(), reasoning.toString(), calls, stopped = false)

            if (calls.isEmpty()) {
                gotFinalAnswer = true
                break
            }

            // Execute tools sequentially and append results for the next model round.
            for ((idx, call) in calls.withIndex()) {
                _ui.update {
                    it.copy(liveTools = calls.mapIndexed { i, c -> LiveTool(c.name, i == idx) })
                }
                val result = withContext(Dispatchers.IO) { tools.execute(call.name, call.args) }
                app.chatRepo.append(
                    convId,
                    MessageEntity(
                        conversationId = convId,
                        role = "tool",
                        content = result,
                        extra = gson.toJson(ToolNameExtra(call.name)),
                        toolCallId = call.id,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
            _ui.update {
                it.copy(
                    streamText = "",
                    streamReasoning = "",
                    liveTools = calls.map { LiveTool(it.name, false) }
                )
            }
        }

        _ui.update {
            it.copy(
                isStreaming = false,
                    streamText = "",
                    streamReasoning = "",
                    streamNotice = "",
                    liveTools = emptyList(),
                error = null // 无步数上限，由上下文窗口自然兜底
            )
        }
    }

    private suspend fun persistAssistant(
        content: String,
        reasoning: String,
        calls: List<TcJson>,
        stopped: Boolean
    ) {
        if (content.isEmpty() && calls.isEmpty() && reasoning.isEmpty()) return
        val extra = gson.toJson(
            ExtraJson(
                reasoning = reasoning.ifBlank { null },
                toolCalls = calls.ifEmpty { null },
                stopped = stopped
            )
        )
        app.chatRepo.append(
            convId,
            MessageEntity(
                conversationId = convId,
                role = "assistant",
                content = content,
                extra = extra,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    private fun parseExtra(json: String): ExtraJson? =
        runCatching { gson.fromJson(json, ExtraJson::class.java) }.getOrNull()

    private fun toolNameOf(json: String): String? =
        runCatching { gson.fromJson(json, ToolNameExtra::class.java)?.name }.getOrNull()

    private fun titleFrom(text: String): String =
        text.replace(Regex("\\s+"), " ").trim().take(24).ifBlank { DEFAULT_TITLE }

    private fun newCallId(): String =
        "call_" + UUID.randomUUID().toString().replace("-", "").take(12)

    private class ToolAcc {
        var id: String = ""
        var name: String = ""
        val args = StringBuilder()
    }
}
