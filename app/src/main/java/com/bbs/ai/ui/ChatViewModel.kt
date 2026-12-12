package com.bbs.ai.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bbs.ai.data.ConversationContext
import com.bbs.ai.data.api.ApiException
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.memory.RoomMemoryProvider
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.data.prefs.SettingsRepository
import com.bbs.ai.data.judicial.DataJudClient
import com.bbs.ai.data.offline.ConnectivityMonitor
import com.bbs.ai.data.repository.ChatRepository
import com.bbs.ai.data.repository.JudicialRepository
import com.bbs.ai.data.repository.LearningRepository
import com.bbs.ai.data.repository.MissionRepository
import com.bbs.ai.data.repository.TaskRepository
import com.bbs.ai.domain.judicial.AVISO_HOMONIMOS
import com.bbs.ai.domain.judicial.CnjNumber
import com.bbs.ai.domain.judicial.queryPorNome
import com.bbs.ai.domain.judicial.queryPorNumero
import com.bbs.ai.domain.judicial.relatorioProcesso
import com.bbs.ai.domain.judicial.tribunalDoNumero
import com.bbs.ai.domain.learning.LearningRecord
import com.bbs.ai.domain.learning.learningStatsText
import com.bbs.ai.domain.learning.computeLearningStats
import com.bbs.ai.domain.model.MonitoredProcess
import com.bbs.ai.missions.JudicialMonitorScheduler
import java.io.File
import com.bbs.ai.domain.agents.AgentEngine
import com.bbs.ai.domain.agents.AgentEvent
import com.bbs.ai.domain.agents.ConfirmationDecision
import com.bbs.ai.domain.agents.SystemPrompt
import com.bbs.ai.domain.missions.MissionStatus
import com.bbs.ai.domain.missions.wantsBackgroundMission
import com.bbs.ai.domain.model.AgentTask
import com.bbs.ai.domain.model.Mission
import com.bbs.ai.domain.model.MissionStep
import com.bbs.ai.missions.MissionScheduler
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
    private val appContext: Context,
    private val chatRepository: ChatRepository,
    private val taskRepository: TaskRepository,
    private val missionRepository: MissionRepository,
    private val judicialRepository: JudicialRepository,
    private val learningRepository: LearningRepository,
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

    val missions: StateFlow<List<Mission>> =
        missionRepository.observeMissions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val monitoredProcesses: StateFlow<List<MonitoredProcess>> =
        judicialRepository.observeProcesses()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val learningRecords: StateFlow<List<LearningRecord>> =
        learningRepository.observeRecent()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Resultado da busca judicial feita na tela Judicial. */
    private val _judicialResult = MutableStateFlow<String?>(null)
    val judicialResult = _judicialResult.asStateFlow()

    private val _judicialBusy = MutableStateFlow(false)
    val judicialBusy = _judicialBusy.asStateFlow()

    /** Há internet agora? (modo offline/online) */
    fun isOnline(): Boolean = ConnectivityMonitor.isOnline(appContext)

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
                    baseUrl = settings.effectiveBaseUrl,
                    apiKey = settings.effectiveApiKey,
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
    fun sendMessage(text: String, imageBase64: String? = null) {
        val content = text.trim().ifBlank {
            if (imageBase64 != null) "Analise esta imagem e me diga o que vê." else ""
        }
        if (content.isEmpty() || _isLoading.value) return
        val settings = _settings.value
        if (settings == null || settings.effectiveApiKey.isBlank()) {
            _error.value =
                ("Para a BBS IA trabalhar, configure o servidor dela " +
                    "(endereço + token) ou cole uma chave de API em Configurações. " +
                    "A chave do Gemini fica guardada no servidor, nunca no aplicativo.")
            return
        }
        // "Continue trabalhando mesmo se eu fechar o app" vira missão.
        if (wantsBackgroundMission(content)) {
            startMission(content)
            return
        }
        // Sem internet: a ordem entra na fila como missão e retoma
        // sozinha quando a conexão voltar (nada se perde).
        if (!isOnline()) {
            _error.value = ConnectivityMonitor.OFFLINE_NOTICE
            startMission(content)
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
                    .let { msgs ->
                        if (imageBase64 == null || msgs.isEmpty()) msgs
                        else msgs.dropLast(1) + msgs.last().copy(
                            imageBase64 = imageBase64
                        )
                    }
                val systemPrompt = SystemPrompt.build(
                    extraInstruction = settings.systemPrompt,
                    memories = memoryProvider.recent(limit = 20),
                    activeTasks = taskRepository.activeTasks(limit = 10),
                    accessibilityEnabled = accessibilityEnabled(),
                    teacherMode = settings.teacherMode,
                    online = isOnline()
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
                // Trabalho com ferramentas vira registro em Missões, para
                // o Bruno ver o histórico do que foi executado.
                if (_panelSteps.value.any { it.ferramenta != null }) {
                    runCatching {
                        missionRepository.recordCompletedMission(
                            objective = content,
                            report = reply,
                            conversationId = conversationId
                        )
                    }
                }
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

    // ------------------------------------------------------------------
    // Missões em segundo plano
    // ------------------------------------------------------------------

    fun observeMissionSteps(missionId: Long): kotlinx.coroutines.flow.Flow<List<MissionStep>> =
        missionRepository.observeSteps(missionId)

    /**
     * Transforma a ordem numa missão persistente executada em segundo
     * plano (continua com o aplicativo fechado) e avisa no chat.
     */
    fun startMission(text: String) {
        val objective = text.trim()
        if (objective.isEmpty()) return
        val settings = _settings.value
        if (settings == null || settings.effectiveApiKey.isBlank()) {
            _error.value =
                ("Para a BBS IA trabalhar, configure o servidor dela " +
                    "(endereço + token) ou cole uma chave de API em Configurações. " +
                    "A chave do Gemini fica guardada no servidor, nunca no aplicativo.")
            return
        }
        viewModelScope.launch {
            var conversationId = _currentConversationId.value
            if (conversationId == null) {
                conversationId = chatRepository.createConversation(objective)
                _currentConversationId.value = conversationId
                ConversationContext.currentId = conversationId
                messagesJob?.cancel()
                messagesJob = viewModelScope.launch {
                    chatRepository.observeMessages(conversationId).collect {
                        _messages.value = it
                    }
                }
            }
            chatRepository.addMessage(conversationId, Role.USER, objective)
            val missionId = missionRepository.createMission(objective, conversationId)
            MissionScheduler.enqueue(appContext, missionId)
            chatRepository.addMessage(
                conversationId,
                Role.ASSISTANT,
                "Missão #$missionId criada e trabalhando em segundo plano. " +
                    "Você pode fechar o aplicativo: as etapas que não dependem " +
                    "da tela continuam, e eu aviso por notificação o progresso, " +
                    "a conclusão ou se precisar da sua autorização. " +
                    "Acompanhe, pause ou cancele na tela de Missões (ícone de foguete)."
            )
        }
    }

    fun pauseMission(id: Long) {
        viewModelScope.launch {
            MissionScheduler.cancel(appContext, id)
            missionRepository.updateState(
                id, MissionStatus.PAUSADA,
                "Pausada por você. O andamento está salvo; retome quando quiser."
            )
        }
    }

    fun resumeMission(id: Long) {
        viewModelScope.launch {
            missionRepository.updateState(
                id, MissionStatus.PENDENTE,
                "Retomando do ponto salvo…"
            )
            MissionScheduler.enqueue(appContext, id)
        }
    }

    fun cancelMission(id: Long) {
        viewModelScope.launch {
            MissionScheduler.cancel(appContext, id)
            missionRepository.updateState(
                id, MissionStatus.CANCELADA,
                "Cancelada por você."
            )
        }
    }

    /** Bruno autoriza ou recusa a ação sensível pendente da missão. */
    fun decideMissionAuthorization(id: Long, approved: Boolean) {
        viewModelScope.launch {
            missionRepository.decideAuthorization(id, approved)
            missionRepository.updateState(
                id, MissionStatus.PENDENTE,
                if (approved) {
                    "Autorização recebida; retomando a missão…"
                } else {
                    "Recusa registrada; a missão continua sem aquela ação."
                }
            )
            MissionScheduler.enqueue(appContext, id)
        }
    }

    fun deleteMission(id: Long) {
        viewModelScope.launch {
            MissionScheduler.cancel(appContext, id)
            missionRepository.deleteMission(id)
        }
    }

    // ------------------------------------------------------------------
    // Judicial (DataJud/CNJ)
    // ------------------------------------------------------------------

    /** Busca processo por número CNJ ou por nome+tribunal, na tela Judicial. */
    fun searchProcess(numero: String, nome: String, tribunalAlias: String) {
        if (_judicialBusy.value) return
        viewModelScope.launch {
            _judicialBusy.value = true
            _judicialResult.value = null
            try {
                val settings = _settings.value ?: settingsRepository.load()
                val client = DataJudClient()
                _judicialResult.value = when {
                    numero.isNotBlank() -> {
                        val cnj = CnjNumber.parse(numero)
                        if (cnj == null) {
                            "Número inválido: o padrão CNJ tem 20 dígitos " +
                                "(NNNNNNN-DD.AAAA.J.TR.OOOO)."
                        } else {
                            val tribunal = tribunalDoNumero(cnj)
                            if (tribunal == null) {
                                "Não identifiquei índice público do CNJ para este " +
                                    "número. Use a consulta oficial do tribunal."
                            } else {
                                val found = client.search(
                                    tribunal.alias,
                                    queryPorNumero(cnj.digitos),
                                    settings.datajudApiKey
                                )
                                if (found.isEmpty()) {
                                    "Processo ${cnj.formatado} não encontrado na " +
                                        "base pública do CNJ (${tribunal.nome}). " +
                                        "Pode ser sigiloso, recente ou número errado; " +
                                        "não prova que não existe."
                                } else {
                                    found.joinToString("\n\n---\n\n") {
                                        relatorioProcesso(it, tribunal.nome)
                                    }
                                }
                            }
                        }
                    }
                    nome.isNotBlank() && tribunalAlias.isNotBlank() -> {
                        val found = client.search(
                            tribunalAlias.trim(),
                            queryPorNome(nome.trim()),
                            settings.datajudApiKey
                        )
                        if (found.isEmpty()) {
                            "Nenhum processo público encontrado para \"$nome\" " +
                                "em $tribunalAlias. A base nem sempre traz nomes " +
                                "das partes; isso não prova que não existe.\n\n" +
                                AVISO_HOMONIMOS
                        } else {
                            "Encontrados ${found.size} processo(s):\n\n" +
                                found.take(10).joinToString("\n\n---\n\n") {
                                    relatorioProcesso(it, tribunalAlias)
                                } + "\n\n" + AVISO_HOMONIMOS
                        }
                    }
                    else -> "Informe o número CNJ ou o nome + tribunal " +
                        "(ex.: api_publica_tjes para o TJ do Espírito Santo)."
                }
            } catch (e: Exception) {
                _judicialResult.value =
                    "Falha na consulta: ${e.message ?: "erro inesperado"}"
            } finally {
                _judicialBusy.value = false
            }
        }
    }

    fun startMonitoringProcess(numero: String, apelido: String) {
        viewModelScope.launch {
            _judicialBusy.value = true
            try {
                val settings = _settings.value ?: settingsRepository.load()
                val process = judicialRepository.startMonitoring(
                    numero, apelido, settings.datajudApiKey
                )
                JudicialMonitorScheduler.schedule(appContext)
                _judicialResult.value =
                    "Monitoramento ativo: \"${process.apelido}\" " +
                        "(${process.tribunalNome}). Aviso por notificação " +
                        "quando houver movimentação nova.\n\n" +
                        process.ultimoResumo
            } catch (e: Exception) {
                _judicialResult.value =
                    "Não consegui monitorar: ${e.message ?: "erro inesperado"}"
            } finally {
                _judicialBusy.value = false
            }
        }
    }

    fun toggleProcessMonitoring(id: Long, ativo: Boolean) {
        viewModelScope.launch { judicialRepository.setAtivo(id, ativo) }
    }

    fun deleteMonitoredProcess(id: Long) {
        viewModelScope.launch { judicialRepository.delete(id) }
    }

    /** Estatísticas de aprendizado para a tela de Missões. */
    fun learningSummary(records: List<LearningRecord>): String =
        learningStatsText(computeLearningStats(records))

    // ------------------------------------------------------------------
    // Central de arquivos
    // ------------------------------------------------------------------

    /** Arquivos da pasta de trabalho (com subpastas), mais recentes primeiro. */
    fun listWorkspaceFiles(): List<File> {
        val root = File(appContext.filesDir, "bbs_ia")
        if (!root.exists()) return emptyList()
        return root.walkTopDown().filter { it.isFile }.toList()
            .sortedByDescending { it.lastModified() }
    }

    fun workspaceRelativePath(file: File): String {
        val root = File(appContext.filesDir, "bbs_ia")
        return file.canonicalPath.removePrefix(root.canonicalPath).trimStart('/')
    }

    fun deleteWorkspaceFile(file: File) {
        try {
            file.delete()
        } catch (e: Exception) {
            // A tela recarrega a lista; falha aparece como arquivo presente.
        }
    }
}
