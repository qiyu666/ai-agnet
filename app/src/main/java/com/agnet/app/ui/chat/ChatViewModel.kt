package com.agnet.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agnet.app.App
import com.agnet.app.api.ApiMsg
import com.agnet.app.api.Fn
import com.agnet.app.api.StreamEvent
import com.agnet.app.api.ToolCall
import com.agnet.app.data.MessageEntity
import com.agnet.app.data.repo.ExtraJson
import com.agnet.app.data.repo.TcJson
import com.google.gson.Gson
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
    val liveTools: List<LiveTool> = emptyList(),
    val error: String? = null
)

data class ToolNameExtra(val name: String = "")

class ChatViewModel(private val app: App, private val convId: String) : ViewModel() {
    private val gson = Gson()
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
            }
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

    fun stop() {
        job?.cancel()
        job = null
        _ui.update {
            it.copy(
                isStreaming = false,
                streamText = "",
                streamReasoning = "",
                liveTools = emptyList()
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
        val maxSteps = s.maxAgentSteps.coerceIn(1, 16)
        var gotFinalAnswer = false

        for (step in 1..maxSteps) {
            val history = app.chatRepo.history(convId)
            val apiMessages = buildList {
                if (s.systemPrompt.isNotBlank()) add(ApiMsg(role = "system", content = s.systemPrompt))
                history.forEach { m ->
                    when (m.role) {
                        "user" -> add(ApiMsg(role = "user", content = m.content))
                        "assistant" -> {
                            val extra = parseExtra(m.extra)
                            val calls = extra?.toolCalls.orEmpty().map { tc ->
                                ToolCall(
                                    id = tc.id,
                                    function = Fn(tc.name, tc.args.ifBlank { "{}" })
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
                    liveTools = emptyList(),
                    error = null
                )
            }

            val content = StringBuilder()
            val reasoning = StringBuilder()
            val acc = sortedMapOf<Int, ToolAcc>()
            var finishReason: String? = null

            try {
                client.chatStream(s, apiMessages, if (useTools) tools.list() else null).collect { ev ->
                    when (ev) {
                        is StreamEvent.Text -> {
                            content.append(ev.text)
                            _ui.update { it.copy(streamText = content.toString()) }
                        }
                        is StreamEvent.Reasoning -> {
                            reasoning.append(ev.text)
                            _ui.update { it.copy(streamReasoning = reasoning.toString()) }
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
                    }
                }
            } catch (e: CancellationException) {
                // User stopped mid-stream: keep whatever was generated.
                val calls = acc.values.filter { it.name.isNotBlank() }.map { t ->
                    TcJson(t.id.ifBlank { newCallId() }, t.name, t.args.toString().ifBlank { "{}" })
                }
                withContext(NonCancellable) {
                    persistAssistant(content.toString(), reasoning.toString(), calls, stopped = true)
                }
                throw e
            }

            val calls = acc.values.filter { it.name.isNotBlank() }.map { t ->
                TcJson(t.id.ifBlank { newCallId() }, t.name, t.args.toString().ifBlank { "{}" })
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
                liveTools = emptyList(),
                error = if (gotFinalAnswer) null
                else "已达到最大代理步数（$maxSteps 步），可以继续发消息让 Agent 接着做。"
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
