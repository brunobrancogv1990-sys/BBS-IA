package com.bbs.ai.data.repository

import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.ConversationEntity
import com.bbs.ai.data.db.MessageEntity
import com.bbs.ai.domain.model.ChatMessage
import com.bbs.ai.domain.model.Conversation
import com.bbs.ai.domain.model.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Repositório de conversas: única porta de entrada para o histórico salvo no aparelho. */
class ChatRepository(private val db: AppDatabase) {

    fun observeConversations(): Flow<List<Conversation>> =
        db.conversationDao().observeAll().map { list ->
            list.map {
                Conversation(
                    id = it.id,
                    title = it.title,
                    createdAt = it.createdAt,
                    updatedAt = it.updatedAt
                )
            }
        }

    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        db.messageDao().observeByConversation(conversationId).map { list ->
            list.map {
                ChatMessage(
                    role = Role.from(it.role),
                    content = it.content,
                    timestamp = it.timestamp
                )
            }
        }

    suspend fun createConversation(firstMessage: String): Long {
        val now = System.currentTimeMillis()
        val title = firstMessage.trim().take(48).ifBlank { "Nova conversa" }
        return db.conversationDao().insert(
            ConversationEntity(title = title, createdAt = now, updatedAt = now)
        )
    }

    suspend fun addMessage(conversationId: Long, role: Role, content: String) {
        db.messageDao().insert(
            MessageEntity(
                conversationId = conversationId,
                role = role.value,
                content = content,
                timestamp = System.currentTimeMillis()
            )
        )
        db.conversationDao().touch(conversationId, System.currentTimeMillis())
    }

    /** Últimas mensagens em ordem cronológica (para montar o contexto da IA). */
    suspend fun lastMessages(conversationId: Long, limit: Int): List<ChatMessage> =
        db.messageDao().lastMessages(conversationId, limit).reversed().map {
            ChatMessage(role = Role.from(it.role), content = it.content, timestamp = it.timestamp)
        }

    suspend fun deleteConversation(conversationId: Long) {
        db.messageDao().deleteByConversation(conversationId)
        db.conversationDao().deleteById(conversationId)
    }
}
