package com.bbs.ai.data

/**
 * Conversa aberta no momento.
 *
 * As ferramentas de tarefa usam isto para ligar cada trabalho à conversa
 * em que ele foi pedido. Atualizado pela tela de conversa.
 */
object ConversationContext {
    @Volatile
    var currentId: Long? = null
}
