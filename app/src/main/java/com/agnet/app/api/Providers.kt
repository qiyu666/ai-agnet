package com.agnet.app.api

/** OpenAI-compatible provider presets. */
data class ProviderPreset(
    val id: String,
    val name: String,
    val baseUrl: String,
    val defaultModel: String,
    val models: List<String>
) {
    companion object {
        val OPENAI = ProviderPreset(
            "openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini",
            listOf("gpt-4o", "gpt-4o-mini", "gpt-4-turbo", "gpt-3.5-turbo")
        )
        val DEEPSEEK = ProviderPreset(
            "deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat",
            listOf("deepseek-chat", "deepseek-reasoner")
        )
        val MOONSHOT = ProviderPreset(
            "moonshot", "Kimi / Moonshot", "https://api.moonshot.cn/v1", "moonshot-v1-8k",
            listOf("moonshot-v1-8k", "moonshot-v1-32k", "moonshot-v1-128k")
        )
        val QWEN = ProviderPreset(
            "qwen", "通义千问 DashScope", "https://dashscope.aliyuncs.com/compatible-mode/v1",
            "qwen-plus",
            listOf("qwen-plus", "qwen-max", "qwen-turbo", "qwen-long")
        )
        val ZHIPU = ProviderPreset(
            "zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash",
            listOf("glm-4-flash", "glm-4-plus", "glm-4-air")
        )
        val GROQ = ProviderPreset(
            "groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile",
            listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "mixtral-8x7b-32768")
        )
        val OPENROUTER = ProviderPreset(
            "openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
            listOf(
                "openai/gpt-4o-mini", "openai/gpt-4o", "anthropic/claude-3.5-sonnet",
                "meta-llama/llama-3.3-70b-instruct", "google/gemini-flash-1.5"
            )
        )
        val OLLAMA = ProviderPreset(
            "ollama", "Ollama（本地）", "http://10.0.2.2:11434/v1", "llama3.1",
            listOf("llama3.1", "qwen2.5", "deepseek-r1")
        )
        val CUSTOM = ProviderPreset(
            "custom", "自定义端点", "https://your.server/v1", "your-model", emptyList()
        )

        val ALL =
            listOf(OPENAI, DEEPSEEK, MOONSHOT, QWEN, ZHIPU, GROQ, OPENROUTER, OLLAMA, CUSTOM)

        fun byId(id: String): ProviderPreset = ALL.firstOrNull { it.id == id } ?: CUSTOM
    }
}
