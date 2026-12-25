package com.example.agnet.agent

import com.example.agnet.data.ChatMessage
import com.example.agnet.data.LlmConfig
import com.example.agnet.data.Role
import com.example.agnet.data.TokenCounter
import com.example.agnet.data.ToolCall
import com.example.agnet.data.ToolResult
import com.example.agnet.llm.LlmClient
import com.example.agnet.tools.ToolContext
import com.example.agnet.tools.ToolRegistry

/** Events emitted while an agent run is in progress. */
sealed class AgentEvent {
    /** Streamed assistant text fragment. */
    data class Delta(val text: String) : AgentEvent()
    /** A tool call is about to run. */
    data class ToolStart(val call: ToolCall) : AgentEvent()
    /** A tool call finished (success or error). */
    data class ToolEnd(val call: ToolCall, val result: ToolResult) : AgentEvent()
    /** Sub-agent progress / lifecycle note. */
    data class Note(val message: String) : AgentEvent()
    /** Fatal error for this run (network, auth, etc.). */
    data class Error(val message: String) : AgentEvent()
    /** Final answer produced. */
    data class Done(val content: String) : AgentEvent()
}

/**
 * The ReAct-style loop: ask the model → run requested tools → feed results back → repeat,
 * until the model returns a plain-text answer or the iteration budget is exhausted.
 *
 * The caller owns the [history] list; [run] mutates it in place so the UI can persist it.
 */
class Agent(
    private val llm: LlmClient,
    private val registry: ToolRegistry
) {
    suspend fun run(
        history: MutableList<ChatMessage>,
        config: LlmConfig,
        ctx: ToolContext,
        onEvent: (AgentEvent) -> Unit,
        onUsage: (promptTokens: Int, completionTokens: Int) -> Unit = { _, _ -> }
    ): String {
        val maxIter = config.maxIterations.coerceIn(1, 50)

        for (iter in 1..maxIter) {
            val promptTokens = TokenCounter.estimate(history)
            val response = try {
                llm.chat(history, registry.specs(), config) { delta ->
                    onEvent(AgentEvent.Delta(delta))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                onEvent(AgentEvent.Error(msg))
                history.add(ChatMessage(Role.ASSISTANT, "⚠ 请求失败: $msg"))
                return "⚠ 请求失败: $msg"
            }

            val completionTokens = TokenCounter.estimate(response.content) +
                response.toolCalls.sumOf { TokenCounter.estimate(it.name + it.arguments.toString()) }
            onUsage(promptTokens, completionTokens)

            if (response.toolCalls.isEmpty()) {
                val text = response.content.ifBlank { "(模型未返回文本)" }
                history.add(ChatMessage(Role.ASSISTANT, text))
                onEvent(AgentEvent.Done(text))
                return text
            }

            // Assistant message carrying the tool calls.
            history.add(
                ChatMessage(
                    role = Role.ASSISTANT,
                    content = response.content,
                    toolCalls = response.toolCalls
                )
            )
            for (call in response.toolCalls) {
                onEvent(AgentEvent.ToolStart(call))
                val result = registry.execute(call, ctx)
                onEvent(AgentEvent.ToolEnd(call, result))
                history.add(
                    ChatMessage(
                        role = Role.TOOL,
                        content = result.content,
                        toolCallId = call.id,
                        name = call.name
                    )
                )
            }
            if (iter < maxIter) onEvent(AgentEvent.Note("第 $iter 轮工具调用完成，继续推理…"))
        }

        val msg = "已达最大迭代次数（$maxIter），停止。"
        onEvent(AgentEvent.Error(msg))
        return "⚠ $msg"
    }
}
