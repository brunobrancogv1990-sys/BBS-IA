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
