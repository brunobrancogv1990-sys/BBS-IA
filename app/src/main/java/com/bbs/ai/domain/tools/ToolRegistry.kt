package com.bbs.ai.domain.tools

import android.content.Context
import com.bbs.ai.data.repository.TaskRepository
import com.bbs.ai.domain.memory.MemoryProvider

/**
 * Monta o conjunto de ferramentas reais disponíveis para o agente.
 * Cada ferramenta aqui tem implementação de verdade e é oferecida ao
 * modelo no ciclo de function calling.
 */
class ToolRegistry(
    context: Context,
    memory: MemoryProvider,
    tasks: TaskRepository,
    conversationIdProvider: () -> Long?
) {
    private val appContext = context.applicationContext
    private val workspace = FileWorkspace(appContext)

    val tools: List<AiTool> = listOf(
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
        GlobalActionTool()
    )

    private val byName: Map<String, AiTool> = tools.associateBy { it.name }

    fun find(name: String): AiTool? = byName[name]
}
