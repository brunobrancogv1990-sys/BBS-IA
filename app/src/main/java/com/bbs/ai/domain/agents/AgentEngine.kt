package com.bbs.ai.domain.agents

import com.bbs.ai.data.api.ApiException
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.api.ToolDefinition
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.domain.missions.ExecutionContext
import com.bbs.ai.domain.missions.MissionPauseException
import com.bbs.ai.domain.tools.AiTool
import com.bbs.ai.domain.tools.ToolResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/** Rodadas máximas de ferramentas por ordem (protege custo e evita loop infinito). */
private const val MAX_TOOL_ROUNDS = 20

/** Execuções de ferramenta máximas por ordem. */
private const val MAX_TOOL_EXECUTIONS = 40

/** Falhas seguidas toleradas antes de parar e relatar o bloqueio. */
private const val MAX_CONSECUTIVE_FAILURES = 4

/** Limite de caracteres de cada resultado de ferramenta enviado ao modelo. */
private const val MAX_TOOL_OUTPUT_CHARS = 6000

/**
 * Motor do agente executor da BBS IA.
 *
 * Ciclo: o modelo recebe a ordem + memória + tarefas + ferramentas;
 * pede ferramentas; cada resultado volta para ele verificar e decidir
 * o próximo passo (tentar de novo, mudar o caminho ou concluir).
 * Ações sensíveis passam pelo portão de autorização do Bruno.
 * Cada passo é emitido para o painel de execução e gravado no
 * registro de execução (continuidade entre sessões).
 */
class AgentEngine(
    private val apiClient: ChatCompletionsClient,
    private val tools: List<AiTool>,
    /** Grava cada passo no registro de execução (continuidade). */
    private val logStep: suspend (
        conversationId: Long?,
        taskId: Long?,
        step: String,
        status: String,
        detail: String
    ) -> Unit
) : Agent {

    private val toolsByName: Map<String, AiTool> = tools.associateBy { it.name }

    override val name = "BBS IA"
    override val description =
        "Agente executor principal: interpreta ordens em português, planeja, " +
            "usa ferramentas reais, verifica resultados e conclui o trabalho."

    override suspend fun run(
        settings: AiSettings,
        systemPrompt: String,
        history: List<ApiMessage>,
        conversationId: Long?,
        onEvent: (AgentEvent) -> Unit,
        confirm: suspend (descricao: String) -> ConfirmationDecision,
        maxExecutions: Int,
        deadlineMillis: Long
    ): String {
        // Registra os controles desta execução para a delegação a
        // agentes especializados usar o mesmo portão/painel.
        val previousConfirm = ExecutionContext.confirmHandler
        val previousEvent = ExecutionContext.eventHandler
        val previousSettings = ExecutionContext.currentSettings
        ExecutionContext.confirmHandler = confirm
        ExecutionContext.eventHandler = onEvent
        ExecutionContext.currentSettings = settings
        try {
            return runInternal(
                settings, systemPrompt, history, conversationId,
                onEvent, confirm, maxExecutions, deadlineMillis
            )
        } finally {
            ExecutionContext.confirmHandler = previousConfirm
            ExecutionContext.eventHandler = previousEvent
            ExecutionContext.currentSettings = previousSettings
        }
    }

    private suspend fun runInternal(
        settings: AiSettings,
        systemPrompt: String,
        history: List<ApiMessage>,
        conversationId: Long?,
        onEvent: (AgentEvent) -> Unit,
        confirm: suspend (descricao: String) -> ConfirmationDecision,
        maxExecutions: Int,
        deadlineMillis: Long
    ): String {
        val messages = mutableListOf<ApiMessage>()
        messages.add(ApiMessage("system", systemPrompt))
        messages.addAll(history)

        val definitions = tools.map { tool ->
            ToolDefinition(tool.name, tool.description, tool.parametersSchema)
        }

        val approvedThisRun = mutableSetOf<String>()
        var executions = 0
        var consecutiveFailures = 0
        var toolsEnabled = true
        val stepSummaries = mutableListOf<String>()

        logStep(conversationId, null, "inicio", "info", "Ordem recebida; planejando.")

        for (round in 1..MAX_TOOL_ROUNDS) {
            currentCoroutineContext().ensureActive()
            if (System.currentTimeMillis() > deadlineMillis) {
                val stopText = buildStopReport(
                    "Atingi o limite de tempo configurado para esta execução. " +
                        "O andamento ficou salvo e pode ser retomado.",
                    stepSummaries
                )
                onEvent(AgentEvent.Problema(stopText))
                onEvent(AgentEvent.Concluido(stopText))
                logStep(conversationId, null, "limite_tempo", "erro", stopText.take(300))
                return stopText
            }

            var tentativasRede = 0
            val result = try {
                var resposta: com.bbs.ai.data.api.ChatResult? = null
                while (resposta == null) {
                    try {
                        resposta = apiClient.chatWithTools(
                    baseUrl = settings.effectiveBaseUrl,
                    apiKey = settings.effectiveApiKey,
                    model = settings.model,
                    messages = messages,
                            tools = if (toolsEnabled) definitions else emptyList()
                        )
                    } catch (e: ApiException) {
                        val codigo = e.httpCode ?: 0
                        val transitorio = codigo == 429 || codigo >= 500
                        if (!transitorio || tentativasRede >= 2) throw e
                        tentativasRede++
                        kotlinx.coroutines.delay(4_000L * tentativasRede)
                    }
                }
                resposta!!
            } catch (e: ApiException) {
                if (toolsEnabled && isToolsUnsupported(e)) {
                    // O modelo/provedor não aceita ferramentas: cai para
                    // conversa comum e avisa com clareza (sem fingir execução).
                    toolsEnabled = false
                    val warning =
                        "O modelo configurado (${settings.model}) não suporta ferramentas " +
                            "(function calling), então vou responder só com conversa, sem " +
                            "executar ações. Para a BBS IA executar tarefas, troque em " +
                            "Configurações para um modelo com suporte a ferramentas."
                    onEvent(AgentEvent.Problema(warning))
                    logStep(conversationId, null, "sem_ferramentas", "erro", warning)
                    continue
                }
                throw e
            }

            val content = result.content?.trim().orEmpty()

            if (result.toolCalls.isEmpty()) {
                val finalText = content.ifBlank {
                    "Terminei, mas o provedor não devolveu texto. Pode repetir o pedido?"
                }
                onEvent(AgentEvent.Concluido(finalText))
                logStep(conversationId, null, "concluido", "ok", finalText.take(300))
                return finalText
            }

            if (content.isNotBlank()) {
                onEvent(AgentEvent.Plano(content))
            }
            messages.add(
                ApiMessage(
                    role = "assistant",
                    content = content,
                    toolCalls = result.toolCalls
                )
            )

            for (call in result.toolCalls) {
                currentCoroutineContext().ensureActive()
                executions++
                if (executions > maxExecutions) {
                    val stopText = buildStopReport(
                        "Atingi o limite de ações desta ordem para não gastar créditos sem controle.",
                        stepSummaries
                    )
                    onEvent(AgentEvent.Problema(stopText))
                    onEvent(AgentEvent.Concluido(stopText))
                    logStep(conversationId, null, "limite", "erro", stopText.take(300))
                    return stopText
                }

                val tool = toolsByName[call.name]
                if (tool == null) {
                    val output = "Ferramenta desconhecida: ${call.name}. " +
                        "Use apenas as ferramentas oferecidas."
                    onEvent(AgentEvent.Resultado(call.name, false, output))
                    messages.add(ApiMessage("tool", output, toolCallId = call.id))
                    consecutiveFailures++
                    continue
                }

                val arguments = try {
                    if (call.argumentsJson.isBlank()) JSONObject()
                    else JSONObject(call.argumentsJson)
                } catch (e: Exception) {
                    val output = "Argumentos inválidos para ${call.name}: " +
                        "o JSON não pôde ser lido. Tente de novo com argumentos válidos."
                    onEvent(AgentEvent.Resultado(call.name, false, output))
                    messages.add(ApiMessage("tool", output, toolCallId = call.id))
                    consecutiveFailures++
                    continue
                }

                val description = try {
                    tool.describeAction(arguments)
                } catch (e: Exception) {
                    "Executar ${tool.name}"
                }
                onEvent(AgentEvent.Executando(tool.name, description))

                // Portão de autorização para ações sensíveis.
                var denied = false
                if (tool.requiresConfirmation(arguments) && tool.name !in approvedThisRun) {
                    onEvent(AgentEvent.AguardandoAutorizacao(description))
                    logStep(
                        conversationId, null, tool.name, "autorizacao", description
                    )
                    when (confirm(description)) {
                        ConfirmationDecision.CONFIRMAR -> Unit
                        ConfirmationDecision.PERMITIR_NA_EXECUCAO ->
                            approvedThisRun.add(tool.name)
                        ConfirmationDecision.CANCELAR -> denied = true
                    }
                }

                val toolResult: ToolResult = if (denied) {
                    ToolResult.error(
                        "O Bruno não autorizou esta ação: $description. " +
                            "Não insista nela; adapte o plano ou relate o que ficou pendente."
                    )
                } else {
                    try {
                        tool.execute(arguments)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: MissionPauseException) {
                        throw e
                    } catch (e: IllegalArgumentException) {
                        ToolResult.error(e.message ?: "Argumentos inválidos.")
                    } catch (e: Exception) {
                        ToolResult.error(
                            "Falha ao executar ${tool.name}: ${e.message ?: "erro inesperado"}"
                        )
                    }
                }

                val output = truncate(toolResult.output, MAX_TOOL_OUTPUT_CHARS)
                val summary = output.lineSequence().firstOrNull()?.take(180).orEmpty()
                onEvent(AgentEvent.Resultado(tool.name, toolResult.success, summary))
                stepSummaries.add(
                    (if (toolResult.success) "✓ " else "✗ ") + "$description — $summary"
                )
                logStep(
                    conversationId, null, tool.name,
                    if (toolResult.success) "ok" else "erro",
                    output.take(500)
                )
                messages.add(ApiMessage("tool", output, toolCallId = call.id))

                consecutiveFailures = if (toolResult.success) 0 else consecutiveFailures + 1
                if (consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                    val stopText = buildStopReport(
                        "Travei depois de várias falhas seguidas e parei para não " +
                            "gastar créditos à toa. Veja o que foi tentado e me diga " +
                            "como quer seguir (ou confira a conexão/permissões).",
                        stepSummaries
                    )
                    onEvent(AgentEvent.Problema(stopText))
                    onEvent(AgentEvent.Concluido(stopText))
                    logStep(conversationId, null, "bloqueado", "erro", stopText.take(300))
                    return stopText
                }
            }
        }

        val stopText = buildStopReport(
            "Atingi o limite de etapas desta ordem. O andamento ficou salvo nas " +
                "tarefas e na memória; é só pedir para continuar.",
            stepSummaries
        )
        onEvent(AgentEvent.Problema(stopText))
        onEvent(AgentEvent.Concluido(stopText))
        logStep(conversationId, null, "limite_etapas", "erro", stopText.take(300))
        return stopText
    }

    /** O erro indica que o provedor/modelo não aceita ferramentas? */
    private fun isToolsUnsupported(e: ApiException): Boolean {
        val code = e.httpCode ?: return false
        if (code != 400 && code != 404 && code != 422) return false
        val message = (e.providerMessage ?: e.message ?: "").lowercase()
        return message.contains("tool") ||
            message.contains("function") ||
            message.contains("tools are not supported") ||
            message.contains("does not support")
    }

    private fun buildStopReport(reason: String, steps: List<String>): String {
        val builder = StringBuilder(reason)
        if (steps.isNotEmpty()) {
            builder.append("\n\nO que foi feito até aqui:\n")
            steps.takeLast(12).forEach { builder.append(it).append("\n") }
        }
        return builder.toString().trim()
    }

    private fun truncate(text: String, max: Int): String =
        if (text.length <= max) text
        else text.take(max) + "\n[Resultado cortado no limite de tamanho.]"
}
