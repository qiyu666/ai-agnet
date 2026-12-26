package com.agnet.app.api

import com.agnet.app.data.repo.AppSettings
import com.google.gson.Gson
import com.google.gson.JsonObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

sealed interface StreamEvent {
    data class Text(val text: String) : StreamEvent
    data class Reasoning(val text: String) : StreamEvent
    data class ToolDelta(
        val index: Int,
        val id: String?,
        val name: String?,
        val argsChunk: String?
    ) : StreamEvent

    data class Done(val finishReason: String?, val usage: Usage? = null) : StreamEvent
}

/** Minimal streaming client for OpenAI-compatible /chat/completions endpoints. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenAIClient {
    private val gson = Gson()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(600, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun endpoint(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return if (b.endsWith("/chat/completions")) b else "$b/chat/completions"
    }

    fun modelsEndpoint(baseUrl: String): String {
        val b = baseUrl.trim().trimEnd('/')
        return if (b.endsWith("/models")) b else "$b/models"
    }

    /** GET {baseUrl}/models，兼容 OpenAI 格式与常见的 context_length 元数据字段。 */
    suspend fun listModels(settings: AppSettings): List<RemoteModel> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(modelsEndpoint(settings.baseUrl))
            .header("Authorization", "Bearer ${settings.apiKey.trim()}")
            .header("Accept", "application/json")
            .get()
            .build()
        http.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("获取模型列表失败（HTTP ${resp.code}）：${errorMessage(raw)}")
            }
            val obj = runCatching { gson.fromJson(raw, JsonObject::class.java) }.getOrNull()
                ?: throw IOException("响应不是合法的 JSON")
            val arr = obj.getAsJsonArray("data") ?: obj.getAsJsonArray("models")
                ?: return@use emptyList<RemoteModel>()
            val out = mutableListOf<RemoteModel>()
            for (el in arr) {
                val o = runCatching { el.asJsonObject }.getOrNull() ?: continue
                val id = o.get("id")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: o.get("name")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: continue
                val ctx = optInt(o, "context_length", "max_context_length", "context_window", "max_input_tokens", "input_token_limit")
                    ?: optNested(o, "top_provider", "context_length")
                val outp = optInt(o, "max_completion_tokens", "max_output_tokens", "output_token_limit")
                    ?: optNested(o, "top_provider", "max_completion_tokens")
                out.add(RemoteModel(id, ctx, outp))
            }
            out.sortedBy { it.id }
        }
    }

    /** 非流式一次性补全（用于上下文压缩摘要）。返回拼接后的文本。 */
    suspend fun complete(
        settings: AppSettings,
        messages: List<ApiMsg>,
        maxOutputTokens: Int = 2048
    ): String = withContext(Dispatchers.IO) {
        val body = ChatRequest(
            model = settings.model,
            messages = messages,
            temperature = 0.2,
            topP = null,
            maxTokens = maxOutputTokens.coerceIn(64, 16000),
            stream = false,
            tools = null,
            toolChoice = null
        )
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl))
            .header("Authorization", "Bearer ${settings.apiKey.trim()}")
            .header("Content-Type", "application/json")
            .post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("请求失败（HTTP ${resp.code}）：${errorMessage(raw)}")
            }
            val chunk = runCatching { gson.fromJson(raw, Chunk::class.java) }.getOrNull()
                ?: throw IOException("无法解析响应：${raw.take(200)}")
            val sb = StringBuilder()
            for (c in chunk.choices) {
                sb.append(c.message.content ?: "")
            }
            sb.toString().trim()
        }
    }

    private fun optInt(o: JsonObject, vararg keys: String): Int? {
        for (k in keys) {
            val e = o.get(k) ?: continue
            if (!e.isJsonPrimitive) continue
            val p = e.asJsonPrimitive
            if (p.isNumber) return runCatching { p.asInt }.getOrNull()
            if (p.isString) return p.asString.toIntOrNull()
        }
        return null
    }

    private fun optNested(o: JsonObject, objKey: String, key: String): Int? {
        val sub = o.get(objKey)?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        return optInt(sub, key)
    }

    fun chatStream(
        settings: AppSettings,
        messages: List<ApiMsg>,
        tools: List<ApiTool>?
    ): Flow<StreamEvent> {
        val body = ChatRequest(
            model = settings.model,
            messages = messages,
            temperature = settings.temperature,
            topP = settings.topP,
            // Huge values (e.g. the 10,000,000 default) mean "no explicit cap":
            // sending such a number would be rejected by most providers, so omit it.
            maxTokens = settings.maxTokens.takeIf { it in 1..999_999 },
            stream = true,
            tools = tools?.takeIf { it.isNotEmpty() },
            toolChoice = if (!tools.isNullOrEmpty()) "auto" else null
        )
        val request = Request.Builder()
            .url(endpoint(settings.baseUrl))
            .header("Authorization", "Bearer ${settings.apiKey.trim()}")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
            .build()

        return callbackFlow {
            val call = http.newCall(request)
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    close(IOException("网络错误：${e.message ?: "连接失败"}", e))
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use { resp -> handleResponse(resp) }
                        close()
                    } catch (e: Throwable) {
                        close(e)
                    }
                }

                private fun handleResponse(resp: Response) {
                    if (!resp.isSuccessful) {
                        val raw = resp.body?.string().orEmpty()
                        throw IOException("请求失败（HTTP ${resp.code}）：${errorMessage(raw)}")
                    }
                    val source = resp.body?.source() ?: throw IOException("响应为空")
                    val contentType = resp.header("Content-Type").orEmpty()
                    var finishReason: String? = null
                    var usage: Usage? = null

                    if (contentType.contains("text/event-stream")) {
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val payload = line.removePrefix("data:").trim()
                            if (payload.isEmpty()) continue
                            if (payload == "[DONE]") break
                            val chunk = runCatching {
                                gson.fromJson(payload, Chunk::class.java)
                            }.getOrNull() ?: continue
                            chunk.usage?.let { usage = it }
                            for (choice in chunk.choices) {
                                emitDelta(choice.delta)
                                choice.finishReason?.let { finishReason = it }
                            }
                        }
                    } else {
                        // Provider ignored stream=true and returned one JSON object.
                        val raw = source.readUtf8()
                        val chunk = runCatching { gson.fromJson(raw, Chunk::class.java) }.getOrNull()
                        if (chunk == null) {
                            // Some gateways return raw text; surface it instead of failing silently.
                            val text = raw.trim().take(4000)
                            if (text.isNotEmpty()) trySend(StreamEvent.Text(text))
                            runCatching { close() }
                            return
                        }
                        chunk.usage?.let { usage = it }
                        for (choice in chunk.choices) {
                            emitDelta(choice.message)
                            choice.finishReason?.let { finishReason = it }
                        }
                    }
                    trySend(StreamEvent.Done(finishReason, usage))
                }

                private fun emitDelta(d: Delta) {
                    if (!d.content.isNullOrEmpty()) trySend(StreamEvent.Text(d.content))
                    val reasoning = d.reasoningContent ?: d.reasoning
                    if (!reasoning.isNullOrEmpty()) {
                        trySend(StreamEvent.Reasoning(reasoning))
                    }
                    d.toolCalls?.forEach { tc ->
                        trySend(
                            StreamEvent.ToolDelta(
                                index = tc.index,
                                id = tc.id,
                                name = tc.function?.name,
                                argsChunk = tc.function?.arguments
                            )
                        )
                    }
                }
            })
            awaitClose { call.cancel() }
        }.buffer(Channel.UNLIMITED)
    }

    private fun errorMessage(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "服务无返回内容"
        runCatching {
            val obj = gson.fromJson(trimmed, JsonObject::class.java)
            val err = obj.get("error")
            if (err != null && err.isJsonObject) {
                val msg = err.asJsonObject.get("message")
                if (msg != null && msg.isJsonPrimitive) return msg.asString
            }
            val msg = obj.get("message")
            if (msg != null && msg.isJsonPrimitive) return msg.asString
        }
        return trimmed.take(500)
    }
}
