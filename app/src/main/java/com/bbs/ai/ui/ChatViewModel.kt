package com.bbs.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbs.ai.data.ConversationContext
import com.bbs.ai.data.api.ApiException
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.memory.RoomMemoryProvider
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.data.prefs.SettingsRepository
import com.bbs.ai.data.repository.ChatRepository
import com.bbs.ai.data.repository.TaskRepository
import com.bbs.ai.domain.agents.AgentEngine
import com.bbs.ai.domain.agents.AgentEvent
import com.bbs.ai.domain.agents.ConfirmationDecision
import com.bbs.ai.domain.agents.SystemPrompt
import com.bbs.ai.domain.model.AgentTask
import com.bbs.ai.domain.model.ChatMessage
import com.bbs.ai.domain.model.Conversation
import com.bbs.ai.domain.model.Role
import com.bbs.ai.voice.VoiceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Quantidade máxima de mensagens enviadas como contexto para a IA. */
private const val MAX_HISTORY_MESSAGES = 30

/** Um passo mostrado no painel de execução. */
data class PanelStep(
    val id: Long,
    val ferramenta: String?,
    val texto: String,
    val status: PanelStatus
)

enum class PanelStatus {
    PLANO, EXECUTANDO, OK, ERRO, AUTORIZACAO, PROBLEMA
}

/** Ação sensível esperando a decisão do Bruno. */
data class PendingConfirmation(
    val descricao: String,
    val decision: CompletableDeferred<ConfirmationDecision>
)

class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val taskRepository: TaskRepository,
    private val memoryProvider: RoomMemoryProvider,
    private val settingsRepository: SettingsRepository,
    private val apiClient: ChatCompletionsClient,
    private val agentEngine: AgentEngine,
    private val voiceManager: VoiceManager,
    private val accessibilityEnabled: () -> Boolean
) : ViewModel() {

    val conversations: StateFlow<List<Conversation>> =
        chatRepository.observeConversations()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasks: StateFlow<List<AgentTask>> =
        taskRepository.observeTasks()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _currentConversationId = MutableStateFlow<Long?>(null)
    val currentConversationId = _currentConversationId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages = _messages.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _settings = MutableStateFlow<AiSettings?>(null)
    val settings = _settings.asStateFlow()

    private val _panelSteps = MutableStateFlow<List<PanelStep>>(emptyList())
    val panelSteps = _panelSteps.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation = _pendingConfirmation.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening = _isListening.asStateFlow()

    /** Texto reconhecido por voz, para a tela colocar no campo de entrada. */
    private val _voiceText = MutableStateFlow<String?>(null)
    val voiceText = _voiceText.asStateFlow()

    private var messagesJob: Job? = null
    private var runJob: Job? = null
    private var panelStepId = 0L

    init {
        viewModelScope.launch { _settings.value = settingsRepository.load() }
    }

    fun selectConversation(id: Long?) {
        _currentConversationId.value = id
        ConversationContext.currentId = id
        _error.value = null
        _panelSteps.value = emptyList()
        messagesJob?.cancel()
        if (id == null) {
            _messages.value = emptyList()
        } else {
            messagesJob = viewModelScope.launch {
                chatRepository.observeMessages(id).collect { _messages.value = it }
            }
        }
    }

    fun newChat() = selectConversation(null)

    fun clearError() {
        _error.value = null
    }

    suspend fun saveSettings(settings: AiSettings): Result<Unit> {
        return try {
            settingsRepository.save(settings)
            _settings.value = settings
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Envia uma mensagem curta de teste ao provedor configurado. */
    suspend fun testConnection(settings: AiSettings): Result<String> {
        return try {
            Result.success(
                apiClient.chat(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    messages = listOf(ApiMessage("user", "Olá! Responda apenas: conexão ok."))
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Recebe uma ordem do Bruno e roda o agente executor:
     * planeja, usa ferramentas, pede autorização nas ações sensíveis,
     * verifica resultados e entrega o trabalho (ou o bloqueio exato).
     */
    fun sendMessage(text: String) {
        val content = text.trim()
        if (content.isEmpty() || _isLoading.value) return
        val settings = _settings.value
        if (settings == null || settings.apiKey.isBlank()) {
            _error.value =
                "Configure sua chave de API em Configurações para a BBS IA começar a trabalhar."
            return
        }
        runJob = viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            _panelSteps.value = emptyList()
            try {
                var conversationId = _currentConversationId.value
                if (conversationId == null) {
                    conversationId = chatRepository.createConversation(content)
                    _currentConversationId.value = conversationId
                    ConversationContext.currentId = conversationId
                    messagesJob?.cancel()
                    messagesJob = viewModelScope.launch {
                        chatRepository.observeMessages(conversationId).collect {
                            _messages.value = it
                        }
                    }
                }
                chatRepository.addMessage(conversationId, Role.USER, content)

                val history = chatRepository
                    .lastMessages(conversationId, MAX_HISTORY_MESSAGES)
                    .map { ApiMessage(it.role.value, it.content) }
                val systemPrompt = SystemPrompt.build(
                    extraInstruction = settings.systemPrompt,
                    memories = memoryProvider.recent(limit = 20),
                    activeTasks = taskRepository.activeTasks(limit = 10),
                    accessibilityEnabled = accessibilityEnabled()
                )

                val reply = agentEngine.run(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    history = history,
                    conversationId = conversationId,
                    onEvent = { event -> onAgentEvent(event) },
                    confirm = { descricao -> awaitConfirmation(descricao) }
                )
                chatRepository.addMessage(conversationId, Role.ASSISTANT, reply)
                if (settings.voiceReplies) {
                    voiceManager.speak(reply)
                }
            } catch (e: CancellationException) {
                addPanelStep(
                    ferramenta = null,
                    texto = "Execução interrompida por você. O andamento ficou salvo " +
                        "nas tarefas e na memória.",
                    status = PanelStatus.PROBLEMA
                )
                // Se havia um pedido de autorização aberto, fecha como cancelado.
                _pendingConfirmation.value?.decision
                    ?.complete(ConfirmationDecision.CANCELAR)
                _pendingConfirmation.value = null
            } catch (e: ApiException) {
                _error.value = e.message
            } catch (e: Exception) {
                _error.value = "Erro inesperado: ${e.message ?: "tente novamente"}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    /** Para a execução atual (o andamento já feito fica salvo). */
    fun cancelRun() {
        runJob?.cancel()
    }

    private suspend fun awaitConfirmation(descricao: String): ConfirmationDecision {
        val deferred = CompletableDeferred<ConfirmationDecision>()
        _pendingConfirmation.value = PendingConfirmation(descricao, deferred)
        return try {
            deferred.await()
        } finally {
            if (_pendingConfirmation.value?.decision === deferred) {
                _pendingConfirmation.value = null
            }
        }
    }

    /** Decisão do Bruno no diálogo de autorização. */
    fun answerConfirmation(decision: ConfirmationDecision) {
        _pendingConfirmation.value?.decision?.complete(decision)
        _pendingConfirmation.value = null
    }

    private fun onAgentEvent(event: AgentEvent) {
        when (event) {
            is AgentEvent.Plano ->
                addPanelStep(null, event.texto, PanelStatus.PLANO)
            is AgentEvent.Executando ->
                addPanelStep(event.ferramenta, event.descricao, PanelStatus.EXECUTANDO)
            is AgentEvent.Resultado -> {
                // Atualiza o passo "executando" correspondente.
                val steps = _panelSteps.value.toMutableList()
                val index = steps.indexOfLast {
                    it.ferramenta == event.ferramenta && it.status == PanelStatus.EXECUTANDO
                }
                val status = if (event.sucesso) PanelStatus.OK else PanelStatus.ERRO
                if (index >= 0) {
                    val previous = steps[index]
                    steps[index] = previous.copy(
                        texto = "${previous.texto}\n${event.resumo}",
                        status = status
                    )
                    _panelSteps.value = steps
                } else {
                    addPanelStep(event.ferramenta, event.resumo, status)
                }
            }
            is AgentEvent.AguardandoAutorizacao ->
                addPanelStep(null, "Aguardando sua autorização: ${event.descricao}",
                    PanelStatus.AUTORIZACAO)
            is AgentEvent.Problema ->
                addPanelStep(null, event.mensagem, PanelStatus.PROBLEMA)
            is AgentEvent.Concluido -> Unit // a resposta final vira mensagem do chat
        }
    }

    private fun addPanelStep(ferramenta: String?, texto: String, status: PanelStatus) {
        panelStepId++
        _panelSteps.value = _panelSteps.value + PanelStep(
            id = panelStepId,
            ferramenta = ferramenta,
            texto = texto,
            status = status
        )
    }

    // ------------------------------------------------------------------
    // Voz
    // ------------------------------------------------------------------

    /** Começa a ouvir (a permissão do microfone é pedida pela tela antes). */
    fun startVoiceInput() {
        if (_isListening.value) return
        voiceManager.startListening(
            onListening = { _isListening.value = true },
            onResult = { text ->
                _isListening.value = false
                _voiceText.value = text
            },
            onError = { message ->
                _isListening.value = false
                _error.value = message
            }
        )
    }

    fun stopVoiceInput() {
        voiceManager.stopListening()
        _isListening.value = false
    }

    fun clearVoiceText() {
        _voiceText.value = null
    }

    fun speak(text: String) {
        voiceManager.speak(text)
    }

    fun stopSpeaking() {
        voiceManager.stopSpeaking()
    }

    // ------------------------------------------------------------------
    // Conversas e tarefas
    // ------------------------------------------------------------------

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            chatRepository.deleteConversation(id)
            if (_currentConversationId.value == id) selectConversation(null)
        }
    }

    fun deleteTask(id: Long) {
        viewModelScope.launch { taskRepository.deleteTask(id) }
    }

    fun completeTask(id: Long) {
        viewModelScope.launch {
            taskRepository.updateTask(id, "concluida", "Marcada como concluída pelo Bruno.")
        }
    }
}
