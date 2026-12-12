package com.bbs.ai.domain.tools

import android.content.Context
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.judicial.DataJudClient
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.data.repository.JudicialRepository
import com.bbs.ai.data.repository.LearningRepository
import com.bbs.ai.data.repository.MissionRepository
import com.bbs.ai.data.repository.TaskRepository
import com.bbs.ai.domain.memory.MemoryProvider
import com.bbs.ai.voice.VoiceManager

/**
 * Monta o conjunto de ferramentas reais disponíveis para o agente.
 * Cada ferramenta aqui tem implementação de verdade e é oferecida ao
 * modelo no ciclo de function calling.
 */
class ToolRegistry(
    context: Context,
    memory: MemoryProvider,
    tasks: TaskRepository,
    missions: MissionRepository,
    judicial: JudicialRepository,
    learning: LearningRepository,
    voiceManager: VoiceManager,
    apiClient: ChatCompletionsClient,
    settingsProvider: suspend () -> AiSettings,
    conversationIdProvider: () -> Long?
) {
    private val appContext = context.applicationContext
    private val workspace = FileWorkspace(appContext)

    private val baseTools: List<AiTool> = listOf(
        // Memória persistente
        SaveMemoryTool(memory),
        SearchMemoryTool(memory),
        DeleteMemoryTool(memory),
        // Tarefas
        CreateTaskTool(tasks, conversationIdProvider),
        UpdateTaskTool(tasks),
        ListTasksTool(tasks),
        // Internet
        WebSearchTool(),
        ReadWebPageTool(),
        // Arquivos e documentos
        ListFilesTool(workspace),
        ReadFileTool(workspace),
        WriteFileTool(workspace),
        CreatePdfTool(workspace),
        ShareFileTool(appContext, workspace),
        // Aplicativos e ações do aparelho
        ListAppsTool(appContext),
        OpenAppTool(appContext),
        OpenLinkTool(appContext),
        ShareTextTool(appContext),
        DialTool(appContext),
        // Controle da tela (acessibilidade, com permissão do Bruno)
        ReadScreenTool(),
        TapScreenTool(),
        TypeOnScreenTool(),
        ScrollScreenTool(),
        GlobalActionTool(),
        // Missões em segundo plano (continua com o app fechado)
        CreateMissionTool(appContext, missions, conversationIdProvider),
        // Navegador automatizável dentro do aplicativo
        BrowserOpenTool(appContext),
        BrowserReadTool(),
        BrowserClickTool(),
        BrowserFillTool(),
        BrowserBackTool(),
        // Visão de tela (captura com consentimento + modelo de visão)
        CaptureAndAnalyzeScreenTool(appContext, apiClient, settingsProvider),
        // Analisador de corridas (99)
        RideAnalyzerTool(),
        // Judicial (DataJud/CNJ): pesquisa e monitoramento de processos
        SearchProcessTool(DataJudClient(), settingsProvider),
        MonitorProcessTool(appContext, judicial, settingsProvider),
        // Multimídia: imagem gratuita, vídeo MP4 local, narração
        GenerateImageTool(workspace),
        CreatePresentationVideoTool(workspace),
        ExportNarrationTool(workspace, voiceManager),
        PostInstagramTool(appContext, workspace),
        // Documentos e projetos
        CreateSpreadsheetTool(workspace),
        ReadDocumentTool(workspace, apiClient, settingsProvider),
        OrganizeFilesTool(workspace),
        CreateProjectTool(workspace),
        // Finanças: dólar e ações B3 (fontes gratuitas)
        MarketTool(),
        // Aprendizado contínuo
        RecordLearningTool(learning),
        QueryLearningTool(learning),
        // Multiagente: catálogo dos 20 especialistas
        ListAgentsTool()
    )

    // Delegação multiagente: enxerga o conjunto completo para montar
    // o subconjunto de ferramentas de cada especialista.
    private val delegateTool = DelegateToAgentTool(
        apiClient = apiClient,
        allToolsProvider = { tools },
        tasks = tasks,
        learning = learning,
        conversationIdProvider = conversationIdProvider
    )

    val tools: List<AiTool> = baseTools + delegateTool

    private val byName: Map<String, AiTool> = tools.associateBy { it.name }

    fun find(name: String): AiTool? = byName[name]
}
