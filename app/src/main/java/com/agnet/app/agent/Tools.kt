package com.agnet.app.agent

import com.agnet.app.App
import com.agnet.app.api.ApiFn
import com.agnet.app.api.ApiTool
import com.agnet.app.api.McpClient
import com.agnet.app.api.McpRemoteTool
import com.agnet.app.data.repo.SettingsRepository
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.math.BigDecimal
import java.math.MathContext
import java.net.URLEncoder
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

interface AgentTool {
    val name: String
    val description: String
    val parameters: Map<String, Any?>
    suspend fun run(args: JsonObject): String
}

/** Registry exposed to the model as OpenAI function tools. */
class ToolRegistry(private val app: App) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val all: List<AgentTool> = listOf(
        CalculatorTool(),
        TimeTool(),
        WebSearchTool(app.settings, http),
        ReadUrlTool(http),
        // AI 编程：工作区文件 + proot 终端 + rootfs
        ListDirTool(app),
        ReadFileTool(app),
        WriteFileTool(app),
        DeleteFileTool(app),
        MoveFileTool(app),
        MakeDirTool(app),
        SearchFilesTool(app),
        ShellTool(app),
        CheckBgTool(app),
        WaitBgTool(app),
        SendFileTool(app),
        ListRootsTool(app),
        // 长期记忆
        SaveMemoryTool(app),
        ListMemoriesTool(app),
        DeleteMemoryTool(app)
    )

    // MCP 动态工具（懒加载）
    private val mcpClient = McpClient()
    private var mcpTools: List<AgentTool> = emptyList()
    private var mcpLoaded = false

    private fun loadMcpTools() {
        if (mcpLoaded) return
        mcpLoaded = true
        val servers = app.settings.settings.value.mcpServers.filter { it.enabled }
        if (servers.isEmpty()) return
        val out = mutableListOf<AgentTool>()
        for (srv in servers) {
            val cfg = McpClient.ServerConfig(srv.name.ifBlank { "mcp" }, srv.url, srv.apiKey)
            try {
                val remote = mcpClient.listTools(cfg)
                for (rt in remote) {
                    out.add(McpRemoteTool(mcpClient, rt))
                }
            } catch (e: Exception) {
                // 连接失败时跳过该服务器
            }
        }
        mcpTools = out
    }

    private fun allTools(): List<AgentTool> {
        loadMcpTools()
        return all + mcpTools
    }

    fun list(): List<ApiTool> = allTools().map {
        ApiTool(
            type = "function",
            function = ApiFn(name = it.name, description = it.description, parameters = it.parameters)
        )
    }

    fun has(name: String): Boolean = allTools().any { it.name == name }

    suspend fun execute(name: String, argsJson: String): String {
        val tool = allTools().firstOrNull { it.name == name }
            ?: return "工具不存在：$name"
        val args = runCatching {
            JsonParser.parseString(argsJson.ifBlank { "{}" }).asJsonObject
        }.getOrElse { JsonObject() }
        return try {
            tool.run(args)
        } catch (e: Exception) {
            "工具执行失败：${e.message ?: e.javaClass.simpleName}"
        }
    }
}

private fun JsonObject.str(key: String, def: String = ""): String {
    val el = get(key) ?: return def
    return if (el.isJsonPrimitive) el.asString else def
}

private fun JsonObject.int(key: String, def: Int): Int {
    val el = get(key) ?: return def
    return runCatching { if (el.isJsonPrimitive) el.asInt else def }.getOrDefault(def)
}

// ---------------------------------------------------------------- calculator

class CalculatorTool : AgentTool {
    override val name = "calculator"
    override val description =
        "计算数学表达式，支持 + - * / % ^ 括号与 sqrt/abs/sin/cos/tan/log/ln/min/max 等函数。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "expression" to mapOf("type" to "string", "description" to "数学表达式，例如 (2+3)*4 或 sqrt(2)")
        ),
        "required" to listOf("expression")
    )

    override suspend fun run(args: JsonObject): String {
        val expr = args.str("expression").trim()
        if (expr.isEmpty()) return "缺少 expression 参数"
        return runCatching {
            val v = ExprParser(expr).parse()
            NumberFormat.format(v)
        }.getOrElse { "计算失败：${it.message}" }
    }
}

object NumberFormat {
    fun format(d: Double): String {
        if (d.isNaN()) return "NaN"
        if (d.isInfinite()) return if (d > 0) "∞" else "-∞"
        return if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            d.toLong().toString()
        } else {
            BigDecimal(d).round(MathContext(12)).stripTrailingZeros().toPlainString()
        }
    }
}

class ExprParser(private val s: String) {
    private var pos = 0

    fun parse(): Double {
        val v = expr()
        skip()
        if (pos < s.length) error("无法解析：${s.substring(pos).take(20)}")
        return v
    }

    private fun skip() {
        while (pos < s.length && s[pos].isWhitespace()) pos++
    }

    private fun eat(c: Char): Boolean {
        skip()
        if (pos < s.length && s[pos] == c) {
            pos++
            return true
        }
        return false
    }

    private fun expr(): Double {
        var v = term()
        while (true) {
            skip()
            when {
                eat('+') -> v += term()
                eat('-') -> v -= term()
                else -> return v
            }
        }
    }

    private fun term(): Double {
        var v = power()
        while (true) {
            skip()
            when {
                eat('*') -> v *= power()
                eat('/') -> {
                    val d = power()
                    if (d == 0.0) error("除数不能为 0")
                    v /= d
                }
                eat('%') -> {
                    val d = power()
                    if (d == 0.0) error("除数不能为 0")
                    v %= d
                }
                else -> return v
            }
        }
    }

    private fun power(): Double {
        var base = unary()
        skip()
        if (pos < s.length && s[pos] == '^') {
            pos++
            base = Math.pow(base, power())
        }
        return base
    }

    private fun unary(): Double {
        skip()
        return when {
            eat('-') -> -unary()
            eat('+') -> unary()
            else -> primary()
        }
    }

    private fun primary(): Double {
        skip()
        if (eat('(')) {
            val v = expr()
            if (!eat(')')) error("缺少右括号")
            return v
        }
        if (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) {
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
            // scientific notation: 1e-3
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                val save = pos
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                val digitsStart = pos
                while (pos < s.length && s[pos].isDigit()) pos++
                if (pos == digitsStart) pos = save
            }
            return s.substring(start, pos).toDoubleOrNull() ?: error("无效数字")
        }
        val start = pos
        while (pos < s.length && (s[pos].isLetter() || s[pos] == '_')) pos++
        val name = s.substring(start, pos).lowercase(Locale.ROOT)
        if (name.isEmpty()) error("表达式有误")
        skip()
        val args = mutableListOf<Double>()
        if (pos < s.length && s[pos] == '(') {
            pos++
            if (!eat(')')) {
                while (true) {
                    args += expr()
                    if (eat(')')) break
                    if (!eat(',')) error("缺少右括号或逗号")
                }
            }
        } else if (name in FUNCTIONS) {
            // sin 90 / sqrt 2 without parentheses
            args += unary()
        }
        if (name in FUNCTIONS) return apply(name, args)
        if (name in CONSTANTS) return CONSTANTS.getValue(name)
        error("未知标识符：$name")
    }

    private fun apply(name: String, args: List<Double>): Double {
        fun one(): Double = args.singleOrNull() ?: error("$name 需要 1 个参数")
        return when (name) {
            "sqrt" -> Math.sqrt(one())
            "abs" -> Math.abs(one())
            "sin" -> Math.sin(Math.toRadians(one()))
            "cos" -> Math.cos(Math.toRadians(one()))
            "tan" -> Math.tan(Math.toRadians(one()))
            "asin" -> Math.toDegrees(Math.asin(one()))
            "acos" -> Math.toDegrees(Math.acos(one()))
            "atan" -> Math.toDegrees(Math.atan(one()))
            "log" -> Math.log10(one())
            "ln" -> Math.log(one())
            "log2" -> Math.log(one()) / Math.log(2.0)
            "exp" -> Math.exp(one())
            "floor" -> Math.floor(one())
            "ceil" -> Math.ceil(one())
            "round" -> Math.round(one()).toDouble()
            "sign" -> Math.signum(one())
            "min" -> { val (a, b) = args.let { if (it.size == 2) it[0] to it[1] else error("min 需要 2 个参数") }; Math.min(a, b) }
            "max" -> { val (a, b) = args.let { if (it.size == 2) it[0] to it[1] else error("max 需要 2 个参数") }; Math.max(a, b) }
            "pow" -> { val (a, b) = args.let { if (it.size == 2) it[0] to it[1] else error("pow 需要 2 个参数") }; Math.pow(a, b) }
            "mod" -> { val (a, b) = args.let { if (it.size == 2) it[0] to it[1] else error("mod 需要 2 个参数") }; a % b }
            else -> error("未知函数：$name")
        }
    }

    companion object {
        private val FUNCTIONS = setOf(
            "sqrt", "abs", "sin", "cos", "tan", "asin", "acos", "atan",
            "log", "ln", "log2", "exp", "floor", "ceil", "round", "sign",
            "min", "max", "pow", "mod"
        )
        private val CONSTANTS = mapOf("pi" to Math.PI, "e" to Math.E, "tau" to Math.PI * 2)
    }
}

// ---------------------------------------------------------------- time

class TimeTool : AgentTool {
    override val name = "get_current_time"
    override val description = "获取当前日期与时间，可指定 IANA 时区（如 Asia/Shanghai）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "timezone" to mapOf("type" to "string", "description" to "IANA 时区名，省略则使用设备时区")
        )
    )

    override suspend fun run(args: JsonObject): String {
        val raw = args.str("timezone")
        val zone = if (raw.isBlank()) ZoneId.systemDefault()
        else runCatching { ZoneId.of(raw) }.getOrElse { ZoneId.systemDefault() }
        val now = ZonedDateTime.now(zone)
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss EEEE", Locale.CHINA)
        return "${fmt.format(now)}（${zone.id}）"
    }
}

// ---------------------------------------------------------------- web search (SearXNG)

class WebSearchTool(
    private val settings: SettingsRepository,
    private val http: OkHttpClient
) : AgentTool {
    override val name = "web_search"
    override val description = "联网搜索，返回标题、链接与摘要。适合查询实时信息。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "query" to mapOf("type" to "string", "description" to "搜索关键词"),
            "max_results" to mapOf("type" to "integer", "description" to "返回条数，默认 5，最多 10")
        ),
        "required" to listOf("query")
    )

    override suspend fun run(args: JsonObject): String {
        val q = args.str("query").trim()
        if (q.isEmpty()) return "缺少 query 参数"
        val limit = args.int("max_results", 5).coerceIn(1, 10)
        val base = settings.settings.value.searxngUrl.trim().trimEnd('/').ifEmpty { "https://searx.be" }
        val url = "$base/search?q=${URLEncoder.encode(q, "UTF-8")}&format=json&safesearch=0"
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Agentic/1.0 (Android)")
                .header("Accept", "application/json")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return "搜索失败：HTTP ${resp.code}"
                val raw = resp.body?.string().orEmpty()
                if (raw.trimStart().startsWith("<")) {
                    return "搜索服务返回了网页而不是 JSON：请在设置里换一个支持 format=json 的 SearXNG 实例。"
                }
                val obj = JsonParser.parseString(raw).asJsonObject
                val arr = obj.getAsJsonArray("results") ?: return "没有搜索结果。"
                if (arr.size() == 0) return "没有找到与“$q”相关的结果。"
                val sb = StringBuilder()
                for (i in 0 until minOf(limit, arr.size())) {
                    val r = arr[i].asJsonObject
                    sb.append("${i + 1}. ${r.get("title")?.asString ?: ""}\n")
                    sb.append("   ${r.get("url")?.asString ?: ""}\n")
                    val content = r.get("content")?.asString.orEmpty()
                    if (content.isNotBlank()) sb.append("   ${content.take(300)}\n")
                }
                if (sb.isEmpty()) "没有找到与“$q”相关的结果。" else sb.toString().trim()
            }
        } catch (e: Exception) {
            "搜索失败：${e.message ?: "网络错误"}"
        }
    }
}

// ---------------------------------------------------------------- read url

class ReadUrlTool(private val http: OkHttpClient) : AgentTool {
    override val name = "read_url"
    override val description = "读取网页正文（纯文本摘要），用于查看搜索结果的具体内容。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "url" to mapOf("type" to "string", "description" to "网页地址 http(s)://")
        ),
        "required" to listOf("url")
    )

    override suspend fun run(args: JsonObject): String {
        val url = args.str("url").trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) return "无效的网址：$url"
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android) Agentic/1.0")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return "读取失败：HTTP ${resp.code}"
                val raw = resp.body?.string().orEmpty()
                val text = HtmlText.fromHtml(raw)
                if (text.isBlank()) "页面没有可读文字。" else text.take(8000)
            }
        } catch (e: Exception) {
            "读取失败：${e.message ?: "网络错误"}"
        }
    }
}

object HtmlText {
    fun fromHtml(html: String): String {
        var s = html
        s = s.replace(Regex("(?is)<script.*?</script>"), " ")
        s = s.replace(Regex("(?is)<style.*?</style>"), " ")
        s = s.replace(Regex("(?is)<head.*?</head>"), " ")
        s = s.replace(Regex("(?is)<(br|/p|/div|/li|/h[1-6]|/tr)[^>]*>"), "\n")
        s = s.replace(Regex("(?s)<[^>]+>"), " ")
        s = s.replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
        s = s.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
        s = s.replace(Regex("\\n\\s*\\n+"), "\n")
        return s.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }
}
