package com.bbs.ai.domain.tools

/**
 * Contrato para ferramentas que o BBS AI poderá acionar (etapa futura).
 *
 * Exemplos: consultar a previsão do tempo, buscar na web, criar lembretes,
 * ler um arquivo. Ferramentas que executam ações externas sempre exigem
 * autorização do usuário antes de rodar.
 */
interface AiTool {
    val name: String
    val description: String

    /** Executa a ferramenta e devolve o resultado em texto. */
    suspend fun execute(input: String): String
}
