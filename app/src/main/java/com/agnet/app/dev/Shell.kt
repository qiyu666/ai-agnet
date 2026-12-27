package com.agnet.app.dev

import android.content.Context
import android.os.Build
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
 * Runs commands inside a rootfs with the bundled container runtime
 * (tawcroot when available, classic proot as fallback).
 * The workspace is bind-mounted at /root/workspace and used as the working directory.
 */
/** The container runtime binary and flavor. */
data class ContainerRuntime(val binary: File, val isTawcroot: Boolean)

object Shell {

    private const val MAX_CAPTURE = 200_000

    /** The bundled proot executable (jniLibs/arm64-v8a/libproot.so), if available on this ABI. */
    fun prootBinary(context: Context): File? {
        val f = File(context.applicationInfo.nativeLibraryDir, "libproot.so")
        return if (f.exists() && f.canExecute()) f else null
    }

    /**
     * The bundled tawcroot executable (jniLibs/arm64-v8a/libtawcroot.so), if usable here:
     * Android 10+ on a 64-bit ABI. tawcroot emulates `link`/`rename` more robustly on
     * recent kernels, where the classic proot's two-arg path-syscall ptrace handling
     * fails with EPERM and breaks dpkg's backup files (and thus `apt upgrade`).
     */
    fun tawcrootBinary(context: Context): File? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        if (Build.SUPPORTED_64_BIT_ABIS.isEmpty()) return null
        val f = File(context.applicationInfo.nativeLibraryDir, "libtawcroot.so")
        return if (f.exists() && f.canExecute()) f else null
    }

    /** The runtime to use: tawcroot when available, else classic proot; null = no arm64 runtime. */
    fun runtime(context: Context): ContainerRuntime? =
        tawcrootBinary(context)?.let { ContainerRuntime(it, true) }
            ?: prootBinary(context)?.let { ContainerRuntime(it, false) }

    /**
     * Build the argv that enters [rootfs] and runs [guestCmd]:
     * - tawcroot: `tawcroot -s -r ROOTFS -b SRC:DST... -- CMD` (no -0/-w/--link2symlink;
     *   host cwd must land inside the rootfs or a bind, else guest getcwd() fails)
     * - proot:   `proot -r ROOTFS -0 -b ... -w /root/workspace CMD`
     */
    internal fun buildArgv(rt: ContainerRuntime, rootfs: File, workspace: File, guestCmd: List<String>): List<String> =
        if (rt.isTawcroot) {
            listOf(
                rt.binary.absolutePath,
                "-s",
                "-r", rootfs.absolutePath,
                "-b", "/dev:/dev",
                "-b", "/proc:/proc",
                "-b", "/sys:/sys",
                "-b", "/system:/system",
                "-b", "/dev/urandom:/dev/random",
                "-b", "${workspace.absolutePath}:/root/workspace",
                "--"
            ) + guestCmd
        } else {
            listOf(
                rt.binary.absolutePath,
                "-r", rootfs.absolutePath,
                "-0",
                "-b", "/dev",
                "-b", "/proc",
                "-b", "/sys",
                "-b", "/dev/urandom:/dev/random",
                "-b", "${workspace.absolutePath}:/root/workspace",
                "-w", "/root/workspace"
            ) + guestCmd
        }

    /** Host-side cwd: tawcroot never chdirs, so the guest kernel cwd comes from this. */
    internal fun hostCwd(rt: ContainerRuntime, context: Context, workspace: File): File =
        if (rt.isTawcroot) workspace else context.filesDir

    /**
     * Container env. tawcroot knows no PROOT_* loader vars, and its TMPDIR must be the
     * guest /tmp (the host app's TMPDIR points at an Android cache dir absent in the guest).
     */
    internal fun containerEnv(context: Context, rt: ContainerRuntime, withPs1: Boolean): Map<String, String> {
        val tmpDir = File(context.cacheDir, "proot-tmp").apply { mkdirs() }
        val m = mutableMapOf(
            "HOME" to "/root",
            "TERM" to "xterm",
            "LANG" to "C.UTF-8",
            "PATH" to "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        )
        if (rt.isTawcroot) m["TMPDIR"] = "/tmp" else m["PROOT_TMP_DIR"] = tmpDir.absolutePath
        if (!rt.isTawcroot) m["PROOT_NO_SECCOMP"] = "1"
        if (withPs1) m["PS1"] = "# "
        return m
    }

    suspend fun runProot(
        context: Context,
        rootfs: File,
        workspace: File,
        command: String,
        timeoutSec: Int
    ): ShellResult = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val rt = runtime(context)
            ?: return@withContext ShellResult(
                127, "", "内置运行时不可用（仅 arm64 设备支持）", false, 0, command
            )
        if (!rootfs.isDirectory) {
            return@withContext ShellResult(
                127, "", "rootfs 不存在：${rootfs.absolutePath}", false, 0, command
            )
        }
        workspace.mkdirs()
        val argv = buildArgv(rt, rootfs, workspace, listOf("/bin/sh", "-c", command))
        val proc = try {
            ProcessBuilder(argv)
                .directory(hostCwd(rt, context, workspace))
                .apply { environment().putAll(containerEnv(context, rt, false)) }
                .start()
        } catch (e: Exception) {
            return@withContext ShellResult(127, "", "无法启动容器运行时：${e.message}", false, 0, command)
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
