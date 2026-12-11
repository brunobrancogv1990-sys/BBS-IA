package com.bbs.ai.domain.missions

/**
 * Lógica pura das missões em segundo plano (sem Android), para poder
 * ser testada fora do aparelho.
 *
 * Uma missão é um trabalho persistente: objetivo, plano, etapas com
 * resultado e estado. Ela sobrevive ao fechamento da interface e é
 * retomada a partir do estado salvo — nunca recomeça do zero.
 */

/** Estados possíveis de uma missão (gravados no banco como texto). */
object MissionStatus {
    const val PENDENTE = "pendente"
    const val EXECUTANDO = "executando"
    const val PAUSADA = "pausada"
    const val AGUARDANDO_AUTORIZACAO = "aguardando_autorizacao"
    const val CONCLUIDA = "concluida"
    const val FALHOU = "falhou"
    const val CANCELADA = "cancelada"

    fun label(status: String): String = when (status) {
        PENDENTE -> "Pendente"
        EXECUTANDO -> "Executando"
        PAUSADA -> "Pausada"
        AGUARDANDO_AUTORIZACAO -> "Aguardando sua autorização"
        CONCLUIDA -> "Concluída"
        FALHOU -> "Falhou"
        CANCELADA -> "Cancelada"
        else -> status
    }

    /** Estados em que a missão ainda pode ser executada/retomada. */
    fun isResumable(status: String): Boolean =
        status == PENDENTE || status == EXECUTANDO || status == PAUSADA ||
            status == AGUARDANDO_AUTORIZACAO

    fun isFinal(status: String): Boolean =
        status == CONCLUIDA || status == FALHOU || status == CANCELADA
}

/**
 * Classificação de uma etapa quanto a onde ela pode rodar:
 * - [NUVEM]: não depende do aparelho (pesquisa, leitura web, cálculo,
 *   documentos, memória). Pode continuar com o app fechado e, no futuro,
 *   no servidor.
 * - [LOCAL]: precisa do aparelho, mas não da presença do Bruno
 *   (arquivos do app, ler/tocar na tela com acessibilidade ativa).
 * - [PAUSAVEL]: pode esperar sem prejuízo (abrir aplicativo, compartilhar).
 * - [PRECISA_USUARIO]: exige o Bruno presente (consentimento de captura
 *   de tela, navegador visível, autorização de ação sensível).
 */
object StepKind {
    const val NUVEM = "nuvem"
    const val LOCAL = "local"
    const val PAUSAVEL = "pausavel"
    const val PRECISA_USUARIO = "precisa_usuario"

    fun label(kind: String): String = when (kind) {
        NUVEM -> "Pode rodar em segundo plano"
        LOCAL -> "Precisa do aparelho"
        PAUSAVEL -> "Pode pausar e retomar"
        PRECISA_USUARIO -> "Precisa de você"
        else -> kind
    }

    /** Classifica uma ferramenta pelo nome técnico. */
    fun classify(toolName: String): String = when (toolName) {
        // Internet, cálculo, memória, tarefas e documentos: independem da tela.
        "buscar_na_web", "ler_pagina_web",
        "salvar_memoria", "buscar_memoria", "apagar_memoria",
        "criar_tarefa", "atualizar_tarefa", "listar_tarefas",
        "listar_arquivos", "ler_arquivo", "escrever_arquivo", "criar_pdf",
        "analisar_corrida_99", "criar_missao",
        "pesquisar_processo", "monitorar_processo", "consultar_mercado",
        "gerar_imagem", "criar_video_apresentacao", "exportar_narracao",
        "criar_planilha", "ler_documento", "organizar_arquivos",
        "criar_projeto", "registrar_aprendizado", "consultar_aprendizado",
        "listar_agentes", "delegar_para_agente" -> NUVEM

        // Dependem do aparelho, mas rodam sem a interface aberta.
        "ler_tela", "tocar_na_tela", "digitar_na_tela", "rolar_tela",
        "acao_do_aparelho", "listar_aplicativos" -> LOCAL

        // Precisam do Bruno presente: consentimento, navegador visível
        // ou escolha de destino.
        "capturar_e_analisar_tela",
        "navegador_abrir", "navegador_ler", "navegador_clicar",
        "navegador_preencher", "navegador_voltar",
        "compartilhar_arquivo", "compartilhar_texto" -> PRECISA_USUARIO

        // Abrir aplicativo/link/discador pode esperar a retomada.
        "abrir_aplicativo", "abrir_link", "abrir_discador" -> PAUSAVEL

        else -> LOCAL
    }

    /** A etapa pode continuar com a interface do app fechada? */
    fun canRunInBackground(toolName: String): Boolean =
        classify(toolName) != PRECISA_USUARIO
}

/** Uma etapa já registrada da missão (para montar a retomada). */
data class MissionStepSummary(
    val description: String,
    val kind: String,
    /** "ok", "erro", "autorizacao" ou "info". */
    val status: String,
    val result: String
)

/**
 * Monta a mensagem de retomada: objetivo + o que já foi feito, para o
 * agente continuar de onde parou sem refazer trabalho.
 */
fun buildMissionResumePrompt(
    objective: String,
    plan: String,
    steps: List<MissionStepSummary>,
    pendingNote: String?
): String {
    val builder = StringBuilder()
    builder.append("MISSÃO EM SEGUNDO PLANO\n")
    builder.append("Objetivo do Bruno: ").append(objective.trim()).append("\n")
    if (plan.isNotBlank()) {
        builder.append("\nPlano registrado:\n").append(plan.trim()).append("\n")
    }
    if (steps.isEmpty()) {
        builder.append(
            "\nEsta missão está começando agora. Crie um plano curto, execute " +
                "as etapas com as ferramentas e verifique cada resultado. " +
                "Etapas que não dependem da tela devem ser feitas mesmo com o " +
                "aplicativo fechado."
        )
    } else {
        builder.append("\nEtapas já registradas (NÃO refaça o que já deu certo):\n")
        steps.takeLast(30).forEach { step ->
            val mark = when (step.status) {
                "ok" -> "✓"
                "erro" -> "✗"
                else -> "•"
            }
            builder.append(mark).append(" [").append(StepKind.label(step.kind))
                .append("] ").append(step.description)
            if (step.result.isNotBlank()) {
                builder.append(" — ").append(step.result.take(300))
            }
            builder.append("\n")
        }
        builder.append(
            "\nContinue a missão a partir daqui: aproveite os resultados acima, " +
                "execute o que falta e só conclua quando o objetivo estiver " +
                "cumprido ou houver um bloqueio real para relatar."
        )
    }
    if (!pendingNote.isNullOrBlank()) {
        builder.append("\n\nObservação importante: ").append(pendingNote.trim())
    }
    return builder.toString()
}

/** Detecta no texto do Bruno o pedido de trabalhar em segundo plano. */
fun wantsBackgroundMission(text: String): Boolean {
    val normalized = text.lowercase()
    val phrases = listOf(
        "segundo plano",
        "continue trabalhando",
        "continua trabalhando",
        "fechar o app",
        "fechar o aplicativo",
        "mesmo se eu fechar",
        "enquanto eu fecho",
        "trabalhe nisso",
        "missão:",
        "missao:"
    )
    return phrases.any { normalized.contains(it) }
}

/**
 * Exceção de pausa controlada: a missão para sem falhar, guarda o
 * motivo e notifica o Bruno (ex.: precisa de autorização ou da tela).
 */
class MissionPauseException(
    val reason: String,
    val needsAuthorization: Boolean = false
) : Exception(reason)
