package com.agnet.app.api

/**
 * 已知模型的上下文窗口 / 最大输出 token 表（按模型名子串匹配，忽略大小写）。
 * /models 接口返回了元数据时优先用接口数据，这里作为兜底。
 */
object ModelLimits {
    private data class Limit(val match: String, val context: Int, val output: Int)

    private val table = listOf(
        Limit("gpt-4o", 128000, 16384),
        Limit("gpt-4.1", 1047576, 32768),
        Limit("gpt-4-turbo", 128000, 4096),
        Limit("gpt-3.5", 16385, 4096),
        Limit("gpt-5", 400000, 128000),
        Limit("o1", 200000, 100000),
        Limit("o3", 200000, 100000),
        Limit("o4", 200000, 100000),
        Limit("deepseek", 65536, 8192),
        Limit("moonshot-v1-8k", 8192, 4096),
        Limit("moonshot-v1-32k", 32768, 4096),
        Limit("moonshot-v1-128k", 131072, 4096),
        Limit("kimi", 131072, 8192),
        Limit("qwen", 131072, 8192),
        Limit("glm-4", 131072, 4096),
        Limit("gemini", 1048576, 65536),
        Limit("claude", 200000, 8192),
        Limit("llama-3", 131072, 32768),
        Limit("llama3", 131072, 8192),
        Limit("mixtral", 32768, 8192),
        Limit("mistral", 32768, 8192),
        Limit("grok", 131072, 16384)
    )

    /** 返回 (上下文窗口, 最大输出)；未知时返回 (0, 0)。 */
    fun lookup(model: String): Pair<Int, Int> {
        val m = model.lowercase()
        val hit = table.firstOrNull { m.contains(it.match) } ?: return 0 to 0
        return hit.context to hit.output
    }

    /** 用于估算上下文的窗口大小（未知时给 32k 的保守估计）。 */
    fun guessContext(model: String, configured: Int): Int {
        if (configured > 0) return configured
        val (c, _) = lookup(model)
        return if (c > 0) c else 32768
    }

    /** 实际请求使用的最大输出 token。 */
    fun effectiveMaxOutput(configuredOutput: Int, maxTokensSetting: Int, model: String): Int {
        if (configuredOutput > 0) return minOf(configuredOutput, maxTokensSetting.coerceAtLeast(1))
        val (_, o) = lookup(model)
        val cap = if (o > 0) o else 4096
        return minOf(cap, maxTokensSetting.coerceAtLeast(1))
    }
}
