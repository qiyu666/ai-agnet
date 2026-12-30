package com.agnet.app

import android.app.Application
import com.agnet.app.agent.ToolRegistry
import com.agnet.app.api.OpenAIClient
import com.agnet.app.data.db.AppDatabase
import com.agnet.app.data.repo.ChatRepository
import com.agnet.app.data.repo.MemoryRepository
import com.agnet.app.data.repo.SettingsRepository
import com.agnet.app.dev.RootfsManager
import java.io.File

class App : Application() {
    lateinit var db: AppDatabase
        private set
    lateinit var chatRepo: ChatRepository
        private set
    lateinit var memoryRepo: MemoryRepository
        private set
    lateinit var settings: SettingsRepository
        private set
    lateinit var rootfs: RootfsManager
        private set

    /** 默认工作区：文件工具、文件管理器、proot（挂载到 /root/workspace）共用。 */
    lateinit var workspace: File
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        val dao = AppDatabase.build(this)
        db = dao.db
        chatRepo = ChatRepository(dao.convDao, dao.msgDao)
        memoryRepo = MemoryRepository(dao.memoryDao)
        settings = SettingsRepository(this)
        rootfs = RootfsManager(this)
        workspace = File(filesDir, "workspace").apply { mkdirs() }
    }

    /**
     * 当前工作目录：用户在设置里填写的路径（非空且可用时），否则默认工作区。
     */
    fun workDir(): File {
        val custom = settings.settings.value.workDir.trim()
        if (custom.isNotEmpty()) {
            val f = File(custom)
            if (f.isDirectory || runCatching { f.mkdirs() }.getOrDefault(false)) return f
        }
        return workspace.apply { mkdirs() }
    }

    fun llm(): OpenAIClient = OpenAIClient()
    fun tools(): ToolRegistry = ToolRegistry(this)
}
