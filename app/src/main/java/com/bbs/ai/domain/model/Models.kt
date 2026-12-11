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

/** Uma missão em segundo plano (trabalho persistente, retomável). */
data class Mission(
    val id: Long,
    val objective: String,
    val plan: String,
    val status: String,
    val progress: String,
    val report: String,
    val pendingAuthorization: String?,
    val authorizationDecision: String?,
    val conversationId: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val startedAt: Long?,
    val finishedAt: Long?
)

/** Uma etapa registrada de uma missão. */
data class MissionStep(
    val id: Long,
    val missionId: Long,
    val description: String,
    /** nuvem/local/pausavel/precisa_usuario. */
    val kind: String,
    /** ok/erro/autorizacao/info. */
    val status: String,
    val result: String,
    val timestamp: Long
)

/** Processo judicial público monitorado (DataJud/CNJ). */
data class MonitoredProcess(
    val id: Long,
    val numero: String,
    val tribunalAlias: String,
    val tribunalNome: String,
    val apelido: String,
    val ultimaMovimentacao: String,
    val ultimoResumo: String,
    val ativo: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val lastCheckedAt: Long?
)
