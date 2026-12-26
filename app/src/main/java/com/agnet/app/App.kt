package com.agnet.app

import android.app.Application
import androidx.room.Room
import com.agnet.app.api.OpenAIClient
import com.agnet.app.data.db.AppDatabase
import com.agnet.app.data.repo.ChatRepository
import com.agnet.app.data.repo.SettingsRepository
import com.agnet.app.agent.ToolRegistry

class App : Application() {
    lateinit var db: AppDatabase
        private set
    lateinit var chatRepo: ChatRepository
        private set
    lateinit var settings: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val dao = AppDatabase.build(this)
        db = dao.db
        chatRepo = ChatRepository(dao.convDao, dao.msgDao)
        settings = SettingsRepository(this)
    }

    fun llm(): OpenAIClient = OpenAIClient()
    fun tools(): ToolRegistry = ToolRegistry(settings)
}
