package com.example.agnet.data

/** Chat message role, aligned with OpenAI-style API. */
enum class Role { SYSTEM, USER, ASSISTANT, TOOL }

/**
 * Agent execution modes.
 *  - [AUTO]: full permissions, all tools allowed.
 *  - [PLAN]: read-only planning; mutating tools (write/delete/move/mkdir/shell/clipboard-set)
 *    are intercepted at the registry layer and refused.
 */
enum class AgentMode { AUTO, PLAN }

/** One message in the conversation. */
data class ChatMessage(
    val role: Role,
    var content: String = "",
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

/** A tool invocation requested by the assistant. */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: Map<String, Any?>
)

/** Result of executing a tool call, fed back to the LLM as a TOOL message. */
data class ToolResult(
    val toolCallId: String,
    val name: String,
    val content: String,
    val isError: Boolean = false
)

/** LLM provider configuration. */
data class LlmConfig(
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val temperature: Float = 0.2f,
    val maxTokens: Int = 4096,
    val systemPrompt: String = "",
    val maxIterations: Int = 12,
    val timeoutSec: Int = 300,
    val contextLength: Int = 0,
    val maxOutput: Int = 0
) {
    companion object {
        val DEFAULT_SYSTEM = """
            You are Agnet, a capable on-device agent. You can call tools to read / write / delete files,
            run shell commands inside a proot terminal, search, use the clipboard, and count tokens.
            - Plan first, act with tools, verify results, then summarise.
            - Prefer the smallest tool that solves the step; never guess file contents.
            - When a tool fails, adapt the plan; do not retry the identical call.
            - Final answer is plain text, concise, in the user's language.
        """.trimIndent()
    }
}

/** Persistent user settings (serialised as JSON in the app's pref store). */
data class UserSettings(
    val llm: LlmConfig = LlmConfig(),
    val workDir: String = "",
    val shellBin: String = "",
    val prootRootfs: String = "",
    val prootBinary: String = "proot",
    val activeRoot: String = "alpine-aarch64",
    val mirror: String = "tuna",
    val autoApproveShell: Boolean = false,
    val agentMode: String = AgentMode.AUTO.name,
    val compressThreshold: Int = 24000,
    val maxToolOutputChars: Int = 20_000,
    val logVerbose: Boolean = true
)
