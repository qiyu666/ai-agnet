package com.agnet.app.dev

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * 持久 shell 会话（非真 PTY）。
 *
 * 用 [ProcessBuilder] 在 proot rootfs 里起一个 `/bin/sh` 进程并保持其 stdin/stdout 管道，
 * 跨命令共享同一个 shell 进程，因此目录 / 环境 / 已定义变量得以保留；
 * stdout / stderr 经 [onChunk] 实时流出。
 *
 * 说明：非 root 的 Android app 无法创建真 PTY（公开 `android.system.Os` 没有
 * forkpty/openpty，`/dev/ptmx` 亦不可访问）。所以这里是"持久会话"而非交互式 tty：
 * 无 shell 提示符、isatty 为 false、⌃C 打不断前台命令（卡住时用「重启 shell」）。
 */
class ShellSession internal constructor(
    private val process: Process,
    private val onChunk: (String) -> Unit,
    private val onExit: () -> Unit
) {
    private val alive = AtomicBoolean(true)
    private val decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    @Volatile
    private var inEsc = false

    /** 会话是否仍可用（进程未退出且未被 destroy）。 */
    val isAlive: Boolean get() = alive.get() && process.isAlive

    /** 启动两条读线程流式取 stdout / stderr，并监听进程退出。需在 [start] 后调用。 */
    fun start() {
        thread(name = "shell-stdout", isDaemon = true) { pump(process.inputStream) }
        thread(name = "shell-stderr", isDaemon = true) { pump(process.errorStream) }
        thread(name = "shell-exit", isDaemon = true) {
            runCatching { process.waitFor() }
            // 只有"自然退出"才回调；destroy() 已把 alive 置 false
            if (alive.getAndSet(false)) onExit()
        }
    }

    /** 向 shell 发一行命令（自动补回车）。会话已死则静默。 */
    fun send(line: String) {
        if (!isAlive) return
        runCatching {
            val out = process.outputStream
            out.write(line.encodeToByteArray())
            out.write('\n'.code.toByte())
            out.flush()
        }
    }

    /** 终止会话并释放资源。可重复调用。 */
    fun destroy() {
        if (!alive.compareAndSet(true, false)) return
        runCatching { process.destroy() }
        thread(name = "shell-destroy", isDaemon = true) {
            Thread.sleep(400)
            runCatching { process.destroyForcibly() }
        }
    }

    private fun pump(stream: InputStream) {
        val buf = ByteArray(4096)
        while (true) {
            val n = runCatching { stream.read(buf) }.getOrNull() ?: break
            if (n <= 0) break
            val s = clean(buf, n)
            if (s.isNotEmpty()) onChunk(s)
        }
    }

    /** 把原始输出清洗成可显示文本：UTF-8 增量解码 + 剥离 ANSI + \r\n 归一化。 */
    private fun clean(buf: ByteArray, n: Int): String {
        val decoded = decoder.decode(java.nio.ByteBuffer.wrap(buf, 0, n)) ?: return ""
        val sb = StringBuilder(decoded.length)
        var i = 0
        while (i < decoded.length) {
            val ch = decoded[i]
            when {
                inEsc -> {
                    when {
                        ch in '@'..'~' || ch == '\u0007' -> inEsc = false
                        else -> Unit
                    }
                    i++
                }
                ch == '\u001B' -> {
                    inEsc = true
                    i++
                }
                ch == '\r' -> {
                    sb.append('\n')
                    i++
                    if (i < decoded.length && decoded[i] == '\n') i++
                }
                ch == '\n' -> {
                    sb.append('\n')
                    i++
                }
                ch.code in 1..8 || ch.code in 14..31 -> i++ // 保留 \t
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    companion object {
        /**
         * 在 [rootfs] 里起一个持久 `/bin/sh` 会话，工作目录 /root/workspace。
         * 返回 null：内置 proot 不可用 / rootfs 不存在 / 进程启动失败。
         */
        fun start(
            context: Context,
            rootfs: File,
            workspace: File,
            onChunk: (String) -> Unit,
            onExit: () -> Unit
        ): ShellSession? {
            val proot = Shell.prootBinary(context) ?: return null
            if (!rootfs.isDirectory) return null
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
                "/bin/sh"
            )
            val pb = ProcessBuilder(argv).directory(context.filesDir)
            pb.environment().apply {
                put("PROOT_TMP_DIR", tmpDir.absolutePath)
                put("PROOT_NO_SECCOMP", "1")
                put("HOME", "/root")
                put("TERM", "xterm")
                put("LANG", "C.UTF-8")
                put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin")
            }
            val proc = try {
                pb.start()
            } catch (e: Exception) {
                return null
            }
            val session = ShellSession(proc, onChunk, onExit)
            session.start()
            return session
        }
    }
}
