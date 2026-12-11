package com.bbs.ai.missions

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bbs.ai.BbsAiApp
import java.util.concurrent.TimeUnit

/**
 * Monitoramento judicial periódico (BBS Judicial Intelligence):
 * verifica os processos públicos salvos na API DataJud (CNJ) e
 * notifica o Bruno quando houver movimentação nova.
 */
class JudicialMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as BbsAiApp
        return try {
            val settings = app.settingsRepository.load()
            val news = app.judicialRepository.checkAll(settings.datajudApiKey)
            news.forEach { result ->
                notifyNewMovement(
                    applicationContext,
                    result.process.id,
                    result.process.apelido,
                    result.process.ultimaMovimentacao
                )
            }
            Result.success()
        } catch (e: Exception) {
            // Sem rede ou CNJ fora do ar: tenta de novo no próximo ciclo.
            Result.retry()
        }
    }

    private fun notifyNewMovement(
        context: Context,
        processId: Long,
        apelido: String,
        ultimaMovimentacao: String
    ) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
            as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Processos judiciais monitorados",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        // Por nome de classe: evita acoplar o worker à atividade.
        val intent = Intent()
            .setClassName(context, "com.bbs.ai.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            context,
            (70000 + processId).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val movementName = ultimaMovimentacao.substringAfter("|", "")
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Movimentação nova no processo")
            .setContentText(
                "$apelido" + if (movementName.isNotBlank()) ": $movementName" else ""
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$apelido teve movimentação nova na base pública do CNJ" +
                        if (movementName.isNotBlank()) ": $movementName" else "" +
                        ". Abra a tela Judicial da BBS IA para ver o resumo. " +
                        "Não é certidão oficial."
                )
            )
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify((70000 + processId).toInt(), notification)
        } catch (e: SecurityException) {
            // Sem permissão de notificação: o resumo fica na tela Judicial.
        }
    }

    companion object {
        private const val CHANNEL_ID = "bbs_ia_judicial"
    }
}

/** Agenda a verificação periódica dos processos monitorados. */
object JudicialMonitorScheduler {

    private const val UNIQUE_NAME = "bbs-ia-monitor-judicial"

    /** Verifica a cada 6 horas (com internet); reagendar não duplica. */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<JudicialMonitorWorker>(
            6, TimeUnit.HOURS
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag("bbs-ia-judicial")
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
    }
}
