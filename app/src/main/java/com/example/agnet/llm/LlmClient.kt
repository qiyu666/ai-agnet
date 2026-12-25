package com.example.agnet.llm

import com.example.agnet.data.ChatMessage
import com.example.agnet.data.LlmConfig
import com.example.agnet.data.ToolCall
import com.google.gson.JsonObject

/** A tool's JSON-schema definition, sent to the model as an OpenAI-style tool. */
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: JsonObject
) {
    fun toOpenAi(): JsonObject {
        val fn = JsonObject().apply {
            addProperty("name", name)
            addProperty("description", description)
            add("parameters", parameters)
        }
        return JsonObject().apply {
            addProperty("type", "function")
            add("function", fn)
        }
    }
}

/** Full result of one assistant turn (possibly with tool calls instead of text). */
data class LlmResponse(
    val content: String,
    val toolCalls: List<ToolCall>
)

/**
 * Abstraction over an LLM provider so the agent loop never touches HTTP details.
 * Implementations must be thread-safe and cancel-friendly.
 */
interface LlmClient {

    /**
     * Run one chat completion. [onDelta] is invoked on each streamed text chunk and
     * may be called from a background thread; the returned [LlmResponse] is the final
     * (possibly tool-carrying) assistant message.
     */
    suspend fun chat(
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        config: LlmConfig,
        onDelta: (String) -> Unit
    ): LlmResponse
}
