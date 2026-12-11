package com.bbs.ai

import android.app.Application
import androidx.room.Room
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.prefs.SettingsRepository
import com.bbs.ai.data.repository.ChatRepository

/** Ponto de entrada do aplicativo: monta as dependências (sem frameworks externos). */
class BbsAiApp : Application() {

    lateinit var chatRepository: ChatRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var apiClient: ChatCompletionsClient
        private set

    override fun onCreate() {
        super.onCreate()
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "bbs_ai.db").build()
        chatRepository = ChatRepository(db)
        settingsRepository = SettingsRepository(applicationContext)
        apiClient = ChatCompletionsClient()
    }
}
