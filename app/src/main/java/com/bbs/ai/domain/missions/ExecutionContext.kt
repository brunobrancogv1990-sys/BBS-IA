package com.bbs.ai.domain.missions

import android.app.Activity
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.domain.agents.AgentEvent
import com.bbs.ai.domain.agents.ConfirmationDecision
import java.lang.ref.WeakReference

/**
 * Contexto de execução compartilhado com as ferramentas.
 *
 * - [backgroundMode]: verdadeiro enquanto uma missão roda em segundo
 *   plano (WorkManager). Ferramentas que precisam do Bruno presente
 *   (navegador visível, captura de tela, compartilhar) pausam a missão
 *   e notificam, em vez de fingir que executaram.
 * - [foregroundActivity]: atividade visível atual (para consentimentos
 *   e navegador). Nunca guarda referência forte.
 */
object ExecutionContext {

    @Volatile
    var backgroundMode: Boolean = false

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    fun registerActivity(activity: Activity) {
        activityRef = WeakReference(activity)
    }

    fun unregisterActivity(activity: Activity) {
        if (activityRef?.get() === activity) activityRef = null
    }

    fun foregroundActivity(): Activity? = activityRef?.get()

    /** Há interface visível para interações que exigem o Bruno? */
    fun hasForeground(): Boolean = !backgroundMode && foregroundActivity() != null

    // -----------------------------------------------------------------
    // Delegação multiagente (v4): o motor principal registra aqui o
    // portão de autorização, o painel e as configurações da execução
    // atual, para o sub-ciclo de um agente especializado usar os
    // MESMOS controles (nada de ação sensível sem autorização).
    // -----------------------------------------------------------------

    @Volatile
    var confirmHandler: (suspend (String) -> ConfirmationDecision)? = null

    @Volatile
    var eventHandler: ((AgentEvent) -> Unit)? = null

    @Volatile
    var currentSettings: AiSettings? = null

    /** Profundidade de delegação (0 = agente principal; máximo 1). */
    @Volatile
    var delegationDepth: Int = 0
}
