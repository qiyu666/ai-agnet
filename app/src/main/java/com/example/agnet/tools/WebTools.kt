package com.example.agnet.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Fetch a URL and return plain text (HTML tags stripped, bounded size). */
object WebFetchTool : Tool {
    override val name = "web_fetch"
    override val description = "获取网页/接口内容并返回纯文本（HTML 标签会被粗略去除）。"
    override val parameters = Schema.obj(
        required = listOf("url"),
        "url" to Schema.string("要抓取的 http(s) 地址"),
        "max_chars" to Schema.int("最多返回字符数，默认 8000")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
        withContext(Dispatchers.IO) {
            val url = Args.str(args, "url")?.trim().orEmpty()
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                return@withContext ToolOutput("只支持 http(s) URL", true)
            }
            val maxChars = Args.int(args, "max_chars", 8000).coerceIn(500, 60_000)
            val request = Request.Builder().url(url).header("User-Agent", "Agnet/1.0").build()
            runCatching {
                client.newCall(request).execute().use { resp ->
                    val body = resp.body?.string() ?: ""
                    val ctype = resp.header("Content-Type") ?: ""
                    val text = if (ctype.contains("html")) stripHtml(body) else body
                    val cut = if (text.length > maxChars) text.take(maxChars) + "\n... (已截断)" else text
                    ToolOutput("HTTP ${resp.code}  $url\n$cut", !resp.isSuccessful)
                }
            }.getOrElse { ToolOutput("抓取失败: ${it.message}", true) }
        }

    private fun stripHtml(html: String): String {
        var s = html.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
        s = s.replace(Regex("(?s)<[^>]+>"), " ")
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<")
            .replace("&gt;", ">").replace("&quot;", "\"")
        return s.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n\\s*\\n+"), "\n").trim()
    }
}
