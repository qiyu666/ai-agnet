package com.example.agnet.tools

import com.example.agnet.data.UserSettings
import com.example.agnet.llm.ToolSpec
import com.google.gson.JsonObject

/** Result of running a tool. `content` is what the LLM sees. */
data class ToolOutput(
    val content: String,
    val isError: Boolean = false
)

/** Shared runtime context passed to every tool invocation. */
data class ToolContext(
    val settings: UserSettings,
    val appContext: android.content.Context,
    val readOnly: Boolean = false
) {
    val workDir: String get() = settings.workDir.ifBlank {
        appContext.getExternalFilesDir(null)?.absolutePath ?: appContext.filesDir.absolutePath
    }
    val maxOutput get() = settings.maxToolOutputChars
}

/**
 * A callable tool. Implementations should be stateless and cancellation-safe.
 * Exceptions thrown from [execute] are converted to error tool results by the registry.
 */
interface Tool {
    val name: String
    val description: String

    /** JSON-schema (type=object) for the argument list. */
    val parameters: JsonObject

    suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput

    fun spec(): ToolSpec = ToolSpec(name, description, parameters)
}
