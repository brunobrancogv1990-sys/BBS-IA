package com.bbs.ai.missions

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bbs.ai.R

/**
 * Notificações locais das missões (progresso, conclusão, problema e
 * pedido de autorização). Sem Firebase/FCM: tudo é local neste aparelho.
 * Se o Bruno não autorizar notificações, elas simplesmente não aparecem
 * — a missão continua e o estado fica na tela de Missões.
 */
object MissionNotifications {

    const val CHANNEL_ID = "bbs_ia_missoes"
    private const val BASE_ID = 42000

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Missões da BBS IA",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Progresso, conclusão e pedidos de autorização das missões."
        }
        manager.createNotificationChannel(channel)
    }

    /** Notificação visível obrigatória enquanto a missão executa. */
    fun foregroundNotification(context: Context, missionId: Long, text: String): Notification {
        ensureChannel(context)
        return baseBuilder(context, missionId)
            .setContentTitle("BBS IA trabalhando na missão")
            .setContentText(text)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
    }

    fun notifyProgress(context: Context, missionId: Long, text: String) =
        post(context, missionId, "BBS IA — andamento da missão", text, ongoing = false)

    fun notifyDone(context: Context, missionId: Long, text: String) =
        post(context, missionId, "BBS IA — missão concluída", text, ongoing = false)

    fun notifyProblem(context: Context, missionId: Long, text: String) =
        post(context, missionId, "BBS IA — a missão precisa de atenção", text, ongoing = false)

    fun notifyAuthorization(context: Context, missionId: Long, text: String) =
        post(
            context, missionId,
            "BBS IA — preciso da sua autorização",
            text,
            ongoing = false
        )

    private fun post(
        context: Context,
        missionId: Long,
        title: String,
        text: String,
        ongoing: Boolean
    ) {
        ensureChannel(context)
        val notification = baseBuilder(context, missionId)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .build()
        try {
            NotificationManagerCompat.from(context)
                .notify(BASE_ID + missionId.toInt(), notification)
        } catch (e: SecurityException) {
            // Sem permissão de notificação: a missão segue sem avisar.
        }
    }

    private fun baseBuilder(context: Context, missionId: Long): NotificationCompat.Builder {
        val intent = Intent()
            .setClassName(context, "com.bbs.ai.MainActivity")
            .apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_MISSION_ID, missionId)
        }
        val pending = PendingIntent.getActivity(
            context,
            missionId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
    }

    const val EXTRA_MISSION_ID = "mission_id"
}
