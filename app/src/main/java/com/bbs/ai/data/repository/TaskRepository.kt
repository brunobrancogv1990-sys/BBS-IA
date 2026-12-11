package com.bbs.ai.data.repository

import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.ExecutionLogEntity
import com.bbs.ai.data.db.TaskEntity
import com.bbs.ai.domain.model.AgentTask
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Repositório de tarefas e do registro de execução.
 * É a base da continuidade: o andamento de cada trabalho fica salvo
 * e pode ser retomado depois de uma interrupção.
 */
class TaskRepository(private val db: AppDatabase) {

    fun observeTasks(): Flow<List<AgentTask>> =
        db.taskDao().observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun activeTasks(limit: Int = 10): List<AgentTask> =
        db.taskDao().active(limit).map { it.toDomain() }

    suspend fun createTask(
        title: String,
        description: String,
        conversationId: Long?
    ): Long {
        val now = System.currentTimeMillis()
        return db.taskDao().insert(
            TaskEntity(
                title = title.trim().take(120),
                description = description.trim(),
                status = "em_andamento",
                progress = "Tarefa criada.",
                conversationId = conversationId,
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun updateTask(id: Long, status: String, progress: String): Boolean {
        val existing = db.taskDao().byId(id) ?: return false
        db.taskDao().updateStatus(
            id = id,
            status = normalizeStatus(status),
            progress = progress.trim().ifBlank { existing.progress },
            updatedAt = System.currentTimeMillis()
        )
        return true
    }

    suspend fun taskById(id: Long): AgentTask? = db.taskDao().byId(id)?.toDomain()

    suspend fun deleteTask(id: Long) {
        db.taskDao().deleteById(id)
    }

    /** Grava um passo da execução (painel + retomada de trabalho). */
    suspend fun logStep(
        conversationId: Long?,
        taskId: Long?,
        step: String,
        status: String,
        detail: String
    ) {
        db.executionLogDao().insert(
            ExecutionLogEntity(
                conversationId = conversationId,
                taskId = taskId,
                step = step.take(200),
                status = status,
                detail = detail.take(1000),
                timestamp = System.currentTimeMillis()
            )
        )
    }

    private fun normalizeStatus(status: String): String =
        when (status.trim().lowercase().replace(' ', '_')) {
            "pendente" -> "pendente"
            "em_andamento", "andamento", "executando" -> "em_andamento"
            "concluida", "concluída", "concluido", "feita", "pronta" -> "concluida"
            "bloqueada", "bloqueado", "travada" -> "bloqueada"
            "cancelada", "cancelado" -> "cancelada"
            else -> "em_andamento"
        }

    private fun TaskEntity.toDomain() = AgentTask(
        id = id,
        title = title,
        description = description,
        status = status,
        progress = progress,
        conversationId = conversationId,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
}
