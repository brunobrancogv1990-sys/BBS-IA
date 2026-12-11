package com.bbs.ai.missions

import android.content.Context
import com.bbs.ai.BbsAiApp
import com.bbs.ai.data.api.ApiException
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.offline.ConnectivityMonitor
import com.bbs.ai.domain.agents.AgentEvent
import com.bbs.ai.domain.agents.ConfirmationDecision
import com.bbs.ai.domain.agents.SystemPrompt
import com.bbs.ai.domain.missions.ExecutionContext
import com.bbs.ai.domain.missions.MissionPauseException
import com.bbs.ai.domain.missions.MissionStatus
import com.bbs.ai.domain.missions.MissionStepSummary
import com.bbs.ai.domain.missions.StepKind
import com.bbs.ai.domain.missions.buildMissionResumePrompt
import kotlinx.coroutines.CancellationException

/**
 * Executa uma missão em segundo plano a partir do estado persistido.
 *
 * - Reconstrói o contexto (objetivo + plano + etapas já feitas) e
 *   continua de onde parou, sem refazer trabalho.
 * - Cada ferramenta executada vira uma etapa gravada, classificada
 *   (nuvem/local/pausável/precisa do usuário).
 * - Ação sensível sem decisão do Bruno PAUSA a missão em
 *   "aguardando autorização" e notifica — nunca executa escondido.
 * - Etapa que precisa do Bruno presente (navegador visível, captura de
 *   tela) pausa com o motivo registrado.
 * - Respeita os limites de etapas e minutos das Configurações.
 */
class MissionExecutor(private val app: BbsAiApp) {

    suspend fun execute(context: Context, missionId: Long) {
        val missions = app.missionRepository
        val mission = missions.missionById(missionId) ?: return
        if (MissionStatus.isFinal(mission.status) ||
            mission.status == MissionStatus.PAUSADA ||
            mission.status == MissionStatus.AGUARDANDO_AUTORIZACAO
        ) {
            return
        }

        // Sem internet: a missão aguarda (não falha) e retoma sozinha
        // quando a conexão voltar (WorkManager + callback de reconexão).
        if (!ConnectivityMonitor.isOnline(context)) {
            missions.updateState(
                missionId,
                MissionStatus.PENDENTE,
                "Aguardando internet para continuar (retoma sozinha)."
            )
            return
        }

        val settings = app.settingsRepository.load()
        if (settings.effectiveApiKey.isBlank()) {
            missions.updateState(
                missionId,
                MissionStatus.FALHOU,
                "Sem servidor nem chave configurados.",
                report = "A missão não pôde começar: o servidor da BBS IA " +
                    "(endereço + token) não está configurado e nenhuma chave " +
                    "manual foi colada nas Configurações. Configure e retome a missão."
            )
            MissionNotifications.notifyProblem(
                context, missionId,
                "Configure o servidor (ou uma chave) para a missão \"${mission.objective.take(60)}\" andar."
            )
            return
        }

        missions.updateState(
            missionId,
            MissionStatus.EXECUTANDO,
            "Executando em segundo plano…"
        )
        syncBackend(missionId)

        val previousSteps = missions.stepsOf(missionId)
        val pendingNote = when (mission.authorizationDecision) {
            "aprovada" -> "O Bruno AUTORIZOU a ação sensível que estava pendente. " +
                "Você pode executá-la agora (uma vez)."
            "recusada" -> "O Bruno NÃO autorizou a ação sensível pendente. " +
                "Não a execute; adapte o plano ou relate o que ficou pendente."
            else -> null
        }
        var authorizationConsumed = false

        val resumePrompt = buildMissionResumePrompt(
            objective = mission.objective,
            plan = mission.plan,
            steps = previousSteps.map {
                MissionStepSummary(it.description, it.kind, it.status, it.result)
            },
            pendingNote = pendingNote
        )
        val systemPrompt = SystemPrompt.build(
            extraInstruction = settings.systemPrompt,
            memories = app.memoryProvider.recent(limit = 20),
            activeTasks = app.taskRepository.activeTasks(limit = 10),
            accessibilityEnabled = app.isAccessibilityEnabled(),
            teacherMode = settings.teacherMode,
            backgroundMission = true,
            online = true
        )

        var currentTool: String? = null
        var currentDescription: String? = null
        var planText = mission.plan

        ExecutionContext.backgroundMode = true
        try {
            val report = app.agentEngine.run(
                settings = settings,
                systemPrompt = systemPrompt,
                history = listOf(ApiMessage("user", resumePrompt)),
                conversationId = mission.conversationId,
                onEvent = { event ->
                    when (event) {
                        is AgentEvent.Plano -> {
                            planText = event.texto.take(2000)
                        }
                        is AgentEvent.Executando -> {
                            currentTool = event.ferramenta
                            currentDescription = event.descricao
                        }
                        is AgentEvent.Resultado -> {
                            val tool = currentTool ?: event.ferramenta
                            val description = currentDescription ?: event.ferramenta
                            // Gravação assíncrona ordenada pelo repositório:
                            // usamos runBlocking apenas para esta escrita curta
                            // manter a ordem das etapas.
                            kotlinx.coroutines.runBlocking {
                                missions.addStep(
                                    missionId = missionId,
                                    description = description,
                                    kind = StepKind.classify(tool),
                                    status = if (event.sucesso) "ok" else "erro",
                                    result = event.resumo
                                )
                                missions.updateState(
                                    missionId,
                                    MissionStatus.EXECUTANDO,
                                    description,
                                    plan = planText
                                )
                            }
                            currentTool = null
                            currentDescription = null
                        }
                        is AgentEvent.AguardandoAutorizacao -> Unit
                        is AgentEvent.Problema -> Unit
                        is AgentEvent.Concluido -> Unit
                    }
                },
                confirm = { descricao ->
                    when {
                        mission.authorizationDecision == "aprovada" &&
                            !authorizationConsumed -> {
                            authorizationConsumed = true
                            missions.clearAuthorizationDecision(missionId)
                            ConfirmationDecision.CONFIRMAR
                        }
                        mission.authorizationDecision == "recusada" &&
                            !authorizationConsumed -> {
                            authorizationConsumed = true
                            missions.clearAuthorizationDecision(missionId)
                            ConfirmationDecision.CANCELAR
                        }
                        else -> {
                            // Sem decisão: pausa e pede ao Bruno.
                            missions.setPendingAuthorization(missionId, descricao)
                            throw MissionPauseException(
                                reason = "Preciso da sua autorização para: $descricao",
                                needsAuthorization = true
                            )
                        }
                    }
                },
                maxExecutions = settings.maxMissionSteps,
                deadlineMillis = System.currentTimeMillis() +
                    settings.maxMissionMinutes.toLong() * 60_000L
            )

            val hitLimit = report.contains("limite de ações") ||
                report.contains("limite de etapas") ||
                report.contains("limite de tempo") ||
                report.contains("Travei depois de várias falhas")
            app.learningRepository.record(
                origem = "missao",
                titulo = mission.objective.take(120),
                resultado = if (hitLimit) "parcial" else "sucesso",
                motivo = report.take(300),
                licao = if (hitLimit) {
                    "Missão pausou no limite configurado; dividir objetivos " +
                        "grandes em missões menores."
                } else {
                    "Missão em segundo plano concluída com este formato de objetivo."
                }
            )
            if (hitLimit) {
                missions.updateState(
                    missionId,
                    MissionStatus.PAUSADA,
                    "Pausada no limite configurado; andamento salvo.",
                    report = report,
                    plan = planText
                )
                MissionNotifications.notifyProblem(
                    context, missionId,
                    "A missão pausou no limite configurado. Abra Missões para ver o andamento e retomar."
                )
            } else {
                missions.updateState(
                    missionId,
                    MissionStatus.CONCLUIDA,
                    "Missão concluída.",
                    report = report,
                    plan = planText
                )
                MissionNotifications.notifyDone(
                    context, missionId, report.take(220)
                )
            }
        } catch (e: MissionPauseException) {
            if (e.needsAuthorization) {
                missions.updateState(
                    missionId,
                    MissionStatus.AGUARDANDO_AUTORIZACAO,
                    e.reason,
                    report = e.reason + "\n\nAbra a tela de Missões para autorizar ou recusar. " +
                        "O andamento até aqui está salvo.",
                    plan = planText
                )
                MissionNotifications.notifyAuthorization(context, missionId, e.reason)
            } else {
                missions.updateState(
                    missionId,
                    MissionStatus.PAUSADA,
                    e.reason,
                    report = e.reason + "\n\nQuando puder, abra o aplicativo e retome a missão " +
                        "na tela de Missões. O andamento até aqui está salvo.",
                    plan = planText
                )
                MissionNotifications.notifyProblem(context, missionId, e.reason)
            }
        } catch (e: CancellationException) {
            // Cancelada/pausada pelo Bruno ou pelo sistema: o estado já
            // foi ajustado por quem cancelou; só registra a interrupção
            // se a missão ainda constar como executando (retomável).
            val current = missions.missionById(missionId)
            if (current?.status == MissionStatus.EXECUTANDO) {
                missions.updateState(
                    missionId,
                    MissionStatus.PENDENTE,
                    "Execução interrompida; será retomada do ponto salvo.",
                    plan = planText
                )
            }
            throw e
        } catch (e: ApiException) {
            app.learningRepository.record(
                origem = "missao",
                titulo = mission.objective.take(120),
                resultado = "falha",
                motivo = e.message ?: "erro do provedor",
                licao = "Missão falhou por erro do provedor de IA; conferir " +
                    "conexão e configurações antes de retomar."
            )
            missions.updateState(
                missionId,
                MissionStatus.FALHOU,
                "Erro do provedor de IA.",
                report = "A missão parou por erro do provedor: ${e.message}\n\n" +
                    "Confira a conexão e as Configurações e retome a missão; " +
                    "as etapas já feitas estão salvas.",
                plan = planText
            )
            MissionNotifications.notifyProblem(
                context, missionId, "Erro do provedor de IA: ${e.message}"
            )
        } catch (e: Exception) {
            missions.updateState(
                missionId,
                MissionStatus.FALHOU,
                "Erro inesperado na missão.",
                report = "A missão parou com um erro inesperado: " +
                    "${e.message ?: "sem detalhe"}.\n\nAs etapas já feitas estão salvas; " +
                    "você pode retomar a missão.",
                plan = planText
            )
            MissionNotifications.notifyProblem(
                context, missionId,
                "A missão parou com erro: ${e.message ?: "inesperado"}"
            )
        } finally {
            ExecutionContext.backgroundMode = false
            syncBackend(missionId)
        }
    }

    /** Espelha no servidor se houver endereço configurado (melhor esforço). */
    private suspend fun syncBackend(missionId: Long) {
        try {
            val settings = app.settingsRepository.load()
            if (settings.backendUrl.isBlank()) return
            val mission = app.missionRepository.missionById(missionId) ?: return
            val steps = app.missionRepository.stepsOf(missionId)
            app.backendClient.syncMission(settings.backendUrl, settings.backendToken, mission, steps)
        } catch (e: Exception) {
            // Sincronização é opcional; nunca derruba a missão local.
        }
    }
}
