package com.agnet.app.dev

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * 持久 shell 会话（PTY host 模式：guest 内跑 ptyhost，真 pty + 回显 + ⌃C）。
 *
 * 用 [ProcessBuilder] 在 proot rootfs 里起一个持久 shell 并保持管道：
 * - 默认：guest 命令为 `<workspace>/.bin/ptyhost /bin/sh -i`。ptyhost 是随 APK
 *   分发的静态 aarch64 二进制（jniLibs 里的 libptyhost.so），在 guest 内
 *   openpty() 分配真 pty（宿主 /dev/ptmx 经 `-b /dev` 直通，非 root app 也可用），
 *   shell 跑在 slave 上；app 侧照旧走管道中继。因此有真提示符（root 显示 `# `）、
 *   tty 回显、⌃C 可打断前台命令（行规程 SIGINT）。
 * - 回退：rootfs 的 /dev/ptmx 不可用时 ptyhost 自动退回管道模式（同旧版），
 *   并通过 stderr 的 `PTY0` 标记告知（`PTY1` = 真 pty 生效）。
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
    private val errTail = StringBuilder()

    /** ptyhost 是否报告了真 pty（stderr `PTY1` 标记）；false = 管道回退模式。 */
    @Volatile
    var ptyMode = false
        private set

    /** 会话是否仍可用（进程未退出且未被 destroy）。 */
    val isAlive: Boolean get() = alive.get() && process.isAlive

    /** 启动两条读线程流式取 stdout / stderr，并监听进程退出。需在 [start] 后调用。 */
    fun start() {
        thread(name = "shell-stdout", isDaemon = true) { pump(process.inputStream) }
        thread(name = "shell-stderr", isDaemon = true) { pump(process.errorStream, true) }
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
            out.write('\n'.code)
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

    private fun pump(stream: InputStream, stderr: Boolean = false) {
        val buf = ByteArray(4096)
        while (true) {
            val n = runCatching { stream.read(buf) }.getOrNull() ?: break
            if (n <= 0) break
            val s = clean(buf, n)
            if (s.isEmpty()) continue
            if (stderr) forwardStderr(s) else onChunk(s)
        }
    }

    /** stderr 走清洗后转发，但过滤 ptyhost 的 `PTY1`/`PTY0` 模式标记并据此置 [ptyMode]。 */
    private fun forwardStderr(chunk: String) {
        errTail.append(chunk)
        val text = errTail.toString()
        val lastNl = text.lastIndexOf('\n')
        if (lastNl < 0) return // 半行，攒着
        val complete = text.substring(0, lastNl)
        errTail.setLength(0)
        errTail.append(text.substring(lastNl + 1))
        val kept = StringBuilder()
        for (line in complete.split('\n')) {
            val t = line.trim()
            when (t) {
                "PTY1" -> ptyMode = true
                "PTY0" -> Unit
                else -> {
                    if (line.isNotEmpty()) {
                        if (kept.isNotEmpty()) kept.append('\n')
                        kept.append(line)
                    }
                }
            }
        }
        if (kept.isNotEmpty()) onChunk(kept.toString() + "\n")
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
         * guest 命令为 `ptyhost /bin/sh -i`（真 pty；ptmx 不可用时 ptyhost 自动退回管道模式）。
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
            // ptyhost（静态 aarch64）从 jniLibs 拷到 guest 可见的 workspace/.bin/
            val ptyHost = deployPtyHost(context, workspace)
            val guestCmd = if (ptyHost != null) listOf(ptyHost, "/bin/sh", "-i") else listOf("/bin/sh")
            val argv = listOf(
                proot.absolutePath,
                "-r", rootfs.absolutePath,
                "-0",
                "-b", "/dev",
                "-b", "/proc",
                "-b", "/sys",
                "-b", "/dev/urandom:/dev/random",
                "-b", "${workspace.absolutePath}:/root/workspace",
                "-w", "/root/workspace"
            ) + guestCmd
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

        /** 把 jniLibs 里的 ptyhost 部署到 [workspace]/.bin/ptyhost，返回 guest 路径；失败返回 null（退回无 pty 的旧模式）。 */
        private fun deployPtyHost(context: Context, workspace: File): String? {
            return try {
                val src = File(context.applicationInfo.nativeLibraryDir, "libptyhost.so")
                if (!src.isFile) return null
                val target = File(workspace, ".bin/ptyhost")
                target.parentFile?.mkdirs()
                if (!target.isFile || target.length() != src.length()) {
                    src.copyTo(target, overwrite = true)
                }
                target.setExecutable(true, false)
                "/root/workspace/.bin/ptyhost"
            } catch (e: Exception) {
                null
            }
        }
    }
}
