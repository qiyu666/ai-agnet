package com.example.agnet.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.regex.Pattern

/** Search file contents and names under a directory. */
object SearchTool : Tool {
    override val name = "search_files"
    override val description = "在目录中搜索文件内容或文件名（正则）。返回匹配的文件和行号。"
    override val parameters = Schema.obj(
        required = listOf("query"),
        "query" to Schema.string("搜索字符串（regex=true 时按正则解释）"),
        "path" to Schema.string("搜索根目录，省略=工作目录"),
        "regex" to Schema.bool("是否按正则解释，默认 false"),
        "name_only" to Schema.bool("只搜索文件名，默认 false"),
        "max_results" to Schema.int("最多返回条数，默认 50")
    )

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
        withContext(Dispatchers.IO) {
            val query = Args.str(args, "query")?.trim().orEmpty()
            if (query.isEmpty()) return@withContext ToolOutput("query 不能为空", true)
            val root = Args.str(args, "path")?.let {
                val f = File(it)
                if (f.isAbsolute) f else File(ctx.workDir, it)
            } ?: File(ctx.workDir)
            if (!root.exists()) return@withContext ToolOutput("路径不存在: ${root.absolutePath}", true)
            val useRegex = Args.bool(args, "regex", false)
            val nameOnly = Args.bool(args, "name_only", false)
            val maxResults = Args.int(args, "max_results", 50).coerceIn(1, 500)

            val pattern = runCatching {
                if (useRegex) Pattern.compile(query, Pattern.CASE_INSENSITIVE)
                else Pattern.compile(Pattern.quote(query), Pattern.CASE_INSENSITIVE)
            }.getOrElse { return@withContext ToolOutput("无效正则: ${it.message}", true) }

            val results = mutableListOf<String>()
            var visited = 0
            val maxFiles = 4000

            fun walk(dir: File) {
                if (results.size >= maxResults || visited > maxFiles) return
                val children = dir.listFiles() ?: return
                for (c in children) {
                    if (results.size >= maxResults || visited > maxFiles) return
                    if (c.name.startsWith(".git") || c.name == "node_modules") continue
                    visited++
                    if (c.isDirectory) {
                        walk(c)
                    } else {
                        val fileName = c.name
                        if (nameOnly) {
                            if (pattern.matcher(fileName).find()) {
                                results.add("${c.absolutePath}")
                            }
                        } else {
                            val size = c.length()
                            if (size > 2_000_000) continue
                            runCatching {
                                c.bufferedReader().useLines { lines ->
                                    var no = 0
                                    for (line in lines) {
                                        no++
                                        if (pattern.matcher(line).find()) {
                                            val snippet = line.take(200)
                                            results.add("${c.absolutePath}:$no: $snippet")
                                            if (results.size >= maxResults) break
                                        }
                                        if (no > 200_000) break
                                    }
                                }
                            }
                        }
                    }
                }
            }
            walk(root)

            if (results.isEmpty()) ToolOutput("未找到匹配: $query")
            else ToolOutput("找到 ${results.size} 条匹配（根: ${root.absolutePath}）:\n" + results.joinToString("\n"))
        }
}
