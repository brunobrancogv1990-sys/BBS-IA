package com.bbs.ai.domain.tools

import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.repository.LearningRepository
import com.bbs.ai.data.repository.TaskRepository
import com.bbs.ai.domain.agents.AgentEngine
import com.bbs.ai.domain.agents.AgentEvent
import com.bbs.ai.domain.agents.ConfirmationDecision
import com.bbs.ai.domain.agents.SPECIALIST_COMMON_RULES
import com.bbs.ai.domain.agents.SpecialistAgents
import com.bbs.ai.domain.missions.ExecutionContext
import com.bbs.ai.domain.missions.MissionPauseException
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Orquestração multiagente (v4): o agente principal delega uma parte
 * do trabalho a um dos 20 agentes especializados. O especialista roda
 * um sub-ciclo real (mesmo motor) só com as ferramentas dele, com o
 * MESMO portão de autorização e painel da execução principal, e o
 * resultado volta para o orquestrador verificar. Delegação dentro de
 * delegação é bloqueada (profundidade máxima 1) para não virar loop.
 */
class DelegateToAgentTool(
    private val apiClient: ChatCompletionsClient,
    private val allToolsProvider: () -> List<AiTool>,
    private val tasks: TaskRepository,
    private val learning: LearningRepository,
    private val conversationIdProvider: () -> Long?
) : AiTool {
    override val name = "delegar_para_agente"
    override val description =
        "Delega uma parte do trabalho a um agente especializado, que executa " +
            "de verdade com as ferramentas dele e devolve o resultado para você " +
            "verificar. Agentes disponíveis:\n" + SpecialistAgents.catalogForPrompt()
    override val parametersSchema = """
        {"type":"object","properties":{
          "agente":{"type":"string","description":"Identificador do agente (ex.: juridico, pesquisador, programador)."},
          "tarefa":{"type":"string","description":"Tarefa completa e detalhada para o especialista, com todo o contexto necessário."}
        },"required":["agente","tarefa"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String {
        val agent = SpecialistAgents.find(arguments.optString("agente"))
        return "Delegar ao ${agent?.nome ?: arguments.optString("agente")}: " +
            arguments.optString("tarefa").take(80)
    }

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val agent = SpecialistAgents.find(arguments.requireString("agente"))
            ?: return ToolResult.error(
                "Agente desconhecido: \"${arguments.optString("agente")}\". " +
                    "Use um destes identificadores:\n" +
                    SpecialistAgents.all.joinToString(", ") { it.id }
            )
        if (ExecutionContext.delegationDepth >= 1) {
            return ToolResult.error(
                "Delegação dentro de delegação não é permitida. Execute " +
                    "diretamente com as suas ferramentas."
            )
        }
        val settings = ExecutionContext.currentSettings
            ?: return ToolResult.error(
                "Configurações da execução não disponíveis para delegar."
            )
        val task = arguments.requireString("tarefa")
        val subset = allToolsProvider().filter {
            it.name in agent.ferramentas && it.name != name
        }
        val parentEvent = ExecutionContext.eventHandler
        val parentConfirm = ExecutionContext.confirmHandler
        val subEngine = AgentEngine(apiClient, subset) { conversationId, taskId, step, status, detail ->
            tasks.logStep(conversationId, taskId, "agente_${agent.id}:$step", status, detail)
        }
        val systemPrompt = SPECIALIST_COMMON_RULES + "\n\n" + agent.instrucao +
            "\n\nVocê foi chamado pelo agente principal da BBS IA para esta " +
            "tarefa específica. Entregue o resultado completo e verificável."
        ExecutionContext.delegationDepth++
        return try {
            val result = subEngine.run(
                settings = settings,
                systemPrompt = systemPrompt,
                history = listOf(ApiMessage("user", task)),
                conversationId = conversationIdProvider(),
                onEvent = { event ->
                    // Espelha no painel principal, identificado.
                    when (event) {
                        is AgentEvent.Plano -> parentEvent?.invoke(
                            AgentEvent.Plano("[${agent.nome}] ${event.texto}")
                        )
                        is AgentEvent.Executando -> parentEvent?.invoke(
                            AgentEvent.Executando(
                                event.ferramenta,
                                "[${agent.nome}] ${event.descricao}"
                            )
                        )
                        is AgentEvent.Resultado -> parentEvent?.invoke(event)
                        is AgentEvent.AguardandoAutorizacao -> parentEvent?.invoke(event)
                        is AgentEvent.Problema -> parentEvent?.invoke(
                            AgentEvent.Problema("[${agent.nome}] ${event.mensagem}")
                        )
                        is AgentEvent.Concluido -> Unit
                    }
                },
                confirm = parentConfirm ?: { ConfirmationDecision.CANCELAR },
                maxExecutions = 25
            )
            val failed = result.contains("Travei depois de várias falhas") ||
                result.contains("limite de ações") ||
                result.contains("limite de etapas")
            learning.record(
                origem = "delegacao",
                titulo = "${agent.nome}: ${task.take(80)}",
                resultado = if (failed) "parcial" else "sucesso",
                motivo = result.take(300),
                licao = if (failed) {
                    "Delegação ao ${agent.nome} não concluiu tudo; dividir a " +
                        "tarefa em partes menores ou dar mais contexto."
                } else {
                    "Delegação ao ${agent.nome} funcionou para este tipo de tarefa."
                }
            )
            ToolResult.ok(
                "Resultado do ${agent.nome} (verifique antes de entregar ao Bruno):\n\n$result"
            )
        } catch (e: MissionPauseException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            learning.record(
                origem = "delegacao",
                titulo = "${agent.nome}: ${task.take(80)}",
                resultado = "falha",
                motivo = e.message ?: "erro inesperado",
                licao = "Delegação ao ${agent.nome} falhou: ${e.message}. " +
                    "Verificar conexão/configuração antes de delegar de novo."
            )
            ToolResult.error(
                "O ${agent.nome} não conseguiu executar: ${e.message ?: "erro inesperado"}. " +
                    "Tente outra abordagem ou execute você mesmo."
            )
        } finally {
            ExecutionContext.delegationDepth--
        }
    }
}

/** Lista os agentes especializados (para o Bruno/modelo consultarem). */
class ListAgentsTool : AiTool {
    override val name = "listar_agentes"
    override val description =
        "Lista os 20 agentes especializados da BBS IA e o que cada um faz."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Listar agentes especializados"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        ToolResult.ok(
            "Agentes especializados da BBS IA (${SpecialistAgents.all.size}):\n" +
                SpecialistAgents.catalogForPrompt() +
                "\n\nPara usar um deles, delegue com delegar_para_agente."
        )
}
