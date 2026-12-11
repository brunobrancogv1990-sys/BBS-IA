package com.bbs.ai.missions

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Agenda, pausa e cancela a execução das missões no WorkManager.
 * Cada missão tem um trabalho único ("missao-<id>"): reagendar a mesma
 * missão nunca duplica a execução.
 */
object MissionScheduler {

    private fun uniqueName(missionId: Long) = "missao-$missionId"

    /** Coloca a missão na fila de execução em segundo plano. */
    fun enqueue(context: Context, missionId: Long) {
        val request = OneTimeWorkRequestBuilder<MissionWorker>()
            .setInputData(workDataOf(MissionWorker.KEY_MISSION_ID to missionId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag("bbs-ia-missoes")
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            uniqueName(missionId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Interrompe a execução atual (pausa/cancelamento pelo Bruno). */
    fun cancel(context: Context, missionId: Long) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(uniqueName(missionId))
    }
}
