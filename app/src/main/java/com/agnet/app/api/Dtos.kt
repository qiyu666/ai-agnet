package com.agnet.app.api

import com.google.gson.annotations.SerializedName

// ---------- request ----------

data class ApiMsg(
    val role: String,
    val content: String? = null,
    @SerializedName("tool_calls") val toolCalls: List<ToolCall>? = null,
    @SerializedName("tool_call_id") val toolCallId: String? = null,
    val name: String? = null
)

data class ToolCall(val id: String, val type: String = "function", val function: Fn)
data class Fn(val name: String, val arguments: String) // JSON string

data class ApiTool(val type: String = "function", val function: ApiFn)
data class ApiFn(val name: String, val description: String, val parameters: Map<String, Any?>)

data class ChatRequest(
    val model: String,
    val messages: List<ApiMsg>,
    val temperature: Double? = null,
    @SerializedName("top_p") val topP: Double? = null,
    @SerializedName("max_tokens") val maxTokens: Int? = null,
    val stream: Boolean = true,
    val tools: List<ApiTool>? = null,
    @SerializedName("tool_choice") val toolChoice: Any? = null
)

// ---------- response (non-stream & stream deltas share Delta-ish shape) ----------

data class Chunk(
    val id: String? = null,
    val choices: List<Choice> = emptyList(),
    @SerializedName("usage") val usage: Usage? = null
)

data class Usage(
    @SerializedName("prompt_tokens") val promptTokens: Int = 0,
    @SerializedName("completion_tokens") val completionTokens: Int = 0,
    @SerializedName("total_tokens") val totalTokens: Int = 0
)

data class Choice(
    val delta: Delta = Delta(),
    @SerializedName("message") val message: Delta = Delta(),
    @SerializedName("finish_reason") val finishReason: String? = null
)

data class Delta(
    val role: String? = null,
    val content: String? = null,
    @SerializedName("reasoning_content") val reasoningContent: String? = null,
    val reasoning: String? = null,
    @SerializedName("tool_calls") val toolCalls: List<DeltaToolCall>? = null
)

data class DeltaToolCall(
    val index: Int = 0,
    val id: String? = null,
    val function: DeltaFn? = null
)

data class DeltaFn(val name: String? = null, val arguments: String? = null)

/** /models 接口返回的一个模型（带可选的上下文/输出上限元数据）。 */
data class RemoteModel(
    val id: String,
    val contextTokens: Int? = null,
    val maxOutputTokens: Int? = null
)
