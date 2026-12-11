package com.bbs.ai.domain.memory

/**
 * Contrato para a memória de longo prazo do BBS AI (etapa futura).
 *
 * Na v1, o contexto vive apenas dentro de cada conversa (histórico salvo
 * no aparelho). Implementações futuras deste contrato poderão guardar fatos
 * duráveis sobre o usuário e recuperá-los para enriquecer as respostas.
 */
interface MemoryProvider {
    /** Guarda um fato durável (ex.: preferência do usuário). */
    suspend fun remember(key: String, value: String)

    /** Recupera fatos relacionados à pergunta. */
    suspend fun recall(query: String): List<String>

    /** Apaga um fato guardado. */
    suspend fun forget(key: String)
}
