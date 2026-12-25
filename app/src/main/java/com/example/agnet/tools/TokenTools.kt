package com.example.agnet.tools

import com.example.agnet.data.TokenCounter

/** Count tokens of arbitrary text with the shared heuristic counter. */
object TokenTool : Tool {
    override val name = "count_tokens"
    override val description = "统计一段文本的 token 估算值（CJK 与拉丁文本分别估算）。"
    override val parameters = Schema.obj(
        required = listOf("text"),
        "text" to Schema.string("要统计的文本")
    )

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput {
        val text = Args.str(args, "text", "")!!
        val tokens = TokenCounter.estimate(text)
        return ToolOutput("字符数: ${text.length}\ntokens≈$tokens")
    }
}
