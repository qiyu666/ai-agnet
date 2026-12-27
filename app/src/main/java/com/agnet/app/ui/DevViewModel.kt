package com.agnet.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agnet.app.App
import com.agnet.app.dev.RootfsPresets
import com.agnet.app.dev.Shell
import com.agnet.app.dev.ShellSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class RootfsUi(
    val name: String,
    val label: String,
    val sizeText: String,
    val active: Boolean
)

/** 终端标签页（每个标签 = 一个独立 shell 窗口；同一 rootfs 可开多个）。 */
data class TermTabUi(
    val id: String,
    val title: String,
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
    /** 当前标签的终端流式输出（保留最近 [MAX_TERM] 字）。 */
    val termText: String = "",
    /** 当前标签是否有存活的 shell。 */
    val termAlive: Boolean = false,
    /** 当前标签的会话是否确认为真 pty（false = 管道回退，UI 保留顶部输入行）。 */
    val termPtyMode: Boolean = false,
    /** 打开的标签页列表。 */
    val termTabs: List<TermTabUi> = emptyList()
)

class DevViewModel(private val app: App) : ViewModel() {
    private val _ui = MutableStateFlow(DevUiState())
    val ui: StateFlow<DevUiState> = _ui.asStateFlow()
    private var installJob: Job? = null

    // ---------------- 多标签终端：每个标签一个独立 shell 窗口，并存互不影响 ----------------
    private data class TermTab(val id: String, val root: String, var title: String)
    private val tabs = mutableListOf<TermTab>()
    private var activeTab = ""
    private val tabSessions = mutableMapOf<String, ShellSession>()
    /** 每个标签已提交的终端行（`\n` 结尾的完整行）。 */
    private val tabBase = mutableMapOf<String, String>()
    /** 每个标签当前未终结的悬挂行（通常是等待输入中的 `# ` 提示符），即时显示。 */
    private val tabPending = mutableMapOf<String, String>()

    /** 标签 [id] 的终端显示 = 已提交行 + 悬挂行。 */
    private fun termView(id: String): String = (tabBase[id] ?: "") + (tabPending[id] ?: "")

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
        tabSessions.values.forEach { it.destroy() }
        tabSessions.clear()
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
        // 只改默认 rootfs；已开的各标签会话互不影响
        refresh()
    }

    fun delete(name: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { app.rootfs.delete(name) }
            if (app.settings.settings.value.activeRoot == name) {
                app.settings.update { it.copy(activeRoot = "") }
            }
            // 关掉所有基于该 rootfs 的标签页
            val toClose = tabs.filter { it.root == name }.map { it.id }
            toClose.forEach { closeTermTab(it) }
            _ui.update { it.copy(status = if (ok) "已删除 $name" else "删除失败：$name") }
            refresh()
        }
    }

    fun setCommand(v: String) = _ui.update { it.copy(command = v) }

    // ------------------------------------------------------------ 多标签终端

    private fun currentTab(): TermTab? = tabs.firstOrNull { it.id == activeTab }

    /** 标签 [id] 的会话是否确认为真 pty（未确认/管道回退 = false）。 */
    private fun termPty(id: String): Boolean = tabSessions[id]?.let { it.ptyConfirmed && it.ptyMode } ?: false

    private fun syncUi() {
        val buf = termView(activeTab)
        _ui.update {
            it.copy(
                termText = trimTerm(buf),
                termAlive = tabSessions[activeTab]?.isAlive == true,
                termPtyMode = termPty(activeTab),
                termTabs = tabs.map { t ->
                    TermTabUi(t.id, t.title, t.id == activeTab)
                }
            )
        }
    }

    /** 开一个新标签窗口（rootfs 用 [root]；同一 rootfs 可开多个）。 */
    fun newTermTab(root: String? = null) {
        val r = root?.takeIf { it.isNotBlank() } ?: app.settings.settings.value.activeRoot
        if (r.isBlank() || app.rootfs.rootDir(r) == null || !app.rootfs.rootDir(r).isDirectory) return
        val tab = TermTab(java.util.UUID.randomUUID().toString().take(8), r, r)
        tabs.add(tab)
        activeTab = tab.id
        syncUi()
    }

    /** 切换标签（会话懒启动：首次切到/首次发命令时开 shell）。 */
    fun switchTermTab(id: String) {
        if (id == activeTab || tabs.none { it.id == id }) return
        val old = activeTab
        activeTab = id
        // pty 模式输入是逐字实时转发的，标签各自的 pty 行内容不同 → 切标签清镜像
        if (termPty(old) || termPty(id)) _ui.update { it.copy(command = "") }
        syncUi()
        ensureTabSession(id)
    }

    /** 关闭标签：终止其 shell，切到相邻标签；全关了就没标签。 */
    fun closeTermTab(id: String) {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return
        tabSessions.remove(id)?.destroy()
        tabBase.remove(id)
        tabPending.remove(id)
        tabs.removeAt(idx)
        if (activeTab == id) {
            activeTab = tabs.getOrNull((idx - 1).coerceAtLeast(0))?.id
                ?: (tabs.lastOrNull()?.id ?: "")
            _ui.update { it.copy(command = "") }
        }
        syncUi()
    }

    /** 进入终端页：一个标签都没有时按默认 rootfs 开一个。 */
    fun ensureTermTab() {
        if (tabs.isNotEmpty()) {
            if (activeTab.isBlank() && tabs.isNotEmpty()) {
                activeTab = tabs.first().id
                syncUi()
            }
            return
        }
        newTermTab()
    }

    /** 清当前标签的输出缓冲（shell 继续运行）。 */
    fun clearOutput() {
        tabBase[activeTab] = ""
        tabPending[activeTab] = ""
        _ui.update { it.copy(termText = "") }
    }

    /**
     * 回车 / 发送键：
     * - 真 pty 模式：字符已随键击实时转发，回车只需提交（发裸 \n，tty 自己回显提交行）
     * - 管道回退模式：整行发送 + 手动回显 `# 命令`
     */
    fun sendTermLine() {
        val line = _ui.value.command
        if (line.isEmpty() || activeTab.isBlank()) return
        _ui.update { it.copy(command = "") }
        val s = ensureTabSession(activeTab) ?: return
        val id = activeTab
        when {
            s.ptyConfirmed && s.ptyMode -> s.raw("\n")
            s.ptyConfirmed -> {
                s.raw(line + "\n")
                appendTabTerm(id, "# $line\n")
            }
            else -> {
                // 模式标记未到达（会话刚启动的窗口期）：先发出去，确认后再决定是否补手动回显
                s.raw(line + "\n")
                viewModelScope.launch {
                    try {
                        withTimeout(400) {
                            while (!s.ptyConfirmed) delay(20)
                        }
                    } catch (_: TimeoutCancellationException) {
                    }
                    if (!s.ptyMode) appendTabTerm(id, "# $line\n")
                }
            }
        }
    }

    /**
     * 实时输入（Termux 式）：真 pty 模式把本键击的差异字符立刻转发给 shell，
     * tty 回显使文字直接出现在输出底部提示符后面；管道模式只累计到输入框。
     * [v] 是输入框新全文，差异对旧文计算（追加 / 退格 / 整段替换）。
     */
    fun liveInput(v: String) {
        val old = _ui.value.command
        if (v == old || activeTab.isBlank()) {
            if (v != old) _ui.update { it.copy(command = v) }
            return
        }
        _ui.update { it.copy(command = v) }
        val s = tabSessions[activeTab] ?: return
        if (!(s.ptyConfirmed && s.ptyMode)) return
        val delta = when {
            v.startsWith(old) -> v.substring(old.length)
            old.startsWith(v) -> "\u007F".repeat(old.length - v.length)
            else -> "\u007F".repeat(old.length) + v // 中段替换：先抹掉整行再重发
        }
        if (delta.isNotEmpty()) s.raw(delta)
    }

    /** 重启当前标签的 shell：终止该会话、清输出，再开一个新的。 */
    fun termRestart() {
        if (activeTab.isBlank()) return
        tabSessions.remove(activeTab)?.destroy()
        tabBase[activeTab] = ""
        tabPending[activeTab] = ""
        _ui.update { it.copy(termText = "", command = "") }
        ensureTabSession(activeTab)
    }

    /** 发原始控制序列给当前标签的会话（全屏终端键位：ESC / ⌃C / 方向键等）。⌃C 会杀掉 pty 当前行，输入镜像同步清空。 */
    fun sendRaw(seq: String) {
        if (activeTab.isBlank()) return
        ensureTabSession(activeTab)?.raw(seq)
        if (seq == "\u0003" && termPty(activeTab)) {
            _ui.update { it.copy(command = "") }
        }
    }

    /** 键位里的普通字符（/、—）：追加到输入框；真 pty 模式同时实时转发给 shell。 */
    fun appendInput(v: String) {
        _ui.update { it.copy(command = it.command + v) }
        val s = tabSessions[activeTab]
        if (s != null && s.ptyConfirmed && s.ptyMode) s.raw(v)
    }

    /** ⏎ 键：输入框有内容就提交该行（pty 模式 = 发裸 \n），否则发裸换行。 */
    fun termEnter() {
        if (_ui.value.command.isNotEmpty()) sendTermLine() else sendRaw("\n")
    }

    /** 给 [id] 标签起持久 shell（每个标签一个，互不影响）；起不来就提示并返回 null。 */
    private fun ensureTabSession(id: String): ShellSession? {
        val tab = tabs.firstOrNull { it.id == id } ?: return null
        val rootfs = app.rootfs.rootDir(tab.root)
        if (rootfs == null || !rootfs.isDirectory) {
            appendTabTerm(id, "（rootfs ${tab.root} 不存在，无法开终端）\n")
            return null
        }
        val existing = tabSessions[id]
        if (existing != null) {
            if (existing.isAlive) return existing
            existing.destroy()
            tabSessions.remove(id)
        }
        val created = ShellSession.start(
            app,
            rootfs,
            app.workDir(),
            onChunk = { committed, pending -> onTabChunk(id, committed, pending) },
            onErr = { s -> onTabErr(id, s) },
            onExit = { onTabExit(id) }
        )
        if (created == null) {
            appendTabTerm(id, "（${tab.root} 终端启动失败：内置 proot 不可用；仅 arm64 设备支持）\n")
            return null
        }
        tabSessions[id] = created
        appendTabTerm(id, "[持久 shell @ ${tab.root} · cwd /root/workspace]\n")
        if (id == activeTab) {
            _ui.update {
                it.copy(
                    termAlive = true,
                    termPtyMode = termPty(id),
                    termText = trimTerm(termView(id))
                )
            }
        }
        return created
    }

    /** stdout 泵回调：(已提交行, 悬挂行)。 */
    private fun onTabChunk(id: String, committed: String, pending: String) {
        viewModelScope.launch {
            if (committed.isNotEmpty()) tabBase[id] = trimTerm((tabBase[id] ?: "") + committed)
            tabPending[id] = pending
            if (id == activeTab) {
                _ui.update { it.copy(termText = trimTerm(termView(id))) }
            }
        }
    }

    /** stderr 泵回调（完整行，PTY 标记已在会话内过滤）。 */
    private fun onTabErr(id: String, s: String) {
        viewModelScope.launch {
            tabBase[id] = trimTerm((tabBase[id] ?: "") + s)
            if (id == activeTab) {
                val m = termPty(id)
                // 标记刚到达 pty 模式、且输入框还有标记前敲的字：补发给 pty（tty 回显接管显示）
                if (m && _ui.value.command.isNotEmpty()) {
                    val pending = _ui.value.command
                    _ui.update { it.copy(command = "", termText = trimTerm(termView(id)), termPtyMode = m) }
                    tabSessions[id]?.raw(pending)
                } else {
                    _ui.update { it.copy(termText = trimTerm(termView(id)), termPtyMode = m) }
                }
            }
        }
    }

    private fun onTabExit(id: String) {
        viewModelScope.launch {
            tabSessions.remove(id)
            tabBase[id] = trimTerm((tabBase[id] ?: "") + "\n（shell 已退出；再发送命令会自动开新的）\n")
            tabPending[id] = ""
            if (id == activeTab) {
                _ui.update {
                    it.copy(
                        termAlive = false,
                        termPtyMode = false,
                        command = "",
                        termText = trimTerm(termView(id))
                    )
                }
            }
        }
    }

    private fun appendTabTerm(id: String, s: String) {
        viewModelScope.launch {
            tabBase[id] = trimTerm((tabBase[id] ?: "") + s)
            if (id == activeTab) {
                _ui.update { it.copy(termText = trimTerm(termView(id))) }
            }
        }
    }

    private fun trimTerm(s: String) = if (s.length <= MAX_TERM) s else s.substring(s.length - MAX_TERM)

    /** 供 Git 面板等直接执行一条命令，输出显示在终端区。 */
    fun runNow(cmd: String) {
        val c = cmd.trim()
        if (c.isBlank() || _ui.value.running) return
        execute(c)
    }

    private fun execute(cmd: String) {
        val id = activeTab
        val bufKey = if (id.isNotBlank()) id else app.settings.settings.value.activeRoot
        viewModelScope.launch {
            tabBase[bufKey] = trimTerm((tabBase[bufKey] ?: "") + "# $cmd\n")
            _ui.update { it.copy(running = true, termText = if (bufKey == activeTab || activeTab.isBlank()) trimTerm(termView(bufKey)) else it.termText) }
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
            tabBase[bufKey] = trimTerm((tabBase[bufKey] ?: "") + text + if (failed) "\n[未成功]\n" else "")
            _ui.update {
                it.copy(
                    running = false,
                    termText = if (bufKey == activeTab || activeTab.isBlank()) trimTerm(termView(bufKey)) else it.termText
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
