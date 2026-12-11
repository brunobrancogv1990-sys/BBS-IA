package com.bbs.ai.missions

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bbs.ai.BbsAiApp
import com.bbs.ai.domain.missions.MissionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Depois que o aparelho reinicia, reagenda as missões que estavam
 * pendentes ou foram interrompidas no meio da execução.
 *
 * Limite honesto do Android: se o Bruno fizer "parada forçada" do
 * aplicativo nas configurações, nada roda (nem este receptor) até ele
 * abrir o aplicativo de novo.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = appContext as BbsAiApp
                // Monitoramento judicial periódico também volta no boot.
                JudicialMonitorScheduler.schedule(appContext)
                app.missionRepository.resumableMissions()
                    .filter {
                        it.status == MissionStatus.PENDENTE ||
                            it.status == MissionStatus.EXECUTANDO
                    }
                    .forEach { mission ->
                        if (mission.status == MissionStatus.EXECUTANDO) {
                            app.missionRepository.updateState(
                                mission.id,
                                MissionStatus.PENDENTE,
                                "Aparelho reiniciado; retomando do ponto salvo."
                            )
                        }
                        MissionScheduler.enqueue(appContext, mission.id)
                    }
            } catch (e: Exception) {
                // Nunca derrubar o receptor de boot.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
