package com.example.agnet.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * File tools: read / write / delete / list / move / mkdir.
 * Relative paths resolve against the configured work dir; absolute paths are respected.
 */
object FileTools {

    private fun resolve(path: String, ctx: ToolContext): File {
        val p = path.trim()
        if (p.isEmpty()) throw IllegalArgumentException("path 不能为空")
        if (p == "~" || p.startsWith("~/")) {
            val home = ctx.appContext.filesDir.absolutePath
            return File(if (p == "~") home else home + p.removePrefix("~"))
        }
        val f = File(p)
        return if (f.isAbsolute) f else File(ctx.workDir, p)
    }

    val read: Tool = object : Tool {
        override val name = "read_file"
        override val description = "读取文本文件内容，可带行号。返回结果包含行号，便于后续编辑。"
        override val parameters = Schema.obj(
            required = listOf("path"),
            "path" to Schema.string("文件路径，绝对路径或相对工作目录"),
            "offset" to Schema.int("起始行号（1 表示第一行，省略=从头）"),
            "limit" to Schema.int("最多读取行数（默认 400）")
        )

        override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
            withContext(Dispatchers.IO) {
                val path = Args.str(args, "path")!!
                val offset = Args.int(args, "offset", 1).coerceAtLeast(1)
                val limit = Args.int(args, "limit", 400).coerceIn(1, 4000)
                val file = resolve(path, ctx)
                if (!file.exists()) return@withContext ToolOutput("文件不存在: ${file.absolutePath}", true)
                if (file.isDirectory) return@withContext ToolOutput("这是目录，不是文件: ${file.absolutePath}", true)
                val lines = file.readLines()
                if (lines.isEmpty()) return@withContext ToolOutput("(空文件) ${file.absolutePath}")
                val end = minOf(lines.size, offset - 1 + limit)
                val sb = StringBuilder()
                sb.append("文件: ").append(file.absolutePath)
                    .append("  (共 ").append(lines.size).append(" 行, 显示 ")
                    .append(offset).append("-").append(end).append(")\n")
                for (i in (offset - 1) until end) {
                    sb.append((i + 1).toString().padStart(5)).append(" | ").append(lines[i]).append('\n')
                }
                if (end < lines.size) sb.append("... 还有 ").append(lines.size - end).append(" 行\n")
                ToolOutput(sb.toString())
            }
    }

    val write: Tool = object : Tool {
        override val name = "write_file"
        override val description = "创建或覆盖写入文本文件；append=true 时追加。会自动创建父目录。"
        override val parameters = Schema.obj(
            required = listOf("path", "content"),
            "path" to Schema.string("文件路径"),
            "content" to Schema.string("要写入的文本内容"),
            "append" to Schema.bool("是否追加到末尾，默认 false（覆盖）")
        )

        override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
            withContext(Dispatchers.IO) {
                val path = Args.str(args, "path")!!
                val content = Args.str(args, "content", "")!!
                val append = Args.bool(args, "append", false)
                val file = resolve(path, ctx)
                if (file.isDirectory) return@withContext ToolOutput("目标是目录，无法写入: ${file.absolutePath}", true)
                file.parentFile?.mkdirs()
                if (append) file.appendText(content) else file.writeText(content)
                ToolOutput("${if (append) "已追加" else "已写入"} ${file.absolutePath} (${content.length} 字符)")
            }
    }

    val delete: Tool = object : Tool {
        override val name = "delete_file"
        override val description = "删除文件或目录。删除目录需 recursive=true。"
        override val parameters = Schema.obj(
            required = listOf("path"),
            "path" to Schema.string("要删除的路径"),
            "recursive" to Schema.bool("是否递归删除目录，默认 false")
        )

        override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
            withContext(Dispatchers.IO) {
                val file = resolve(Args.str(args, "path")!!, ctx)
                if (!file.exists()) return@withContext ToolOutput("路径不存在: ${file.absolutePath}", true)
                val recursive = Args.bool(args, "recursive", false)
                val ok = if (file.isDirectory) {
                    if (!recursive) return@withContext ToolOutput("是目录，需要 recursive=true: ${file.absolutePath}", true)
                    file.deleteRecursively()
                } else file.delete()
                ToolOutput(if (ok) "已删除: ${file.absolutePath}" else "删除失败: ${file.absolutePath}", !ok)
            }
    }

    val list: Tool = object : Tool {
        override val name = "list_dir"
        override val description = "列目录内容，返回名称、类型、大小。默认显示隐藏文件。"
        override val parameters = Schema.obj(
            required = emptyList(),
            "path" to Schema.string("目录路径，省略=工作目录"),
            "show_hidden" to Schema.bool("是否显示隐藏文件，默认 true")
        )

        override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
            withContext(Dispatchers.IO) {
                val file = resolve(Args.str(args, "path", ".")!!, ctx)
                if (!file.exists()) return@withContext ToolOutput("目录不存在: ${file.absolutePath}", true)
                if (!file.isDirectory) return@withContext ToolOutput("不是目录: ${file.absolutePath}", true)
                val showHidden = Args.bool(args, "show_hidden", true)
                val children = file.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                    ?: return@withContext ToolOutput("无法读取目录: ${file.absolutePath}", true)
                val sb = StringBuilder()
                sb.append("目录: ").append(file.absolutePath).append(" (").append(children.size).append(" 项)\n")
                for (c in children) {
                    if (!showHidden && c.name.startsWith(".")) continue
                    sb.append(if (c.isDirectory) "[DIR]  " else "[FILE] ")
                    sb.append(c.name)
                    if (!c.isDirectory) sb.append("  (").append(c.length()).append(" bytes)")
                    sb.append('\n')
                }
                ToolOutput(sb.toString())
            }
    }

    val move: Tool = object : Tool {
        override val name = "move_file"
        override val description = "移动或重命名文件/目录。"
        override val parameters = Schema.obj(
            required = listOf("from", "to"),
            "from" to Schema.string("源路径"),
            "to" to Schema.string("目标路径")
        )

        override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput =
            withContext(Dispatchers.IO) {
                val from = resolve(Args.str(args, "from")!!, ctx)
                val to = resolve(Args.str(args, "to")!!, ctx)
                if (!from.exists()) return@withContext ToolOutput("源路径不存在: ${from.absolutePath}", true)
                to.parentFile?.mkdirs()
                val ok = from.renameTo(to)
                ToolOutput(if (ok) "已移动: ${from.absolutePath} -> ${to.absolutePath}" else "移动失败", !ok)
            }
    }

    val mkdir: Tool = object : Tool {
        override val name = "make_dir"
        override val description = "创建目录（含父目录）。"
        override val parameters = Schema.obj(
            required = listOf("path"),
            "path" to Schema.string("目录路径")
        )

        override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput {
            val file = resolve(Args.str(args, "path")!!, ctx)
            val ok = file.mkdirs() || file.isDirectory
            return ToolOutput(if (ok) "目录已就绪: ${file.absolutePath}" else "创建目录失败: ${file.absolutePath}", !ok)
        }
    }

    val all: List<Tool> = listOf(read, write, delete, list, move, mkdir)
}
