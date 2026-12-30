package com.agnet.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 闪退报告：
 * - 崩溃时把堆栈格式化 → ① 复制系统剪贴板（进程死后仍在，用户可直接粘贴给 AI / 反馈）
 *   ② 落盘 [filesDir]/crash_last.log（剪贴板被覆盖后仍能再取）
 * - 下次正常启动时，[lastCrash] 可读到上次崩溃，[copyToClipboard] 可再次复制。
 *
 * 安装时机：[App.onCreate] 第一行。handler 本身绝不抛异常（全部 runCatching）。
 */
object CrashReporter {

    private var defaultHandler: Thread.UncaughtExceptionHandler? = null
    private val installed = AtomicBoolean(false)

    private fun crashFile(app: Application): File =
        File(app.filesDir, "crash_last.log")

    /** 安装全局崩溃处理器（幂等）。 */
    fun install(app: Application) {
        if (!installed.compareAndSet(false, true)) return
        defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val report = buildReport(app, thread, throwable)
            runCatching { crashFile(app).writeText(report) }
            runCatching { copyToClipboard(app, report) }
            // 交给默认 handler 真正结束进程（通常杀进程）；没有则直接退出
            runCatching { defaultHandler?.uncaughtException(thread, throwable) }
                .onFailure { run { android.os.Process.killProcess(android.os.Process.myPid()); while (true) Thread.sleep(1000) } }
        }
    }

    private fun buildReport(app: Application, thread: Thread, t: Throwable): String {
        val sb = StringBuilder()
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        sb.append("Agentic 闪退报告\n")
        sb.append("时间: $ts\n")
        sb.append("设备: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.SDK_INT}\n")
        val pkg = runCatching {
            val pi = app.packageManager.getPackageInfo(app.packageName, 0)
            "v${pi.versionName}(${pi.versionCode})"
        }.getOrDefault("unknown")
        sb.append("App: ${app.packageName} $pkg\n")
        // 便于判断是否 SAF provider 相关
        val expose = runCatching {
            (app as? App)?.settings?.settings?.value?.exposeWorkspaceInFileManager
        }.getOrDefault(null)
        sb.append("SAF 工作区开关: ${expose ?: "读取失败"}\n")
        sb.append("崩溃线程: ${thread.name}\n")
        sb.append("=".repeat(48)).append("\n")
        sb.append(t.toString()).append('\n')
        t.stackTrace.forEach { sb.append(it.toString()).append('\n') }
        var cause = t
        while (cause.cause !== null && cause.cause !== cause) {
            cause = cause.cause!!
            sb.append("Caused by: ").append(cause.toString()).append('\n')
            cause.stackTrace.forEach { sb.append(it.toString()).append('\n') }
        }
        return sb.toString()
    }

    /** 上次崩溃日志（无则 null）。 */
    fun lastCrash(app: Application): String? =
        runCatching {
            val f = crashFile(app)
            if (f.exists()) f.readText() else null
        }.getOrNull()

    fun clear(app: Application) {
        runCatching { crashFile(app).delete() }
    }

    fun copyToClipboard(app: Application, text: String) {
        runCatching {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("Agentic crash report", text))
        }
    }
}
