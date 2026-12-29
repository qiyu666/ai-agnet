package com.agnet.app.api

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.agnet.app.agent.AgentTool
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 极简 MCP (Model Context Protocol) 客户端。
 * 通过 HTTP POST 向远程 MCP 服务器发 JSON-RPC 2.0 请求，
 * 把远端工具暴露为本地 AgentTool。
 *
 * 支持的传输：Streamable HTTP（单端点 POST /mcp 或 /sse）
 */
class McpClient {
    private val gson = Gson()
    private var idCounter = 0

    val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    /** MCP 服务器配置。 */
    data class ServerConfig(
        val name: String,
        val url: String,
        val apiKey: String = ""
    )

    /** 远端工具定义。 */
    data class RemoteTool(
        val server: ServerConfig,
        val name: String,
        val description: String,
        val parameters: JsonObject
    )

    /**
     * 列出服务器上的所有工具。
     * 先 initialize 握手，再 tools/list。
     */
    fun listTools(server: ServerConfig): List<RemoteTool> {
        val initResp = rpc(server, "initialize", JsonObject().apply {
            addProperty("protocolVersion", "2024-11-05")
            add("capabilities", JsonObject())
            add("clientInfo", JsonObject().apply {
                addProperty("name", "Agentic")
                addProperty("version", "1.0")
            })
        })
        // 发 initialized 通知（不用等响应）
        runCatching {
            rpc(server, "notifications/initialized", null)
        }
        val toolsResp = rpc(server, "tools/list", JsonObject())
        val arr = toolsResp?.getAsJsonObject("result")?.getAsJsonArray("tools") ?: return emptyList()
        val out = mutableListOf<RemoteTool>()
        for (i in 0 until arr.size()) {
            val o = arr[i].asJsonObject
            val name = o.get("name")?.asString ?: continue
            val desc = o.get("description")?.asString ?: ""
            val inputSchema = o.get("inputSchema")?.asJsonObject
                ?: JsonObject()
            out.add(RemoteTool(server, name, desc, inputSchema))
        }
        return out
    }

    /** 调用远端工具，返回文本结果。 */
    fun callTool(server: ServerConfig, toolName: String, arguments: JsonObject): String {
        val params = JsonObject().apply {
            addProperty("name", toolName)
            add("arguments", arguments)
        }
        val resp = rpc(server, "tools/call", params) ?: return "MCP 服务器无响应"
        val result = resp.getAsJsonObject("result") ?: return "MCP 调用失败：$resp"
        // 结果在 content 数组里（type=text）
        val content = result.getAsJsonArray("content")
        if (content == null || content.size() == 0) return "(空结果)"
        val sb = StringBuilder()
        for (i in 0 until content.size()) {
            val item = content[i].asJsonObject
            if (item.get("type")?.asString == "text") {
                sb.append(item.get("text")?.asString ?: "")
                if (i < content.size() - 1) sb.append('\n')
            }
        }
        return sb.toString().ifBlank { "(无文本输出)" }
    }

    /** 发一条 JSON-RPC 请求，返回完整响应 JSON（含 result 字段）。 */
    private fun rpc(server: ServerConfig, method: String, params: JsonObject?): JsonObject? {
        val body = JsonObject().apply {
            addProperty("jsonrpc", "2.0")
            idCounter++
            addProperty("id", idCounter)
            addProperty("method", method)
            if (params != null) add("params", params)
        }
        val reqBuilder = Request.Builder()
            .url(server.url.trimEnd('/') + "/mcp")
            .post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
        if (server.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${server.apiKey}")
        }
        val req = reqBuilder
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .build()
        return try {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                // 可能是 SSE 格式（event: message\ndata: {...}）
                val jsonStr = if (raw.startsWith("event:")) {
                    raw.lineSequence().filter { it.startsWith("data:") }
                        .map { it.removePrefix("data:").trim() }
                        .lastOrNull() ?: return null
                } else raw
                gson.fromJson(jsonStr, JsonObject::class.java)
            }
        } catch (e: IOException) {
            null
        }
    }
}

/** 把 MCP 远端工具包装成本地 AgentTool。 */
class McpRemoteTool(
    private val client: McpClient,
    private val tool: McpClient.RemoteTool
) : AgentTool {
    override val name = "mcp_${tool.server.name}_${tool.name}"
    override val description = "[MCP:${tool.server.name}] ${tool.description}"
    /** 把 MCP inputSchema（JSON Schema）直接转成 Kotlin Map，OpenAI API 兼容。 */
    @Suppress("UNCHECKED_CAST")
    override val parameters: Map<String, Any?> = runCatching {
        com.google.gson.Gson().fromJson(
            tool.parameters.toString(),
            com.google.gson.reflect.TypeToken.getParameterized(Map::class.java, String::class.java, Any::class.java)::class.java
        ) as Map<String, Any?>
    }.getOrDefault(mapOf("type" to "object"))

    override suspend fun run(args: com.google.gson.JsonObject): String {
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.callTool(tool.server, tool.name, args)
        }
        return result
    }
}
