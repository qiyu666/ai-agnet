package com.example.agnet.llm

import com.example.agnet.data.ChatMessage
import com.example.agnet.data.LlmConfig
import com.example.agnet.data.Role
import com.example.agnet.data.ToolCall
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible chat-completions client with streaming (SSE) and tool calls.
 * Works with OpenAI, DeepSeek, Ollama (/v1), vLLM, LM Studio, etc.
 */
class OpenAiClient : LlmClient {

    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun http(timeoutSec: Int): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(timeoutSec.toLong(), TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun chat(
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        config: LlmConfig,
        onDelta: (String) -> Unit
    ): LlmResponse = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            throw IllegalStateException("未设置 API Key，请到「设置」里填写。")
        }
        val url = trimSlash(config.baseUrl) + "/chat/completions"

        val bodyObj = JsonObject().apply {
            addProperty("model", config.model)
            addProperty("stream", true)
            if (config.temperature > 0) addProperty("temperature", config.temperature)
            if (config.maxTokens > 0) addProperty("max_tokens", config.maxTokens)
            add("messages", buildMessages(messages, config))
            if (tools.isNotEmpty()) {
                val arr = JsonArray()
                tools.forEach { arr.add(it.toOpenAi()) }
                add("tools", arr)
                addProperty("tool_choice", "auto")
            }
        }

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer " + config.apiKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyObj.toString().toRequestBody(jsonMedia))
            .build()

        http(config.timeoutSec).newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errText = resp.body?.string()?.take(1200) ?: ""
                throw IllegalStateException("HTTP ${resp.code}: ${errText.ifBlank { "请求失败" }}")
            }
            val source = resp.body?.source() ?: throw IllegalStateException("空响应体")
            val acc = ToolCallAccumulator()
            val content = StringBuilder()

            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data.isEmpty()) continue
                if (data == "[DONE]") break

                val obj = runCatching { JsonParser.parseString(data).asJsonObject }.getOrNull() ?: continue
                if (obj.has("error")) {
                    throw IllegalStateException("模型返回错误: " + obj.get("error").toString().take(600))
                }
                val choices = obj.getAsJsonArray("choices") ?: continue
                if (choices.size() == 0) continue
                val choice = choices[0].asJsonObject
                val delta = choice.getAsJsonObject("delta") ?: continue

                // streamed text
                delta.get("content")?.let { el ->
                    if (!el.isJsonNull) {
                        val piece = el.asString
                        content.append(piece)
                        onDelta(piece)
                    }
                }
                // streamed tool-call fragments
                delta.get("tool_calls")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { el ->
                    acc.absorb(el.asJsonObject)
                }
            }

            LlmResponse(
                content = content.toString(),
                toolCalls = acc.finish()
            )
        }
    }

    override suspend fun listModels(config: LlmConfig): List<OpenAiModel> =
        withContext(Dispatchers.IO) {
            val url = trimSlash(config.baseUrl) + "/models"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + config.apiKey)
                .get()
                .build()
            http(config.timeoutSec).newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: ""
                val arr = runCatching { gson.fromJson(body, Array<OpenAiModel>::class.java) }.getOrNull()
                    ?: return@withContext emptyList()
                arr.mapNotNull { it.id?.takeIf { s -> s.isNotBlank() }?.let { s -> OpenAiModel(s) } }
            }
        }

    override suspend fun getModelInfo(config: LlmConfig, model: String): OpenAiModelInfo =
        withContext(Dispatchers.IO) {
            val url = trimSlash(config.baseUrl) + "/models/" + model
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + config.apiKey)
                .get()
                .build()
            http(config.timeoutSec).newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext OpenAiModelInfo(model, null, null)
                val obj = runCatching {
                    gson.fromJson(resp.body?.string() ?: "", JsonObject::class.java)
                }.getOrNull() ?: return@withContext OpenAiModelInfo(model, null, null)
                val ctx = firstInt(obj, "max_input_tokens", "context_length", "context_window", "max_context_length")
                val out = firstInt(obj, "max_output_tokens", "max_completion_tokens", "max_tokens")
                OpenAiModelInfo(model, ctx, out)
            }
        }

    private fun firstInt(obj: JsonObject, vararg keys: String): Int? {
        for (k in keys) obj.get(k)?.takeIf { !it.isJsonNull }?.asInt?.let { return it }
        return null
    }

    private fun buildMessages(messages: List<ChatMessage>, config: LlmConfig): JsonArray {
        val arr = JsonArray()
        val system = config.systemPrompt.ifBlank { LlmConfig.DEFAULT_SYSTEM }
        arr.add(JsonObject().apply {
            addProperty("role", "system")
            addProperty("content", system)
        })
        for (m in messages) {
            if (m.role == Role.SYSTEM) continue
            arr.add(toOpenAiMessage(m))
        }
        return arr
    }

    private fun toOpenAiMessage(m: ChatMessage): JsonObject {
        val o = JsonObject()
        o.addProperty("role", when (m.role) {
            Role.USER -> "user"
            Role.ASSISTANT -> "assistant"
            Role.TOOL -> "tool"
            Role.SYSTEM -> "system"
        })
        if (m.role == Role.TOOL) {
            o.addProperty("tool_call_id", m.toolCallId ?: "")
        }
        if (m.role == Role.ASSISTANT && m.toolCalls.isNotEmpty()) {
            val calls = JsonArray()
            for (tc in m.toolCalls) {
                val fn = JsonObject().apply {
                    addProperty("name", tc.name)
                    addProperty("arguments", gson.toJson(tc.arguments))
                }
                calls.add(JsonObject().apply {
                    addProperty("id", tc.id)
                    addProperty("type", "function")
                    add("function", fn)
                })
            }
            o.add("tool_calls", calls)
            // OpenAI requires content to be null or string; keep it if any
            if (m.content.isNotEmpty()) o.addProperty("content", m.content) else o.add("content", null)
        } else {
            o.addProperty("content", m.content)
        }
        return o
    }

    private fun trimSlash(s: String) = s.trimEnd('/')

    /** Accumulates streamed tool-call fragments keyed by their index. */
    private class ToolCallAccumulator {
        private data class Partial(
            var id: String = "",
            var name: String = "",
            val args: StringBuilder = StringBuilder()
        )
        private val map = sortedMapOf<Int, Partial>()

        fun absorb(obj: JsonObject) {
            val index = obj.get("index")?.asInt ?: map.size
            val p = map.getOrPut(index) { Partial() }
            obj.get("id")?.takeIf { !it.isJsonNull }?.let { p.id = it.asString }
            val fn = obj.getAsJsonObject("function") ?: return
            fn.get("name")?.takeIf { !it.isJsonNull }?.let { p.name += it.asString }
            fn.get("arguments")?.takeIf { !it.isJsonNull }?.let { p.args.append(it.asString) }
        }

        fun finish(): List<ToolCall> = map.values.mapNotNull { p ->
            if (p.name.isBlank()) return@mapNotNull null
            val id = p.id.ifBlank { "call_" + System.nanoTime().toString(36) }
            val args: Map<String, Any?> = runCatching {
                val el = JsonParser.parseString(p.args.toString())
                if (el.isJsonObject) {
                    val obj = el.asJsonObject
                    obj.entrySet().associate { (k, v) -> k to jsonToAny(v) }
                } else emptyMap()
            }.getOrElse { emptyMap() }
            ToolCall(id, p.name, args)
        }

        private fun jsonToAny(el: com.google.gson.JsonElement): Any? = when {
            el.isJsonNull -> null
            el.isJsonPrimitive -> {
                val p = el.asJsonPrimitive
                when {
                    p.isBoolean -> p.asBoolean
                    p.isNumber -> runCatching { p.asInt }.getOrDefault(p.asDouble.toInt())
                    else -> p.asString
                }
            }
            el.isJsonArray -> el.asJsonArray.map { jsonToAny(it) }
            el.isJsonObject -> el.asJsonObject.entrySet().associate { (k, v) -> k to jsonToAny(v) }
            else -> el.toString()
        }
    }
}
