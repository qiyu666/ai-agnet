package com.agnet.app.dev

import android.content.Context
import android.system.Os
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * 持久交互式 shell（PTY）：用 Os.forkpty 在 proot rootfs 里起一个 /bin/sh -l，
 * 子进程 stdin/stdout/stderr 接到宿主终端，shell 因此处于交互式 TTY 模式
 * （提示符、历史、isatty、Ctrl-C 都正常工作），输出通过 [onChunk] 实时流出。
 *
 * 流出文本已做：UTF-8 增量解码、ANSI 转义剥离（CSI/OSC/字符集切换等）、
 * \r\n 归一化为 \n。
 */
class PtySession internal constructor(
    val pid: Int,
    private val masterFd: Int,
    private val onChunk: (String) -> Unit,
    private val onExit: () -> Unit
) {
    private val alive = AtomicBoolean(true)
    private val decoder = StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPLACE)
        .onUnmappableCharacter(CodingErrorAction.REPLACE)
    @Volatile
    private var inEsc = false

    /** shell 进程是否还活着（reader 线程读到 EOF 即 false）。 */
    val isAlive: Boolean get() = alive.get()

    fun start() {
        thread(name = "pty-shell", isDaemon = true) {
            val buf = ByteArray(4096)
            while (alive.get()) {
                val n = runCatching { Os.read(masterFd, buf) }.getOrNull()
                if (n == null || n <= 0) break
                val s = clean(buf, n)
                if (s.isNotEmpty()) onChunk(s)
            }
            // 收尸（可能已被 destroy 掉，忽略失败）
            runCatching { Os.wait4(pid, IntArray(1), 0, null) }
            // 只有"自然退出"才回调 onExit；destroy() 已把 alive 置 false
            if (alive.getAndSet(false)) onExit()
        }
    }

    /** 向 shell 写一段文本（输入行、⌃C 等）。 */
    fun send(text: String) {
        if (!alive.get()) return
        runCatching { Os.write(masterFd, text.encodeToByteArray()) }
    }

    /** 发一个 Ctrl-C（SIGINT 给前台进程组）。 */
    fun sendCtrlC() = send("\u0003")

    /** 设置终端行列数（TIOCSWINSZ），供 tput / 交互式程序查询。 */
    fun resize(cols: Int = 80, rows: Int = 24) {
        runCatching { Os.ioctl(masterFd, 0x5414, intArrayOf(rows, cols, 0, 0)) }
    }

    /** 终止 shell 并释放资源。可重复调用。 */
    fun destroy() {
        if (!alive.compareAndSet(true, false)) return
        runCatching { Os.kill(pid, 15) }
        thread(name = "pty-destroy", isDaemon = true) {
            Thread.sleep(400)
            runCatching { Os.kill(pid, 9) }
            runCatching { Os.close(masterFd) }
        }
    }

    /** 把原始 PTY 字节清洗成可显示的文本（跨块保留 escape 状态）。 */
    private fun clean(buf: ByteArray, n: Int): String {
        val decoded = decoder.decode(ByteBuffer.wrap(buf, 0, n)) ?: return ""
        val sb = StringBuilder(decoded.length)
        var i = 0
        while (i < decoded.length) {
            val ch = decoded[i]
            when {
                inEsc -> {
                    when {
                        // CSI 终字节（@..~）或 OSC 结束符 BEL；ESC 出现说明是 ST（ESC \），保持转义态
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
                    if (i < decoded.length && decoded[i] == '\n') i++ // 吃掉 \r\n 里的 \n
                }
                ch == '\n' -> {
                    sb.append('\n')
                    i++
                }
                ch.code in 1..8 || ch.code in 14..31 -> i++ // 控制字符（保留 \t）
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }
}

object Pty {

    /**
     * 在 [rootfs] 里起一个持久 PTY shell，工作目录 /root/workspace。
     * 返回 null：内置 proot 不可用 / rootfs 不存在 / forkpty 失败（系统拒绝）。
     */
    fun start(
        context: Context,
        rootfs: File,
        workspace: File,
        onChunk: (String) -> Unit,
        onExit: () -> Unit
    ): PtySession? {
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
            "/bin/sh", "-l"
        )
        val envp = listOf(
            "PROOT_TMP_DIR=${tmpDir.absolutePath}",
            "PROOT_NO_SECCOMP=1",
            "HOME=/root",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        )
        val master = IntArray(1)
        val slave = IntArray(1)
        val pid = try {
            Os.forkpty(master, slave, null, context.filesDir.absolutePath,
                argv.toTypedArray(), envp.toTypedArray())
        } catch (e: Exception) {
            return null
        }
        if (pid < 0) return null
        runCatching { Os.close(slave[0]) } // 父进程不持有 slave
        val session = PtySession(pid, master[0], onChunk, onExit)
        session.resize(80, 24)
        session.start()
        return session
    }
}
