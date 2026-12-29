package com.agnet.app.data.repo

/** 一个已配置的 MCP 服务器。 */
data class McpServerConfig(
    val id: String = "",
    /** 显示名（工具名前缀用）。 */
    val name: String = "",
    /** MCP 服务器 URL（Streamable HTTP 端点，如 http://192.168.1.100:3000/mcp）。 */
    val url: String = "",
    /** 可选 Bearer token。 */
    val apiKey: String = "",
    /** 是否启用。 */
    val enabled: Boolean = true
)
