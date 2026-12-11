package com.bbs.ai.domain.agents

/**
 * Contrato para agentes especializados (etapa futura).
 *
 * Um agente recebe um objetivo e devolve um plano ou resultado,
 * podendo usar ferramentas e memória. Exemplos: agente de estudos,
 * agente de finanças, agente de organização de tarefas.
 */
interface Agent {
    val name: String
    val description: String

    /** Executa o objetivo do agente e devolve o resultado em texto. */
    suspend fun run(goal: String): String
}
