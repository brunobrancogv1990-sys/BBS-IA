package com.bbs.ai.domain.agents

import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.prefs.AiSettings

/** Decisão do Bruno diante de uma ação sensível. */
enum class ConfirmationDecision {
    /** Executa só esta vez. */
    CONFIRMAR,

    /** Executa e não pergunta de novo nesta tarefa (mesma ferramenta). */
    PERMITIR_NA_EXECUCAO,

    /** Não executa; o agente recebe a recusa e se adapta. */
    CANCELAR
}

/**
 * Eventos do painel de execução: o que a BBS IA entendeu, o plano,
 * o que está executando, resultados, problemas e pedidos de autorização.
 */
sealed interface AgentEvent {
    /** Texto do modelo durante o trabalho (plano/andamento). */
    data class Plano(val texto: String) : AgentEvent

    /** Uma ferramenta começou a executar. */
    data class Executando(val ferramenta: String, val descricao: String) : AgentEvent

    /** Uma ferramenta terminou (sucesso ou erro, com resumo). */
    data class Resultado(
        val ferramenta: String,
        val sucesso: Boolean,
        val resumo: String
    ) : AgentEvent

    /** Esperando o Bruno autorizar uma ação sensível. */
    data class AguardandoAutorizacao(val descricao: String) : AgentEvent

    /** Problema encontrado (limitação, falha, troca de caminho). */
    data class Problema(val mensagem: String) : AgentEvent

    /** Trabalho concluído, com a resposta final. */
    data class Concluido(val texto: String) : AgentEvent
}

/**
 * Contrato do agente executor da BBS IA.
 *
 * Recebe a ordem (no histórico da conversa), planeja, chama ferramentas,
 * observa resultados, corrige falhas e só para ao concluir, ao travar de
 * verdade ou quando o Bruno cancela. Ações sensíveis passam pelo portão
 * de autorização ([confirm]).
 */
interface Agent {
    val name: String
    val description: String

    suspend fun run(
        settings: AiSettings,
        systemPrompt: String,
        history: List<ApiMessage>,
        conversationId: Long?,
        onEvent: (AgentEvent) -> Unit,
        confirm: suspend (descricao: String) -> ConfirmationDecision,
        maxExecutions: Int = 40,
        deadlineMillis: Long = Long.MAX_VALUE
    ): String
}
