package com.bbs.ai.data.repository

import com.bbs.ai.data.db.AppDatabase
import com.bbs.ai.data.db.MissionEntity
import com.bbs.ai.data.db.MissionStepEntity
import com.bbs.ai.domain.missions.MissionStatus
import com.bbs.ai.domain.model.Mission
import com.bbs.ai.domain.model.MissionStep
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Repositório das missões em segundo plano.
 * Todo o estado (objetivo, plano, etapas, relatório, autorização
 * pendente) fica no Room: é isso que permite continuar com o app
 * fechado e retomar depois de interrupção ou reinício do aparelho.
 */
class MissionRepository(private val db: AppDatabase) {

    fun observeMissions(): Flow<List<Mission>> =
        db.missionDao().observeAll().map { list -> list.map { it.toDomain() } }

    fun observeSteps(missionId: Long): Flow<List<MissionStep>> =
        db.missionStepDao().observeByMission(missionId)
            .map { list -> list.map { it.toDomain() } }

    suspend fun missionById(id: Long): Mission? =
        db.missionDao().byId(id)?.toDomain()

    suspend fun stepsOf(missionId: Long): List<MissionStep> =
        db.missionStepDao().byMission(missionId).map { it.toDomain() }

    /** Missões que podem ser (re)agendadas: pendentes ou interrompidas. */
    suspend fun resumableMissions(): List<Mission> =
        db.missionDao().resumable().map { it.toDomain() }

    suspend fun createMission(objective: String, conversationId: Long?): Long {
        val now = System.currentTimeMillis()
        return db.missionDao().insert(
            MissionEntity(
                objective = objective.trim(),
                plan = "",
                status = MissionStatus.PENDENTE,
                progress = "Missão criada; aguardando execução em segundo plano.",
                report = "",
                pendingAuthorization = null,
                authorizationDecision = null,
                conversationId = conversationId,
                createdAt = now,
                updatedAt = now,
                startedAt = null,
                finishedAt = null
            )
        )
    }

    /** Registra trabalho feito no chat como missão concluída (histórico). */
    suspend fun recordCompletedMission(
        objective: String,
        report: String,
        conversationId: Long?
    ): Long {
        val now = System.currentTimeMillis()
        return db.missionDao().insert(
            MissionEntity(
                objective = objective.trim().take(300),
                plan = "",
                status = MissionStatus.CONCLUIDA,
                progress = "Trabalho executado no chat e concluído.",
                report = report.take(4000),
                pendingAuthorization = null,
                authorizationDecision = null,
                conversationId = conversationId,
                createdAt = now,
                updatedAt = now,
                startedAt = now,
                finishedAt = now
            )
        )
    }

    suspend fun updateState(
        id: Long,
        status: String,
        progress: String,
        report: String? = null,
        plan: String? = null
    ) {
        val current = db.missionDao().byId(id) ?: return
        val now = System.currentTimeMillis()
        db.missionDao().updateState(
            id = id,
            status = status,
            progress = progress,
            report = report ?: current.report,
            plan = plan ?: current.plan,
            updatedAt = now,
            startedAt = current.startedAt
                ?: if (status == MissionStatus.EXECUTANDO) now else null,
            finishedAt = if (MissionStatus.isFinal(status)) now else current.finishedAt
        )
    }

    suspend fun addStep(
        missionId: Long,
        description: String,
        kind: String,
        status: String,
        result: String
    ) {
        db.missionStepDao().insert(
            MissionStepEntity(
                missionId = missionId,
                description = description.take(300),
                kind = kind,
                status = status,
                result = result.take(1000),
                timestamp = System.currentTimeMillis()
            )
        )
    }

    /** Registra a ação sensível que espera a decisão do Bruno. */
    suspend fun setPendingAuthorization(id: Long, description: String?) {
        val current = db.missionDao().byId(id) ?: return
        db.missionDao().updateAuthorization(
            id = id,
            pending = description,
            decision = if (description == null) null else current.authorizationDecision,
            updatedAt = System.currentTimeMillis()
        )
    }

    /** Decisão do Bruno sobre a autorização pendente (consumida na retomada). */
    suspend fun decideAuthorization(id: Long, approved: Boolean) {
        db.missionDao().updateAuthorization(
            id = id,
            pending = null,
            decision = if (approved) "aprovada" else "recusada",
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun clearAuthorizationDecision(id: Long) {
        db.missionDao().updateAuthorization(
            id = id,
            pending = null,
            decision = null,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun deleteMission(id: Long) {
        db.missionStepDao().deleteByMission(id)
        db.missionDao().deleteById(id)
    }

    private fun MissionEntity.toDomain() = Mission(
        id = id,
        objective = objective,
        plan = plan,
        status = status,
        progress = progress,
        report = report,
        pendingAuthorization = pendingAuthorization,
        authorizationDecision = authorizationDecision,
        conversationId = conversationId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        startedAt = startedAt,
        finishedAt = finishedAt
    )

    private fun MissionStepEntity.toDomain() = MissionStep(
        id = id,
        missionId = missionId,
        description = description,
        kind = kind,
        status = status,
        result = result,
        timestamp = timestamp
    )
}
