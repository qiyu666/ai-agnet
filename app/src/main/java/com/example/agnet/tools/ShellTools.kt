package com.example.agnet.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Captured output of a shell command. */
data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean,
    val durationMs: Long,
    val command: String
) {
    /** Compact text block suitable for feeding back to the LLM. */
    fun render(maxChars: Int): String {
        val sb = StringBuilder()
        sb.append("$ ").append(command).append('\n')
        sb.append("exit=").append(exitCode)
        if (timedOut) sb.append(" (TIMEOUT)")
        sb.append("  ").append(durationMs).append("ms\n")
        if (stdout.isNotBlank()) sb.append(stdout.trimEnd()).append('\n')
        if (stderr.isNotBlank()) sb.append("[stderr]\n").append(stderr.trimEnd()).append('\n')
        if (stdout.isBlank() && stderr.isBlank()) sb.append("(无输出)\n")
        return if (sb.length > maxChars) sb.substring(0, maxChars) + "\n... (输出已截断)" else sb.toString()
    }
}

/**
 * Runs shell commands. Works as a normal Android app (sh) and, when the configured shell
 * points at a proot environment (e.g. Termux proot-distro), executes inside it.
 */
object ShellExecutor {

    private val fallbacks = listOf("/system/bin/sh", "/bin/sh")

    fun pickShell(preferred: String): String =
        if (preferred.isNotBlank() && File(preferred).canExecute()) preferred
        else fallbacks.firstOrNull { File(it).canExecute() } ?: "sh"

    suspend fun run(
        command: String,
        shell: String,
        cwd: File,
        timeoutSec: Int = 60,
        prootRootfs: String = "",
        prootBinary: String = "proot"
    ): ShellResult =
        withContext(Dispatchers.IO) {
            val t0 = System.currentTimeMillis()
            val useProot = prootRootfs.isNotBlank()
            // Inside proot the shell path must resolve in the guest filesystem, not the host.
            val sh = if (useProot) shell.ifBlank { "bash" } else pickShell(shell)
            if (useProot && !File(prootRootfs).isDirectory) {
                return@withContext ShellResult(
                    127, "", "proot rootfs 不存在: $prootRootfs", false, 0, command
                )
            }
            val argv: List<String> = if (useProot) {
                listOf(
                    prootBinary.ifBlank { "proot" },
                    "-r", prootRootfs,
                    "-0",
                    "-b", "/dev", "-b", "/proc", "-b", "/sys",
                    "-w", "/root",
                    sh, "-c", command
                )
            } else {
                listOf(sh, "-c", command)
            }
            val proc = try {
                ProcessBuilder(argv)
                    .directory(if (cwd.isDirectory) cwd else File("/"))
                    .start()
            } catch (e: Exception) {
                return@withContext ShellResult(127, "", "无法启动 shell($sh): ${e.message}", false, 0, command)
            }

            val out = StringBuilder()
            val err = StringBuilder()
            val t1 = thread { runCatching { proc.inputStream.bufferedReader().forEachLine { out.appendLine(it) } } }
            val t2 = thread { runCatching { proc.errorStream.bufferedReader().forEachLine { err.appendLine(it) } } }

            val finished = proc.waitFor(timeoutSec.coerceIn(1, 600).toLong(), TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                runCatching { proc.waitFor(2, TimeUnit.SECONDS) }
            }
            runCatching { t1.join(1500); t2.join(1500) }
            val code = if (finished) proc.exitValue() else -1
            ShellResult(
                exitCode = code,
                stdout = out.toString(),
                stderr = err.toString(),
                timedOut = !finished,
                durationMs = System.currentTimeMillis() - t0,
                command = command
            )
        }
}

/** Tool: execute_shell — run a command with captured output. */
object ShellTool : Tool {
    override val name = "execute_shell"
    override val description =
        "在终端执行 shell 命令并返回 stdout/stderr/退出码。若设置里配置了 proot rootfs 并传 proot=true，将用 proot 执行（模拟 root）。"
    override val parameters = Schema.obj(
        required = listOf("command"),
        "command" to Schema.string("要执行的 shell 命令"),
        "timeout_sec" to Schema.int("超时秒数，默认 60，最大 600"),
        "cwd" to Schema.string("工作目录，省略=设置的工作目录"),
        "proot" to Schema.bool("是否在 proot rootfs 内执行，默认 false")
    )

    override suspend fun execute(args: Map<String, Any?>, ctx: ToolContext): ToolOutput {
        val command = Args.str(args, "command")?.trim().orEmpty()
        if (command.isEmpty()) return ToolOutput("command 不能为空", true)
        val timeout = Args.int(args, "timeout_sec", 60).coerceIn(1, 600)
        val cwd = Args.str(args, "cwd")?.let { if (File(it).isAbsolute) File(it) else File(ctx.workDir, it) }
            ?: File(ctx.workDir)
        cwd.mkdirs()
        val useProot = Args.bool(args, "proot", false) && ctx.settings.prootRootfs.isNotBlank()
        val res = ShellExecutor.run(
            command = command,
            shell = ctx.settings.shellBin,
            cwd = cwd,
            timeoutSec = timeout,
            prootRootfs = if (useProot) ctx.settings.prootRootfs else "",
            prootBinary = ctx.settings.prootBinary
        )
        return ToolOutput(res.render(ctx.maxOutput), res.exitCode != 0 || res.timedOut)
    }
}
