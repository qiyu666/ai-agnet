package com.agnet.app.dev

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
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
 *
 * 输出清洗用 [TtyCleaner]：完整 ANSI 状态机（CSI/OSC/charset，跨 chunk 稳健）
 * + 终端行语义（`\r` = 行内覆盖，进度条会"收回"；`\n` = 提交行；未终结的
 * 悬挂行——通常是等待输入中的提示符 `# `——单独报告并即时显示）。
 */
class ShellSession internal constructor(
    private val process: Process,
    /** stdout 清洗后回调：(已提交行, 悬挂行)。 */
    private val onChunk: (String, String) -> Unit,
    /** stderr 清洗后的完整行。 */
    private val onErr: (String) -> Unit,
    private val onExit: () -> Unit
) {
    private val alive = AtomicBoolean(true)
    private val errTail = StringBuilder()

    /** ptyhost 是否报告了真 pty（stderr `PTY1` 标记）；false = 管道回退模式。 */
    @Volatile
    var ptyMode = false
        private set

    /** 模式标记（PTY0/PTY1）是否已到达；false 时 ptyMode 不可信（会话刚启动的窗口期）。 */
    @Volatile
    var ptyConfirmed = false
        private set

    /** 会话是否仍可用（进程未退出且未被 destroy）。 */
    val isAlive: Boolean get() = alive.get() && process.isAlive

    /** 启动 stdout / stderr 两条读线程并监听进程退出。需在构造后调用。 */
    fun start() {
        thread(name = "shell-stdout", isDaemon = true) { pumpStdout(process.inputStream) }
        thread(name = "shell-stderr", isDaemon = true) { pumpStderr(process.errorStream) }
        thread(name = "shell-exit", isDaemon = true) {
            runCatching { process.waitFor() }
            // 只有"自然退出"才回调；destroy() 已把 alive 置 false
            if (alive.getAndSet(false)) onExit()
        }
    }

    /** 向 shell 发一行命令（自动补回车）。会话已死则静默。 */
    fun send(line: String) {
        raw(line + "\n")
    }

    /** 原样写入（不补回车）：逐字实时转发 / 控制序列。 */
    fun raw(text: String) {
        if (!isAlive || text.isEmpty()) return
        runCatching {
            val out = process.outputStream
            out.write(text.encodeToByteArray())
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

    private fun pumpStdout(stream: InputStream) {
        val cl = TtyCleaner()
        val buf = ByteArray(4096)
        while (true) {
            val n = runCatching { stream.read(buf) }.getOrNull() ?: break
            if (n <= 0) break
            val (committed, pending) = cl.feed(buf, n)
            if (committed.isNotEmpty() || pending.isNotEmpty()) onChunk(committed, pending)
        }
        val rest = cl.finish()
        if (rest.isNotEmpty()) onChunk(rest, "")
    }

    private fun pumpStderr(stream: InputStream) {
        val cl = TtyCleaner()
        val buf = ByteArray(4096)
        while (true) {
            val n = runCatching { stream.read(buf) }.getOrNull() ?: break
            if (n <= 0) break
            val (committed, _) = cl.feed(buf, n)
            if (committed.isNotEmpty()) forwardStderr(committed)
        }
        val rest = cl.finish()
        if (rest.isNotEmpty()) forwardStderr(rest)
    }

    /** stderr 走清洗后转发，但过滤 ptyhost 的 `PTY1`/`PTY0` 模式标记并据此置 [ptyMode]。 */
    private fun forwardStderr(lines: String) {
        errTail.append(lines)
        val text = errTail.toString()
        val lastNl = text.lastIndexOf('\n')
        if (lastNl < 0) return // 半行，攒着
        val complete = text.substring(0, lastNl)
        errTail.setLength(0)
        errTail.append(text.substring(lastNl + 1))
        val kept = StringBuilder()
        var markerFound = false
        for (line in complete.split('\n')) {
            val t = line.trim()
            when (t) {
                "PTY1" -> {
                    ptyMode = true
                    ptyConfirmed = true
                    markerFound = true
                }
                "PTY0" -> {
                    ptyConfirmed = true
                    markerFound = true
                }
                else -> {
                    if (line.isNotEmpty()) {
                        if (kept.isNotEmpty()) kept.append('\n')
                        kept.append(line)
                    }
                }
            }
        }
        when {
            kept.isNotEmpty() -> onErr(kept.toString() + "\n")
            markerFound -> onErr("") // 仅模式标记到达（无可见 stderr）：也要通知 VM 翻转 pty 模式
        }
    }

    /**
     * 终端输出清洗器（每条泵线程各持一个，勿跨线程共享）。
     * 输出 = UTF-8 增量解码 + ANSI 转义剥离 + 终端行语义：
     * `\r` 把光标送回行首（后续字符覆盖同行，进度条因此"收回"），
     * `\n` 提交当前行；未提交的尾巴（如等待中的 `# ` 提示符）作为 pending 返回。
     */
    private class TtyCleaner {
        private val decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        private val cur = StringBuilder()
        private var pendingCr = false
        /** 转义状态机：0=无 1=刚见 ESC 2=CSI 3=OSC 4=charset 指定（再吃 1 字符）。 */
        private var esc = 0
        /** 退格状态：上一字符是 BS / 擦除回显的空格（BS SP BS 序列）。 */
        private var bsSeen = false
        private var overwrite = false

        /** 喂入一段原始字节，返回 (已提交行文本, 悬挂行)。 */
        fun feed(buf: ByteArray, n: Int): Pair<String, String> {
            val decoded = decoder.decode(ByteBuffer.wrap(buf, 0, n)) ?: return "" to ""
            val out = StringBuilder()
            var i = 0
            while (i < decoded.length) {
                val b = decoded[i].code
                when (esc) {
                    1 -> {
                        // 刚见到 ESC，由下一个字符定状态
                        when {
                            b == 0x5B -> esc = 2 // [ → CSI
                            b == 0x5D -> esc = 3 // ] → OSC
                            b == 0x28 || b == 0x29 -> esc = 4 // ( ) → charset
                            else -> esc = 0 // 其他单字符转义（ESC c / ESC \ 等）
                        }
                        i++
                    }
                    2 -> {
                        // CSI：参数 0x30..0x3F / 中间 0x20..0x2F，最终字节 0x40..0x7E
                        when {
                            b in 0x30..0x3F || b in 0x20..0x2F -> i++
                            b in 0x40..0x7E -> {
                                esc = 0
                                i++
                            }
                            else -> esc = 0 // 控制字符：终止转义，按普通字符重新处理
                        }
                        continue
                    }
                    3 -> {
                        // OSC：到 BEL 或 ST(ESC\) 结束
                        when {
                            b == 0x07 -> {
                                esc = 0
                                i++
                            }
                            b == 0x1B -> {
                                esc = 1
                                i++
                            }
                            else -> i++
                        }
                        continue
                    }
                    4 -> {
                        esc = 0 // charset 指定符，吃掉这 1 个字符
                        i++
                    }
                    else -> {
                        when {
                            b == 0x1B -> esc = 1
                            b == 0x08 -> {
                                // 退格：行规程擦除回显(BS SP BS)或裸 BS
                                if (overwrite) {
                                    overwrite = false // BS SP BS 收尾：保留擦除空格，不删
                                } else {
                                    if (cur.isNotEmpty()) cur.deleteAt(cur.length - 1)
                                    bsSeen = true
                                }
                            }
                            b == 0x0D -> {
                                pendingCr = true // 行内覆盖待命
                                bsSeen = false
                                overwrite = false
                            }
                            b == 0x0A -> {
                                commit(out)
                                pendingCr = false
                                bsSeen = false
                                overwrite = false
                            }
                            b == 0x20 -> {
                                // 紧跟 BS 的空格 = 擦除回显覆盖位
                                if (pendingCr) {
                                    cur.setLength(0)
                                    pendingCr = false
                                }
                                cur.append(' ')
                                overwrite = bsSeen
                                bsSeen = false
                            }
                            b in 1..7 || b in 14..31 -> {
                                bsSeen = false
                                overwrite = false
                            } // 丢控制字符（保留 \t）
                            else -> {
                                if (pendingCr) {
                                    cur.setLength(0) // 覆盖：丢弃旧行内容
                                    pendingCr = false
                                }
                                cur.append(decoded[i])
                                bsSeen = false
                            }
                        }
                        i++
                    }
                }
            }
            return out.toString() to cur.toString()
        }

        private fun commit(out: StringBuilder) {
            if (cur.isNotEmpty()) out.append(cur)
            cur.setLength(0)
            out.append('\n')
        }

        /** 流结束后剩余的未终结行（补换行收尾）。 */
        fun finish(): String {
            val s = if (cur.isNotEmpty()) cur.toString() + "\n" else ""
            cur.setLength(0)
            return s
        }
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
            onChunk: (String, String) -> Unit,
            onErr: (String) -> Unit,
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
                // 兜底提示符：裸 pty termios 下部分 shell 启动慢/初始化不出提示符；
                // 环境变量默认值，用户 .profile/.bashrc 里自己设过的 PS1 会覆盖它
                put("PS1", "# ")
            }
            val proc = try {
                pb.start()
            } catch (e: Exception) {
                return null
            }
            val session = ShellSession(proc, onChunk, onErr, onExit)
            session.start()
            return session
        }

        /** 把 jniLibs 里的 ptyhost 部署到 [workspace]/.bin/ptyhost，返回 guest 路径；失败返回 null（退回无 pty 的旧模式）。按内容哈希判断是否需要更新，避免"同尺寸旧版"残留。 */
        private fun deployPtyHost(context: Context, workspace: File): String? {
            return try {
                val src = File(context.applicationInfo.nativeLibraryDir, "libptyhost.so")
                if (!src.isFile) return null
                val target = File(workspace, ".bin/ptyhost")
                val marker = File(workspace, ".bin/.ptyhost.sha1")
                val sha = sha1(src)
                if (!target.isFile || marker.takeIf { it.isFile }?.readText() != sha) {
                    target.parentFile?.mkdirs()
                    src.copyTo(target, overwrite = true)
                    marker.parentFile?.mkdirs()
                    marker.writeText(sha)
                }
                target.setExecutable(true, false)
                "/root/workspace/.bin/ptyhost"
            } catch (e: Exception) {
                null
            }
        }

        private fun sha1(f: File): String {
            val md = java.security.MessageDigest.getInstance("SHA-1")
            java.io.FileInputStream(f).use { ins -> md.update(ins.readBytes()) }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
