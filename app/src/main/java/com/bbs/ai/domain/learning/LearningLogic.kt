package com.bbs.ai.domain.learning

/**
 * Aprendizado contínuo — lógica pura.
 *
 * Cada missão/delegação/tarefa relevante gera um registro de resultado
 * (sucesso/falha/parcial + motivo + lição). As lições viram memória
 * (categoria "licao") e são injetadas no contexto das próximas
 * execuções, para a BBS IA não repetir o mesmo erro. As estatísticas
 * aparecem na tela de Missões.
 */
data class LearningRecord(
    val id: Long,
    /** "missao", "delegacao", "tarefa" ou "chat". */
    val origem: String,
    val titulo: String,
    /** "sucesso", "falha" ou "parcial". */
    val resultado: String,
    val motivo: String,
    val licao: String,
    val createdAt: Long
)

data class LearningStats(
    val total: Int,
    val sucessos: Int,
    val falhas: Int,
    val parciais: Int,
    val taxaSucessoPercent: Double
)

fun computeLearningStats(records: List<LearningRecord>): LearningStats {
    val sucessos = records.count { it.resultado == "sucesso" }
    val falhas = records.count { it.resultado == "falha" }
    val parciais = records.count { it.resultado == "parcial" }
    val total = records.size
    return LearningStats(
        total = total,
        sucessos = sucessos,
        falhas = falhas,
        parciais = parciais,
        taxaSucessoPercent = if (total == 0) 0.0 else sucessos * 100.0 / total
    )
}

/** Texto curto das estatísticas para a tela de Missões. */
fun learningStatsText(stats: LearningStats): String {
    if (stats.total == 0) {
        return "Aprendizado: nenhum resultado registrado ainda. " +
            "Cada missão concluída ou que falhar vira uma lição para as próximas."
    }
    val taxa = String.format(java.util.Locale("pt", "BR"), "%.0f%%", stats.taxaSucessoPercent)
    return "Aprendizado: ${stats.total} resultado(s) registrado(s) — " +
        "${stats.sucessos} sucesso(s), ${stats.parciais} parcial(is), " +
        "${stats.falhas} falha(s). Taxa de sucesso: $taxa. " +
        "As lições ficam na memória e entram no contexto das próximas execuções."
}

/** Chave de memória estável para uma lição (sem duplicar a mesma). */
fun lessonMemoryKey(titulo: String): String {
    val slug = titulo.lowercase()
        .replace(Regex("[^a-z0-9áéíóúâêôãõç ]"), " ")
        .trim()
        .replace(Regex("\\s+"), "_")
        .take(60)
    return "licao_$slug"
}
