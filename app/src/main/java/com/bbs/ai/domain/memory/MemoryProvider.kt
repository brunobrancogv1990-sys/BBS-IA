package com.bbs.ai.domain.memory

import com.bbs.ai.domain.model.MemoryFact

/**
 * Memória persistente da BBS IA.
 *
 * Guarda fatos duráveis entre conversas e sessões: preferências do Bruno,
 * projetos em andamento, decisões tomadas e informações importantes.
 * É o que permite continuar um trabalho interrompido sem recomeçar do zero.
 *
 * Privacidade: tudo fica salvo apenas neste aparelho (Room). Apagar uma
 * memória é ação sensível e pede confirmação do Bruno.
 */
interface MemoryProvider {
    /** Guarda ou atualiza um fato durável. */
    suspend fun remember(key: String, value: String, category: String = "fato")

    /** Recupera fatos relacionados à consulta (palavras-chave). */
    suspend fun recall(query: String, limit: Int = 10): List<MemoryFact>

    /** Fatos mais recentes (para montar o contexto de cada execução). */
    suspend fun recent(limit: Int = 20): List<MemoryFact>

    /** Apaga um fato guardado. Devolve true se existia. */
    suspend fun forget(key: String): Boolean
}
