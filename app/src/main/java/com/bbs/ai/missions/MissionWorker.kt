package com.bbs.ai.missions

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.bbs.ai.BbsAiApp

/**
 * Worker do WorkManager que executa uma missão em segundo plano.
 *
 * É isto que faz o trabalho continuar com a interface fechada: o
 * Android mantém o processo pelo serviço em primeiro plano (com a
 * notificação visível), e se o processo morrer, o WorkManager
 * reagenda e a missão retoma do estado salvo no banco.
 */
class MissionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val missionId = inputData.getLong(KEY_MISSION_ID, -1L)
        val notification = MissionNotifications.foregroundNotification(
            applicationContext,
            missionId,
            "Executando as etapas que não dependem da tela…"
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID + missionId.toInt(),
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID + missionId.toInt(), notification)
        }
    }

    override suspend fun doWork(): Result {
        val missionId = inputData.getLong(KEY_MISSION_ID, -1L)
        if (missionId <= 0) return Result.failure()
        val app = applicationContext as BbsAiApp
        // Notificação visível durante toda a execução (exigência do
        // Android para trabalho contínuo em segundo plano).
        try {
            setForeground(getForegroundInfo())
        } catch (e: Exception) {
            // Se o sistema recusar o primeiro plano agora, o WorkManager
            // ainda executa como trabalho comum quando possível.
        }
        MissionExecutor(app).execute(applicationContext, missionId)
        return Result.success()
    }

    companion object {
        const val KEY_MISSION_ID = "mission_id"
        private const val NOTIFICATION_ID = 41000
    }
}
