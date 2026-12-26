package com.example.agnet.tools

import com.example.agnet.data.ToolCall
import com.example.agnet.data.ToolResult
import com.example.agnet.llm.ToolSpec
import kotlinx.coroutines.CancellationException

/** Holds all tools, exposes LLM specs, and dispatches calls by name. */
class ToolRegistry(
    tools: List<Tool> = defaultTools()
) {
    private val byName: Map<String, Tool> = tools.associateBy { it.name }

    fun specs(): List<ToolSpec> = byName.values.map { it.spec() }
    fun names(): List<String> = byName.keys.toList()

    /**
     * Execute a tool call. Never throws for tool-level failures: errors become an error ToolResult
     * so the agent loop can show them to the model and continue.
     */
    suspend fun execute(call: ToolCall, ctx: ToolContext): ToolResult {
        // PLAN (read-only) mode: refuse any mutating tool so the agent can only analyse.
        if (ctx.readOnly && MUTATING.contains(call.name)) {
            return ToolResult(
                call.id, call.name,
                "PLAN 模式（只读）：已拦截写/执行操作 ${call.name}。请改用只读工具进行分析；如需实际修改请切换到 AUTO 模式。",
                true
            )
        }
        val tool = byName[call.name]
            ?: return ToolResult(call.id, call.name, "未知工具: ${call.name}。可用: ${names().joinToString()}", true)
        return try {
            val out = tool.execute(call.arguments, ctx)
            val content = if (out.content.length > ctx.maxOutput) {
                out.content.take(ctx.maxOutput) + "\n... (工具输出已截断)"
            } else out.content
            ToolResult(call.id, call.name, content, out.isError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolResult(call.id, call.name, "工具执行异常: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }

    companion object {
        /** Tools that mutate state; all refused under PLAN (read-only) mode. */
        val MUTATING: Set<String> = setOf(
            "write_file", "delete_file", "move_file", "make_dir",
            "execute_shell", "clipboard_set"
        )

        fun defaultTools(): List<Tool> = listOf(
            FileTools.read, FileTools.write, FileTools.delete, FileTools.list,
            FileTools.move, FileTools.mkdir,
            ShellTool,
            SearchTool,
            ClipboardGetTool, ClipboardSetTool,
            TokenTool,
            WebFetchTool,
            ListRootsTool
        )
    }
}
