package com.agnet.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agnet.app.App
import com.agnet.app.dev.RootfsPresets
import com.agnet.app.dev.Shell
import com.agnet.app.dev.ShellSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RootfsUi(
    val name: String,
    val label: String,
    val sizeText: String,
    val active: Boolean
)

data class DevUiState(
    val roots: List<RootfsUi> = emptyList(),
    val activeRoot: String = "",
    val prootAvailable: Boolean = true,
    val presetId: String = "alpine",
    val mirror: String = "tuna",
    val customUrl: String = "",
    val installing: Boolean = false,
    val progress: Float? = null,
    val status: String = "",
    val command: String = "",
    val running: Boolean = false,
    /** 终端流式输出（PTY shell 与一次性命令共用，保留最近 [MAX_TERM] 字）。 */
    val termText: String = "",
    /** 是否有存活的 PTY shell。 */
    val termAlive: Boolean = false,
    /** 当前 PTY shell 所在的 rootfs 名。 */
    val termShell: String = ""
)

class DevViewModel(private val app: App) : ViewModel() {
    private val _ui = MutableStateFlow(DevUiState())
    val ui: StateFlow<DevUiState> = _ui.asStateFlow()
    private var installJob: Job? = null
    private var session: ShellSession? = null
    private var sessionRoot: String = ""

    init {
        _ui.update { it.copy(prootAvailable = Shell.prootBinary(app) != null) }
        viewModelScope.launch {
            app.settings.settings.collect { s ->
                _ui.update { it.copy(activeRoot = s.activeRoot) }
                refresh()
            }
        }
    }

    override fun onCleared() {
        session?.destroy()
        session = null
        super.onCleared()
    }

    fun refresh() {
        viewModelScope.launch {
            val active = app.settings.settings.value.activeRoot
            val roots = withContext(Dispatchers.IO) { app.rootfs.list(active) }
            _ui.update {
                it.copy(
                    roots = roots.map { r ->
                        RootfsUi(r.name, r.label, human(r.sizeBytes), r.active)
                    },
                    activeRoot = active,
                    prootAvailable = Shell.prootBinary(app) != null
                )
            }
        }
    }

    fun setPreset(id: String) {
        val preset = RootfsPresets.byId(id)
        _ui.update {
            it.copy(
                presetId = id,
                mirror = preset.urls.keys.firstOrNull() ?: "tuna",
                status = ""
            )
        }
    }

    fun setMirror(mirror: String) = _ui.update { it.copy(mirror = mirror, status = "") }

    fun setCustomUrl(v: String) = _ui.update { it.copy(customUrl = v, status = "") }

    fun install() {
        val s = _ui.value
        if (s.installing) return
        val preset = RootfsPresets.byId(s.presetId)
        val isCustom = preset.id == RootfsPresets.custom.id
        val url = if (isCustom) s.customUrl.trim()
        else (preset.urls[s.mirror] ?: preset.urls.values.firstOrNull().orEmpty())
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _ui.update { it.copy(status = "请填写有效的 http(s) 下载地址") }
            return
        }
        if (app.rootfs.rootDir(preset.id + "-aarch64").exists()) {
            _ui.update { it.copy(status = "已存在同名 rootfs（${preset.id}-aarch64），请先删除再安装") }
            return
        }
        val target = preset.id + "-aarch64"
        val label = if (isCustom) url.substringAfterLast('/').substringBefore('?').ifBlank { "自定义" }
        else preset.label
        _ui.update { it.copy(installing = true, progress = null, status = "连接中…") }
        installJob = viewModelScope.launch {
            val result = app.rootfs.install(label, target, url) { done, total, phase ->
                _ui.update {
                    it.copy(
                        progress = if (total > 0L) (done.toFloat() / total).coerceIn(0f, 1f) else null,
                        status = phase
                    )
                }
            }
            result.onSuccess {
                app.settings.update { it.copy(activeRoot = target) }
                _ui.update {
                    it.copy(
                        installing = false,
                        progress = 1f,
                        status = "已安装 $label，并设为默认 rootfs"
                    )
                }
            }.onFailure { e ->
                _ui.update {
                    it.copy(installing = false, progress = null, status = "失败：${e.message ?: "未知错误"}")
                }
            }
            refresh()
        }
    }

    fun setActive(name: String) {
        app.settings.update { it.copy(activeRoot = name) }
        killSession()
        _ui.update {
            it.copy(
                activeRoot = name,
                termText = trimTerm(it.termText + "\n（已切换到 $name；下次发送命令自动开新 shell）\n")
            )
        }
        refresh()
    }

    fun delete(name: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { app.rootfs.delete(name) }
            if (app.settings.settings.value.activeRoot == name) {
                app.settings.update { it.copy(activeRoot = "") }
                killSession()
                _ui.update { it.copy(termText = trimTerm(it.termText + "\n（rootfs 已删除，终端已停止）\n")) }
            }
            _ui.update { it.copy(status = if (ok) "已删除 $name" else "删除失败：$name") }
            refresh()
        }
    }

    fun setCommand(v: String) = _ui.update { it.copy(command = v) }

    /** 清屏（shell 继续运行）。 */
    fun clearOutput() = _ui.update { it.copy(termText = "") }

    // ------------------------------------------------------------ 持久 shell 终端

    /** 把输入框里的一行发给持久 shell（Enter / 发送键）。 */
    fun sendTermLine() {
        val line = _ui.value.command
        if (line.isEmpty()) return
        _ui.update { it.copy(command = "") }
        val s = ensureSession() ?: return
        s.send(line)
    }

    /** 重启 shell：终止旧会话、清屏，再开一个新的。 */
    fun termRestart() {
        killSession()
        _ui.update { it.copy(termText = "") }
        ensureSession()
    }

    /** 发原始控制序列给会话（全屏终端键位：ESC / ⌃C / 方向键等）；没有会话就先起一个。 */
    fun sendRaw(seq: String) {
        ensureSession()?.send(seq)
    }

    /** 键位里的普通字符（/、—）：追加到输入框。 */
    fun appendInput(v: String) = _ui.update { it.copy(command = it.command + v) }

    /** ⏎ 键：输入框有内容就发送该行，否则发裸换行。 */
    fun termEnter() {
        if (_ui.value.command.isNotEmpty()) sendTermLine() else sendRaw("\n")
    }

    private fun killSession() {
        session?.destroy()
        session = null
        sessionRoot = ""
        _ui.update { it.copy(termAlive = false, termShell = "") }
    }

    /** 需要时用当前默认 rootfs 起一个新的持久 shell；起不来就提示并返回 null。 */
    private fun ensureSession(): ShellSession? {
        val active = app.settings.settings.value.activeRoot
        val rootfs = if (active.isNotBlank()) app.rootfs.rootDir(active) else null
        if (rootfs == null || !rootfs.isDirectory) {
            appendTerm("\n还没有可用的 rootfs，请先在上方下载并安装一个。\n")
            return null
        }
        if (session?.isAlive != true || sessionRoot != active) killSession()
        if (session == null) {
            val created = ShellSession.start(
                app,
                rootfs,
                app.workDir(),
                onChunk = ::onSessionChunk,
                onExit = ::onSessionExit
            )
            if (created == null) {
                appendTerm("\n（终端启动失败：内置 proot 不可用；仅 arm64 设备支持）\n")
                return null
            }
            session = created
            sessionRoot = active
            _ui.update {
                it.copy(
                    termAlive = true,
                    termShell = active,
                    termText = trimTerm(it.termText + "\n[持久 shell · /bin/sh @ $active · cwd /root/workspace]\n")
                )
            }
        }
        return session
    }

    private fun onSessionChunk(s: String) {
        viewModelScope.launch {
            _ui.update { it.copy(termText = trimTerm(it.termText + s)) }
        }
    }

    private fun onSessionExit() {
        viewModelScope.launch {
            session = null
            sessionRoot = ""
            _ui.update {
                it.copy(
                    termAlive = false,
                    termShell = "",
                    termText = trimTerm(it.termText + "\n（shell 已退出；再发送命令会自动开新的）\n")
                )
            }
        }
    }

    private fun appendTerm(s: String) {
        viewModelScope.launch { _ui.update { it.copy(termText = trimTerm(it.termText + s)) } }
    }

    private fun trimTerm(s: String) = if (s.length <= MAX_TERM) s else s.substring(s.length - MAX_TERM)

    /** 供 Git 面板等直接执行一条命令，输出显示在终端区。 */
    fun runNow(cmd: String) {
        val c = cmd.trim()
        if (c.isBlank() || _ui.value.running) return
        execute(c)
    }

    private fun execute(cmd: String) {
        _ui.update {
            it.copy(running = true, termText = trimTerm(it.termText + "λ $cmd\n"))
        }
        viewModelScope.launch {
            val active = app.settings.settings.value.activeRoot
            val rootfs = if (active.isNotBlank()) app.rootfs.rootDir(active) else null
            val (text, failed) = withContext(Dispatchers.IO) {
                if (rootfs == null || !rootfs.isDirectory) {
                    val installed = app.rootfs.list(active)
                    if (installed.isEmpty())
                        "还没有安装 rootfs，请先在上方下载安装一个。" to true
                    else "请先在上方把已安装的 rootfs 设为默认。" to true
                } else {
                    val res = Shell.runProot(app, rootfs, app.workDir(), cmd, 120)
                    res.render(30000) to (res.exitCode != 0 || res.timedOut)
                }
            }
            _ui.update { state ->
                state.copy(
                    running = false,
                    termText = trimTerm(state.termText + text + if (failed) "\n[未成功]\n" else "")
                )
            }
        }
    }

    private fun human(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1073741824.0)
        bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1048576.0)
        bytes >= 1024L -> String.format("%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private companion object {
        /** 终端输出缓冲保留的最近字符数。 */
        const val MAX_TERM = 30_000
    }
}
