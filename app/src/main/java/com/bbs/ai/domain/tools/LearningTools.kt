package com.bbs.ai.domain.tools

import com.bbs.ai.data.repository.LearningRepository
import com.bbs.ai.domain.learning.learningStatsText
import org.json.JSONObject

/**
 * Aprendizado contínuo (v4): registrar resultado/lição e consultar o
 * histórico e as estatísticas. As lições entram na memória e são
 * injetadas no contexto das próximas execuções.
 */
class RecordLearningTool(private val learning: LearningRepository) : AiTool {
    override val name = "registrar_aprendizado"
    override val description =
        "Registra o resultado de um trabalho (sucesso, falha ou parcial) e a " +
            "lição aprendida, para não repetir o mesmo erro nas próximas vezes."
    override val parametersSchema = """
        {"type":"object","properties":{
          "titulo":{"type":"string","description":"O que foi feito (curto)."},
          "resultado":{"type":"string","description":"sucesso, falha ou parcial."},
          "motivo":{"type":"string","description":"Por que deu certo/errado."},
          "licao":{"type":"string","description":"Lição para as próximas execuções."}
        },"required":["titulo","resultado","licao"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Registrar aprendizado: ${arguments.optString("titulo").take(70)}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        learning.record(
            origem = "chat",
            titulo = arguments.requireString("titulo"),
            resultado = arguments.requireString("resultado"),
            motivo = arguments.optStringOrNull("motivo") ?: "",
            licao = arguments.requireString("licao")
        )
        return ToolResult.ok(
            "Aprendizado registrado e lição guardada na memória. " +
                "Ela entra no contexto das próximas execuções."
        )
    }
}

class QueryLearningTool(private val learning: LearningRepository) : AiTool {
    override val name = "consultar_aprendizado"
    override val description =
        "Mostra as estatísticas de aprendizado (sucessos/falhas) e as lições " +
            "mais recentes registradas pela BBS IA."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Consultar aprendizado e estatísticas"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val stats = learning.stats()
        val recent = learning.recent(10)
        val lessons = if (recent.isEmpty()) {
            ""
        } else {
            "\n\nRegistros recentes:\n" + recent.joinToString("\n") { record ->
                val mark = when (record.resultado) {
                    "sucesso" -> "✓"
                    "falha" -> "✗"
                    else -> "•"
                }
                "$mark [${record.origem}] ${record.titulo} — ${record.licao}"
            }
        }
        return ToolResult.ok(learningStatsText(stats) + lessons)
    }
}
