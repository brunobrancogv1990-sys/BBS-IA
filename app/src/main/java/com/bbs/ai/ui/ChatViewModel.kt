package com.bbs.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbs.ai.data.api.ApiException
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.data.prefs.SettingsRepository
import com.bbs.ai.data.repository.ChatRepository
import com.bbs.ai.domain.model.ChatMessage
import com.bbs.ai.domain.model.Conversation
import com.bbs.ai.domain.model.Role
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Quantidade máxima de mensagens enviadas como contexto para a IA. */
private const val MAX_HISTORY_MESSAGES = 30

class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val apiClient: ChatCompletionsClient
) : ViewModel() {

    val conversations: StateFlow<List<Conversation>> =
        chatRepository.observeConversations()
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

    private var messagesJob: Job? = null

    init {
        viewModelScope.launch { _settings.value = settingsRepository.load() }
    }

    fun selectConversation(id: Long?) {
        _currentConversationId.value = id
        _error.value = null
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

    fun sendMessage(text: String) {
        val content = text.trim()
        if (content.isEmpty() || _isLoading.value) return
        val settings = _settings.value
        if (settings == null || settings.apiKey.isBlank()) {
            _error.value = "Configure sua chave de API em Configurações para começar a conversar."
            return
        }
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            try {
                var conversationId = _currentConversationId.value
                if (conversationId == null) {
                    conversationId = chatRepository.createConversation(content)
                    _currentConversationId.value = conversationId
                    messagesJob?.cancel()
                    messagesJob = viewModelScope.launch {
                        chatRepository.observeMessages(conversationId).collect { _messages.value = it }
                    }
                }
                chatRepository.addMessage(conversationId, Role.USER, content)

                val history = chatRepository.lastMessages(conversationId, MAX_HISTORY_MESSAGES)
                val apiMessages = buildList {
                    if (settings.systemPrompt.isNotBlank()) {
                        add(ApiMessage("system", settings.systemPrompt))
                    }
                    history.forEach { add(ApiMessage(it.role.value, it.content)) }
                }
                val reply = apiClient.chat(
                    baseUrl = settings.baseUrl,
                    apiKey = settings.apiKey,
                    model = settings.model,
                    messages = apiMessages
                )
                chatRepository.addMessage(conversationId, Role.ASSISTANT, reply)
            } catch (e: ApiException) {
                _error.value = e.message
            } catch (e: Exception) {
                _error.value = "Erro inesperado: ${e.message ?: "tente novamente"}"
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            chatRepository.deleteConversation(id)
            if (_currentConversationId.value == id) selectConversation(null)
        }
    }
}
