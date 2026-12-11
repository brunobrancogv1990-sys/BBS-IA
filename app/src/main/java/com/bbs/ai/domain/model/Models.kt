package com.bbs.ai.domain.model

/** Papel de uma mensagem no padrão OpenAI Chat Completions. */
enum class Role(val value: String) {
    USER("user"),
    ASSISTANT("assistant");

    companion object {
        fun from(value: String): Role =
            entries.firstOrNull { it.value == value } ?: ASSISTANT
    }
}

data class ChatMessage(
    val role: Role,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class Conversation(
    val id: Long,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long
)

/** Um fato durável guardado na memória persistente da BBS IA. */
data class MemoryFact(
    val id: Long,
    val key: String,
    val value: String,
    /** "preferencia", "projeto", "decisao" ou "fato". */
    val category: String,
    val updatedAt: Long
)

/** Um trabalho que a BBS IA está executando ou já executou. */
data class AgentTask(
    val id: Long,
    val title: String,
    val description: String,
    /** "pendente", "em_andamento", "concluida", "bloqueada" ou "cancelada". */
    val status: String,
    val progress: String,
    val conversationId: Long?,
    val createdAt: Long,
    val updatedAt: Long
) {
    val statusLabel: String
        get() = when (status) {
            "pendente" -> "Pendente"
            "em_andamento" -> "Em andamento"
            "concluida" -> "Concluída"
            "bloqueada" -> "Bloqueada"
            "cancelada" -> "Cancelada"
            else -> status
        }

    val isActive: Boolean
        get() = status == "pendente" || status == "em_andamento" || status == "bloqueada"
}
