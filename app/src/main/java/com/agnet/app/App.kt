package com.agnet.app

import android.app.Application
import com.agnet.app.agent.ToolRegistry
import com.agnet.app.api.OpenAIClient
import com.agnet.app.data.db.AppDatabase
import com.agnet.app.data.repo.ChatRepository
import com.agnet.app.data.repo.SettingsRepository
import com.agnet.app.dev.RootfsManager
import java.io.File

class App : Application() {
    lateinit var db: AppDatabase
        private set
    lateinit var chatRepo: ChatRepository
        private set
    lateinit var settings: SettingsRepository
        private set
    lateinit var rootfs: RootfsManager
        private set

    /** AI workspace shared by file tools and bind-mounted into proot at /root/workspace. */
    lateinit var workspace: File
        private set

    override fun onCreate() {
        super.onCreate()
        val dao = AppDatabase.build(this)
        db = dao.db
        chatRepo = ChatRepository(dao.convDao, dao.msgDao)
        settings = SettingsRepository(this)
        rootfs = RootfsManager(this)
        workspace = File(filesDir, "workspace").apply { mkdirs() }
    }

    fun llm(): OpenAIClient = OpenAIClient()
    fun tools(): ToolRegistry = ToolRegistry(this)
}
