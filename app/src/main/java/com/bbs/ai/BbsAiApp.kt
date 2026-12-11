package com.bbs.ai

import android.app.Application
import androidx.room.Room
import com.bbs.ai.accessibility.AccessibilityController
import com.bbs.ai.data.ConversationContext
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.MIGRATION_1_2
import com.bbs.ai.data.memory.RoomMemoryProvider
import com.bbs.ai.data.prefs.SettingsRepository
import com.bbs.ai.data.repository.ChatRepository
import com.bbs.ai.data.repository.TaskRepository
import com.bbs.ai.domain.agents.AgentEngine
import com.bbs.ai.domain.tools.ToolRegistry
import com.bbs.ai.voice.VoiceManager

/**
 * Ponto de entrada do aplicativo: monta as dependências da BBS IA
 * (sem frameworks externos de injeção).
 */
class BbsAiApp : Application() {

    lateinit var chatRepository: ChatRepository
        private set
    lateinit var taskRepository: TaskRepository
        private set
    lateinit var memoryProvider: RoomMemoryProvider
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var apiClient: ChatCompletionsClient
        private set
    lateinit var agentEngine: AgentEngine
        private set
    lateinit var voiceManager: VoiceManager
        private set

    /** O controle do aparelho (acessibilidade) está ativado pelo Bruno? */
    fun isAccessibilityEnabled(): Boolean =
        AccessibilityController.isEnabledInSettings(applicationContext)

    override fun onCreate() {
        super.onCreate()
        val db = Room.databaseBuilder(this, AppDatabase::class.java, "bbs_ai.db")
            .addMigrations(MIGRATION_1_2)
            .build()
        chatRepository = ChatRepository(db)
        taskRepository = TaskRepository(db)
        memoryProvider = RoomMemoryProvider(db)
        settingsRepository = SettingsRepository(applicationContext)
        apiClient = ChatCompletionsClient()
        voiceManager = VoiceManager(applicationContext)
        val registry = ToolRegistry(
            context = applicationContext,
            memory = memoryProvider,
            tasks = taskRepository,
            conversationIdProvider = { ConversationContext.currentId }
        )
        agentEngine = AgentEngine(apiClient, registry.tools) { conversationId, taskId, step, status, detail ->
            taskRepository.logStep(conversationId, taskId, step, status, detail)
        }
    }
}
