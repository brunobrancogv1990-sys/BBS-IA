package com.bbs.ai.data.repository

import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.LearningRecordEntity
import com.bbs.ai.domain.learning.LearningRecord
import com.bbs.ai.domain.learning.LearningStats
import com.bbs.ai.domain.learning.computeLearningStats
import com.bbs.ai.domain.learning.lessonMemoryKey
import com.bbs.ai.domain.memory.MemoryProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Aprendizado contínuo: registra o resultado de missões, delegações e
 * tarefas e transforma a lição em memória (categoria "licao"), que é
 * injetada no contexto das próximas execuções.
 */
class LearningRepository(
    private val db: AppDatabase,
    private val memory: MemoryProvider
) {
    fun observeRecent(limit: Int = 100): Flow<List<LearningRecord>> =
        db.learningDao().observeRecent(limit)
            .map { list -> list.map { it.toDomain() } }

    suspend fun recent(limit: Int = 100): List<LearningRecord> =
        db.learningDao().recent(limit).map { it.toDomain() }

    suspend fun stats(): LearningStats = computeLearningStats(recent(500))

    /**
     * Registra um resultado e guarda a lição na memória.
     * [resultado]: "sucesso", "falha" ou "parcial".
     */
    suspend fun record(
        origem: String,
        titulo: String,
        resultado: String,
        motivo: String,
        licao: String
    ) {
        val cleanResult = when (resultado.trim().lowercase()) {
            "sucesso", "falha", "parcial" -> resultado.trim().lowercase()
            else -> "parcial"
        }
        db.learningDao().insert(
            LearningRecordEntity(
                origem = origem,
                titulo = titulo.take(200),
                resultado = cleanResult,
                motivo = motivo.take(600),
                licao = licao.take(600),
                createdAt = System.currentTimeMillis()
            )
        )
        if (licao.isNotBlank()) {
            try {
                memory.remember(
                    key = lessonMemoryKey(titulo),
                    value = "[$cleanResult] $licao",
                    category = "licao"
                )
            } catch (e: Exception) {
                // Lição na memória é melhor esforço; o registro já ficou salvo.
            }
        }
    }

    private fun LearningRecordEntity.toDomain() = LearningRecord(
        id = id,
        origem = origem,
        titulo = titulo,
        resultado = resultado,
        motivo = motivo,
        licao = licao,
        createdAt = createdAt
    )
}
