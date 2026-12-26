package com.agnet.app.dev

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Captured output of a shell command. */
data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean,
    val durationMs: Long,
    val command: String
) {
    /** Compact text block suitable for feeding back to the LLM or showing in the terminal. */
    fun render(maxChars: Int): String {
        val sb = StringBuilder()
        sb.append("$ ").append(command).append('\n')
        sb.append("exit=").append(exitCode)
        if (timedOut) sb.append("（超时已终止）")
        sb.append("  ").append(durationMs).append("ms\n")
        if (stdout.isNotBlank()) sb.append(stdout.trimEnd()).append('\n')
        if (stderr.isNotBlank()) sb.append("[stderr]\n").append(stderr.trimEnd()).append('\n')
        if (stdout.isBlank() && stderr.isBlank()) sb.append("（无输出）\n")
        return if (sb.length > maxChars) sb.substring(0, maxChars) + "\n…（输出已截断）" else sb.toString()
    }
}

/**
 * Runs commands inside a proot rootfs with the bundled proot binary.
 * The workspace is bind-mounted at /root/workspace and used as the working directory.
 */
object Shell {

    private const val MAX_CAPTURE = 200_000

    /** The bundled proot executable (jniLibs/arm64-v8a/libproot.so), if available on this ABI. */
    fun prootBinary(context: Context): File? {
        val f = File(context.applicationInfo.nativeLibraryDir, "libproot.so")
        return if (f.exists() && f.canExecute()) f else null
    }

    suspend fun runProot(
        context: Context,
        rootfs: File,
        workspace: File,
        command: String,
        timeoutSec: Int
    ): ShellResult = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val proot = prootBinary(context)
            ?: return@withContext ShellResult(
                127, "", "内置 proot 不可用（仅 arm64 设备支持）", false, 0, command
            )
        if (!rootfs.isDirectory) {
            return@withContext ShellResult(
                127, "", "rootfs 不存在：${rootfs.absolutePath}", false, 0, command
            )
        }
        workspace.mkdirs()
        val tmpDir = File(context.cacheDir, "proot-tmp").apply { mkdirs() }
        val argv = listOf(
            proot.absolutePath,
            "-r", rootfs.absolutePath,
            "-0",
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "/dev/urandom:/dev/random",
            "-b", "${workspace.absolutePath}:/root/workspace",
            "-w", "/root/workspace",
            "/bin/sh", "-c", command
        )
        val proc = try {
            ProcessBuilder(argv)
                .directory(context.filesDir)
                .apply {
                    environment().apply {
                        put("PROOT_TMP_DIR", tmpDir.absolutePath)
                        put("PROOT_NO_SECCOMP", "1")
                        put("HOME", "/root")
                        put("TERM", "xterm")
                        put("LANG", "C.UTF-8")
                        put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
                    }
                }
                .start()
        } catch (e: Exception) {
            return@withContext ShellResult(127, "", "无法启动 proot：${e.message}", false, 0, command)
        }

        val out = StringBuilder()
        val err = StringBuilder()
        val t1 = thread {
            runCatching {
                proc.inputStream.bufferedReader().forEachLine { line ->
                    if (out.length < MAX_CAPTURE) out.appendLine(line)
                }
            }
        }
        val t2 = thread {
            runCatching {
                proc.errorStream.bufferedReader().forEachLine { line ->
                    if (err.length < MAX_CAPTURE) err.appendLine(line)
                }
            }
        }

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
