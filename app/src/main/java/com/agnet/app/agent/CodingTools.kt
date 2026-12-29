package com.agnet.app.agent

import com.agnet.app.App
import com.agnet.app.dev.Shell
import com.google.gson.JsonObject
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

// ------------------------------------------------------------ helpers

private fun JsonObject.strArg(key: String, def: String = ""): String {
    val el = get(key) ?: return def
    return if (el.isJsonPrimitive) el.asString else def
}

private fun JsonObject.intArg(key: String, def: Int): Int {
    val el = get(key) ?: return def
    return runCatching { if (el.isJsonPrimitive) el.asInt else def }.getOrDefault(def)
}

private fun JsonObject.boolArg(key: String, def: Boolean): Boolean {
    val el = get(key) ?: return def
    return runCatching { if (el.isJsonPrimitive) el.asBoolean else def }.getOrDefault(def)
}

private fun humanSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1073741824.0)
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1048576.0)
    bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/** 可访问的根目录：默认工作区 + 用户设置的工作目录。 */
private fun App.rootDirs(): List<File> =
    listOf(workspace, workDir()).map { it.canonicalFile }.distinct()

/** 当前工作目录（相对路径的基准）。 */
private fun App.wsDir(): File = workDir().apply { mkdirs() }

/** Resolve [path] inside the allowed roots; throws if it escapes them. */
private fun App.resolveWs(path: String): File {
    val roots = rootDirs()
    val base = wsDir().canonicalFile
    val raw = path.trim().ifEmpty { "." }
    val target = if (File(raw).isAbsolute) File(raw) else File(base, raw)
    val canon = target.canonicalFile
    val ok = roots.any { canon.path == it.path || canon.path.startsWith(it.path + File.separator) }
    if (!ok) throw IllegalArgumentException("路径超出允许的工作目录：$path")
    return canon
}

private fun App.relPath(file: File): String {
    val prefix = wsDir().canonicalPath + File.separator
    val p = file.canonicalPath
    return if (p.startsWith(prefix)) p.removePrefix(prefix) else p
}

private fun isProbablyBinary(file: File): Boolean {
    return runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(4096)
            val n = input.read(head)
            for (i in 0 until n) if (head[i] == 0.toByte()) return true
        }
        false
    }.getOrDefault(false)
}

private val SKIP_DIRS = setOf(
    ".git", "node_modules", "__pycache__", ".gradle", "build", ".idea", "dist", "target",
    "venv", ".venv", ".next", ".cache"
)

// ------------------------------------------------------------ file tools

class ListDirTool(private val app: App) : AgentTool {
    override val name = "list_dir"
    override val description = "列出工作区中某个目录下的文件和文件夹（含大小）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "path" to mapOf("type" to "string", "description" to "目录路径（相对工作区），省略为根目录")
        )
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val dir = app.resolveWs(args.strArg("path"))
        if (!dir.exists()) return@withContext "目录不存在：${app.relPath(dir)}"
        if (!dir.isDirectory) return@withContext "不是目录：${app.relPath(dir)}"
        val entries = dir.listFiles()?.sortedBy { it.name } ?: emptyList()
        if (entries.isEmpty()) return@withContext "（空目录）${app.relPath(dir)}"
        val sb = StringBuilder("目录 ${app.relPath(dir)}：\n")
        var count = 0
        for (f in entries) {
            if (count++ >= 300) {
                sb.append("…（条目过多，已截断）\n")
                break
            }
            sb.append(if (f.isDirectory) "[DIR]  " else "[FILE] ")
            sb.append(f.name)
            if (!f.isDirectory) sb.append("  ").append(humanSize(f.length()))
            sb.append('\n')
        }
        sb.toString()
    }
}

class ReadFileTool(private val app: App) : AgentTool {
    override val name = "read_file"
    override val description = "读取工作区中的文本文件（带行号）。大文件可用 start_line / max_lines 分段读取。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "path" to mapOf("type" to "string", "description" to "文件路径（相对工作区）"),
            "start_line" to mapOf("type" to "integer", "description" to "从第几行开始（从 1 起），默认 1"),
            "max_lines" to mapOf("type" to "integer", "description" to "最多读取多少行，默认 400")
        ),
        "required" to listOf("path")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val file = app.resolveWs(args.strArg("path"))
        if (!file.exists()) return@withContext "文件不存在：${app.relPath(file)}"
        if (file.isDirectory) return@withContext "这是目录，请用 list_dir：${app.relPath(file)}"
        if (file.length() > 5L * 1024 * 1024) {
            return@withContext "文件太大（${humanSize(file.length())}），请用 execute_shell 读取，或在代码里分段读取"
        }
        val start = args.intArg("start_line", 1).coerceAtLeast(1)
        val maxLines = args.intArg("max_lines", 400).coerceIn(1, 2000)
        val lines = runCatching { file.readLines() }.getOrElse {
            return@withContext "读取失败：${it.message}"
        }
        val slice = lines.drop(start - 1).take(maxLines)
        if (slice.isEmpty()) return@withContext "（没有内容，文件共 ${lines.size} 行）"
        val sb = StringBuilder()
        sb.append("文件 ${app.relPath(file)}（共 ${lines.size} 行，显示第 $start 行起的 ${slice.size} 行）：\n")
        slice.forEachIndexed { i, line -> sb.append(start + i).append(": ").append(line).append('\n') }
        val remain = lines.size - (start - 1 + slice.size)
        if (remain > 0) sb.append("…还有 $remain 行未显示（用 start_line 继续读）")
        sb.toString()
    }
}

class WriteFileTool(private val app: App) : AgentTool {
    override val name = "write_file"
    override val description = "在工作区创建或覆盖写入文本文件；append=true 时追加到末尾。会自动创建上级目录。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "path" to mapOf("type" to "string", "description" to "文件路径（相对工作区）"),
            "content" to mapOf("type" to "string", "description" to "要写入的完整文本内容"),
            "append" to mapOf("type" to "boolean", "description" to "是否追加到文件末尾，默认 false（覆盖）")
        ),
        "required" to listOf("path", "content")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val file = app.resolveWs(args.strArg("path"))
        if (file.isDirectory) return@withContext "目标是一个目录：${app.relPath(file)}"
        val content = args.strArg("content")
        if (content.length > 2_000_000) {
            return@withContext "内容太大（${content.length} 字符），请分块写入（多次 write_file，append=true）"
        }
        val append = args.boolArg("append", false)
        runCatching {
            file.parentFile?.mkdirs()
            FileOutputStream(file, append).use { it.write(content.toByteArray(Charsets.UTF_8)) }
        }.getOrElse { return@withContext "写入失败：${it.message}" }
        "${if (append) "已追加" else "已写入"} ${app.relPath(file)}（${content.length} 字符，当前 ${humanSize(file.length())}）"
    }
}

class DeleteFileTool(private val app: App) : AgentTool {
    override val name = "delete_file"
    override val description = "删除工作区中的文件或目录（目录会递归删除）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf("path" to mapOf("type" to "string", "description" to "要删除的路径（相对工作区）")),
        "required" to listOf("path")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val raw = args.strArg("path").trim()
        if (raw.isBlank() || raw == ".") return@withContext "缺少 path 参数"
        val file = app.resolveWs(raw)
        if (app.rootDirs().any { it == file }) return@withContext "不能删除工作目录根目录"
        if (!file.exists()) return@withContext "不存在：${app.relPath(file)}"
        val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
        if (ok) "已删除 ${app.relPath(file)}" else "删除失败：${app.relPath(file)}"
    }
}

class MoveFileTool(private val app: App) : AgentTool {
    override val name = "move_file"
    override val description = "移动或重命名工作区中的文件/目录。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "from" to mapOf("type" to "string", "description" to "源路径（相对工作区）"),
            "to" to mapOf("type" to "string", "description" to "目标路径（相对工作区）")
        ),
        "required" to listOf("from", "to")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val from = app.resolveWs(args.strArg("from"))
        val to = app.resolveWs(args.strArg("to"))
        if (!from.exists()) return@withContext "源路径不存在：${app.relPath(from)}"
        if (from == to) return@withContext "源和目标是同一个路径"
        to.parentFile?.mkdirs()
        if (to.exists()) {
            if (to.isDirectory) to.deleteRecursively() else to.delete()
        }
        val ok = from.renameTo(to)
        if (ok) "已移动 ${app.relPath(from)} → ${app.relPath(to)}" else "移动失败"
    }
}

class MakeDirTool(private val app: App) : AgentTool {
    override val name = "make_dir"
    override val description = "在工作区创建目录（含上级目录）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf("path" to mapOf("type" to "string", "description" to "目录路径（相对工作区）")),
        "required" to listOf("path")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val dir = app.resolveWs(args.strArg("path"))
        if (dir.exists() && dir.isDirectory) return@withContext "目录已存在：${app.relPath(dir)}"
        if (dir.mkdirs()) "已创建目录 ${app.relPath(dir)}" else "创建失败：${app.relPath(dir)}"
    }
}

class SearchFilesTool(private val app: App) : AgentTool {
    override val name = "search_files"
    override val description = "在工作区递归搜索：默认按文本内容查找，filename_only=true 时按文件名查找；regex=true 时把 query 当正则。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "query" to mapOf("type" to "string", "description" to "要搜索的文本 / 正则 / 文件名关键词"),
            "path" to mapOf("type" to "string", "description" to "搜索起点目录（相对工作区），默认整个工作区"),
            "regex" to mapOf("type" to "boolean", "description" to "是否按正则匹配，默认 false"),
            "filename_only" to mapOf("type" to "boolean", "description" to "只匹配文件名，默认 false（搜索文件内容）"),
            "max_results" to mapOf("type" to "integer", "description" to "最多返回条数，默认 40，最大 200")
        ),
        "required" to listOf("query")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val query = args.strArg("query")
        if (query.isEmpty()) return@withContext "缺少 query 参数"
        val root = app.resolveWs(args.strArg("path"))
        if (!root.exists()) return@withContext "路径不存在：${app.relPath(root)}"
        val regex = args.boolArg("regex", false)
        val filenameOnly = args.boolArg("filename_only", false)
        val maxResults = args.intArg("max_results", 40).coerceIn(1, 200)
        val pattern = if (regex) runCatching { Regex(query) }.getOrElse {
            return@withContext "正则表达式无效：${it.message}"
        } else null
        val needle = if (regex) null else query.lowercase()

        fun matches(text: String): Boolean =
            if (regex) pattern!!.containsMatchIn(text) else text.lowercase().contains(needle!!)

        val sb = StringBuilder()
        var results = 0
        var scanned = 0
        val files = if (root.isFile) sequenceOf(root)
        else root.walkTopDown().onEnter { it.name !in SKIP_DIRS }.filter { it.isFile }
        for (file in files) {
            if (results >= maxResults || scanned >= 5000) break
            scanned++
            if (filenameOnly) {
                if (matches(file.name)) {
                    results++
                    sb.append(app.relPath(file)).append('\n')
                }
                continue
            }
            if (file.length() > 1_000_000 || isProbablyBinary(file)) continue
            val lines = runCatching { file.readLines() }.getOrNull() ?: continue
            for ((idx, line) in lines.withIndex()) {
                if (matches(line)) {
                    results++
                    sb.append(app.relPath(file)).append(':').append(idx + 1).append(": ")
                        .append(line.take(240).trim()).append('\n')
                    if (results >= maxResults) break
                }
            }
        }
        if (results == 0) "没有找到匹配「$query」的结果"
        else "共找到 $results 条结果（最多显示 $maxResults 条）：\n$sb"
    }
}

// ------------------------------------------------------------ shell + rootfs tools

class ShellTool(private val app: App) : AgentTool {
    override val name = "execute_shell"
    override val description =
        "在 proot Linux 环境（用户安装的默认 rootfs）中执行 shell 命令，返回退出码、耗时与输出。" +
            "工作目录在该环境中挂载为 /root/workspace 且是默认工作目录，可运行 python3、node、git、gcc、apt/apk 等。" +
            "如果 git 不存在，可以先安装（Alpine: apk add git；Ubuntu: apt-get update && apt-get install -y git）。" +
            "使用前用户需要在 App 的「工作区」页面下载安装 rootfs。" +
            "长命令（apt install / pip install / 编译等耗时操作）用 background=true 后台执行，立即返回 job_id；" +
            "需要等它完成后继续后续步骤时，调用 wait_bg(job_id) 阻塞等待（结束后自动继续），或随时用 check_bg 查进度。" +
            "用 commands 数组可一次顺序执行多条独立命令（每条独立返回结果，适合批量操作）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "command" to mapOf("type" to "string", "description" to "要执行的单条 shell 命令"),
            "commands" to mapOf(
                "type" to "array",
                "items" to mapOf("type" to "string"),
                "description" to "要顺序执行的多条 shell 命令（与 command 二选一；全部执行后合并返回）"
            ),
            "timeout_sec" to mapOf("type" to "integer", "description" to "超时秒数，默认 120，最大 600"),
            "background" to mapOf("type" to "boolean", "description" to "true = 后台执行，立即返回 job_id 和日志路径，不阻塞；适合 apt/pip install 等耗时命令。完成后用 check_bg 查结果")
        ),
        "required" to emptyList<String>()
    )

    override suspend fun run(args: JsonObject): String {
        val timeout = args.intArg("timeout_sec", 120).coerceIn(1, 600)
        val background = args.boolArg("background", false)
        val active = app.settings.settings.value.activeRoot
        val rootfs = if (active.isNotBlank()) app.rootfs.rootDir(active) else null
        if (rootfs == null || !rootfs.isDirectory) {
            val installed = app.rootfs.list(active)
            return if (installed.isEmpty()) {
                "还没有安装 Linux 环境（rootfs）。请让用户在 App 的「工作区」页面下载并安装一个 rootfs" +
                    "（Alpine 约 4MB，Ubuntu 约 30MB）后再执行命令。"
            } else {
                "还没有把某个 rootfs 设为默认。请让用户在 App 的「工作区」页面把 " +
                    installed.joinToString("、") { it.name } + " 设为默认。"
            }
        }
        if (Shell.runtime(app) == null) {
            return "内置容器运行时在当前设备不可用（需要 arm64 设备）。"
        }

        // 多命令模式：顺序执行，合并结果
        val cmdsEl = args.get("commands")
        if (cmdsEl != null && cmdsEl.isJsonArray) {
            val arr = cmdsEl.asJsonArray
            val cmds = (0 until arr.size()).map { arr.get(it).asString }.filter { it.isNotBlank() }
            if (cmds.isEmpty()) return "commands 数组为空"
            val sb = StringBuilder()
            for ((i, cmd) in cmds.withIndex()) {
                sb.append("━━━ [${i + 1}/${cmds.size}] $cmd\n")
                val r = Shell.runProot(app, rootfs, app.wsDir(), cmd, timeout)
                sb.append(r.render(8000)).append("\n")
            }
            return sb.toString().trim()
        }

        val command = args.strArg("command").trim()
        if (command.isEmpty()) return "缺少 command 或 commands 参数"
        if (background) {
            // 后台模式：子 shell 包裹命令，输出写日志，立即返回 job_id + pid
            val jobId = "bg_" + System.currentTimeMillis().toString(36)
            val logFile = "/root/workspace/.bg/$jobId.log"
            val pidFile = "/root/workspace/.bg/$jobId.pid"
            val bgCmd = "mkdir -p /root/workspace/.bg; (" + command + ") > " +
                logFile + " 2>&1 & echo \$! > " + pidFile + "; cat " + pidFile
            val result = Shell.runProot(app, rootfs, app.wsDir(), bgCmd, 10)
            val pid = result.stdout.trim()
            return "后台任务已启动（job=$jobId, pid=$pid）\n" +
                "命令: $command\n" +
                "日志: $logFile\n" +
                "用 check_bg(job_id=\"$jobId\") 查进度/结果。"
        }
        val result = Shell.runProot(app, rootfs, app.wsDir(), command, timeout)
        return result.render(16000)
    }
}

class CheckBgTool(private val app: App) : AgentTool {
    override val name = "check_bg"
    override val description =
        "查看后台命令的进度和结果。用 execute_shell(background=true) 启动后，用本工具查 job_id 对应的进程是否结束、读取输出日志。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "job_id" to mapOf("type" to "string", "description" to "execute_shell background 返回的 job_id"),
            "tail" to mapOf("type" to "integer", "description" to "读取日志最后 N 行，默认 40")
        ),
        "required" to listOf("job_id")
    )

    override suspend fun run(args: JsonObject): String {
        val jobId = args.strArg("job_id").trim()
        if (jobId.isEmpty()) return "缺少 job_id 参数"
        val tail = args.intArg("tail", 40)
        val active = app.settings.settings.value.activeRoot
        val rootfs = if (active.isNotBlank()) app.rootfs.rootDir(active) else null
        if (rootfs == null || !rootfs.isDirectory) return "rootfs 不可用"
        if (Shell.runtime(app) == null) return "容器运行时不可用"
        val logFile = "/root/workspace/.bg/$jobId.log"
        val pidFile = "/root/workspace/.bg/$jobId.pid"
        // 检查后台进程是否存活 + 读日志尾部（\$ 在 Kotlin 里产生字面 $，供 shell 解释）
        val checkCmd = "if [ -f '" + pidFile + "' ] && kill -0 \$(cat '" + pidFile + "') 2>/dev/null" +
            "; then echo RUNNING; else echo DONE; fi" +
            "; echo ---LOG---" +
            "; tail -" + tail + " '" + logFile + "' 2>/dev/null || echo '(无日志)'" +
            "; echo ---END---"
        val result = Shell.runProot(app, rootfs, app.wsDir(), checkCmd, 30)
        val status = if (result.stdout.contains("RUNNING")) "RUNNING" else "DONE"
        val log = result.stdout
            .substringAfter("---LOG---", "")
            .substringBefore("---END---", "")
            .trim()
        return when (status) {
            "RUNNING" -> "任务 $jobId 仍在运行中。最近输出:\n$log"
            "DONE" -> "任务 $jobId 已完成。输出:\n$log"
            else -> "任务 $jobId 状态未知。输出:\n$log"
        }
    }
}

/**
 * 阻塞等待后台任务结束（每 10 秒轮询一次，最长 [maxWaitSec]），
 * 让 agent 在同一轮对话里"任务结束后自动继续"，不必让用户手动发消息唤醒。
 */
class WaitBgTool(private val app: App) : AgentTool {
    override val name = "wait_bg"
    override val description =
        "阻塞等待后台命令结束，然后返回其最终输出。" +
            "用 execute_shell(background=true) 启动 apt/pip install 等耗时任务后，" +
            "调用本工具等待其完成再继续后续步骤（不需要用户手动干预）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "job_id" to mapOf("type" to "string", "description" to "execute_shell background 返回的 job_id"),
            "max_wait_sec" to mapOf("type" to "integer", "description" to "最多等待秒数，默认 600，最大 1800；到限任务仍在跑则返回当前进度")
        ),
        "required" to listOf("job_id")
    )

    override suspend fun run(args: JsonObject): String {
        val jobId = args.strArg("job_id").trim()
        if (jobId.isEmpty()) return "缺少 job_id 参数"
        val maxWait = args.intArg("max_wait_sec", 600).coerceIn(30, 1800)
        val active = app.settings.settings.value.activeRoot
        val rootfs = if (active.isNotBlank()) app.rootfs.rootDir(active) else null
        if (rootfs == null || !rootfs.isDirectory) return "rootfs 不可用"
        if (Shell.runtime(app) == null) return "容器运行时不可用"
        val logFile = "/root/workspace/.bg/$jobId.log"
        val pidFile = "/root/workspace/.bg/$jobId.pid"

        val probe = "if [ -f '" + pidFile + "' ] && kill -0 \$(cat '" + pidFile + "') 2>/dev/null" +
            "; then echo ALIVE; else echo GONE; fi"

        val deadline = System.currentTimeMillis() + maxWait * 1000L
        var alive = true
        while (System.currentTimeMillis() < deadline) {
            val r = Shell.runProot(app, rootfs, app.wsDir(), probe, 20)
            alive = r.stdout.contains("ALIVE")
            if (!alive) break
            kotlinx.coroutines.delay(10_000)
        }
        // 最终读日志尾部
        val final = Shell.runProot(
            app, rootfs, app.wsDir(),
            "tail -80 '$logFile' 2>/dev/null || echo '(无日志)'", 20
        )
        val log = final.stdout.trim()
        return if (alive) {
            "任务 $jobId 在 ${maxWait}s 内仍未结束，最新输出:\n$log\n可用 wait_bg 再次等待或用 check_bg 查看。"
        } else {
            "任务 $jobId 已结束，最后输出:\n$log"
        }
    }
}

/**
 * 把 workspace 里的文件发到手机「下载」目录（MediaStore，API 29+ 免权限），
 * 并弹一条系统通知告诉用户。AI 构建完 APK / 图片 / 文档后调它交付给用户。
 */
class SendFileTool(private val app: App) : AgentTool {
    override val name = "send_file"
    override val description =
        "把 workspace 里的文件（如构建出的 .apk、图片、文档等）发到手机「下载」目录，" +
            "并弹系统通知提醒用户。文件路径用 workspace 相对路径（如 apk/app-release.apk）。"
    override val parameters = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "path" to mapOf("type" to "string", "description" to "workspace 相对路径，如 apk/app-release.apk"),
            "label" to mapOf("type" to "string", "description" to "通知里显示的简短说明（可选）")
        ),
        "required" to listOf("path")
    )

    override suspend fun run(args: JsonObject): String = withContext(Dispatchers.IO) {
        val rel = args.strArg("path").trim()
        if (rel.isEmpty()) return@withContext "缺少 path 参数"
        val label = args.strArg("label", "").trim()
        val file = try { app.resolveWs(rel) } catch (e: Exception) {
            return@withContext "路径无效：${e.message}"
        }
        if (!file.isFile) return@withContext "文件不存在：$rel"

        val ctx = app.applicationContext
        val destName = file.name

        // 写到 app 专属外部目录（所有 API 级别免权限）
        val dir = ctx.getExternalFilesDir(null)?.apply { mkdirs() }
            ?: File(ctx.filesDir, "sent").apply { mkdirs() }
        val dest = File(dir, destName)
        file.copyTo(dest, overwrite = true)
        val sentTo = dest.absolutePath

        // 弹通知
        postNotification(ctx, destName, if (label.isNotEmpty()) label else "已收到：$destName")
        "已发送 $rel → $sentTo（${humanSize(file.length())}），通知已弹出。"
    }

    private fun postNotification(ctx: Context, fileName: String, text: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "agnet_sent"
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(channelId, "Agentic 文件送达", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
        val pi = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, com.agnet.app.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, channelId)
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setContentTitle("Agentic：$fileName")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(fileName.hashCode(), n) }
    }
}
class ListRootsTool(private val app: App) : AgentTool {
    override val name = "list_roots"
    override val description = "列出已安装的 Linux rootfs（名称、大小）以及当前默认使用的 rootfs。"
    override val parameters = mapOf("type" to "object", "properties" to emptyMap<String, Any?>())

    override suspend fun run(args: JsonObject): String {
        val active = app.settings.settings.value.activeRoot
        val roots = app.rootfs.list(active)
        if (roots.isEmpty()) return "还没有安装任何 rootfs。需要用户在 App 的「工作区」页面下载安装。"
        val sb = StringBuilder("已安装的 rootfs：\n")
        roots.forEach { r ->
            sb.append("- ").append(r.name).append("（").append(r.label).append("，")
                .append(humanSize(r.sizeBytes)).append("）")
            if (r.active) sb.append("  ← 当前默认")
            sb.append('\n')
        }
        sb.append("当前默认：").append(active.ifBlank { "未设置" })
        return sb.toString()
    }
}
