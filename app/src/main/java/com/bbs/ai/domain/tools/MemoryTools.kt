package com.bbs.ai.domain.tools

import com.bbs.ai.domain.memory.MemoryProvider
import org.json.JSONObject

/** Ferramentas de memória persistente (preferências, projetos, decisões). */

class SaveMemoryTool(private val memory: MemoryProvider) : AiTool {
    override val name = "salvar_memoria"
    override val description =
        "Guarda um fato importante na memória permanente da BBS IA (preferência do Bruno, " +
            "projeto em andamento, decisão tomada, informação que será útil depois). " +
            "Use uma chave curta e estável, ex.: \"preferencia_resposta\", \"projeto_loja\"."
    override val parametersSchema = """
        {"type":"object","properties":{
          "chave":{"type":"string","description":"Chave curta e estável do fato (sem espaços)."},
          "valor":{"type":"string","description":"O fato completo, em português."},
          "categoria":{"type":"string","enum":["preferencia","projeto","decisao","fato"],
            "description":"Tipo do fato."}
        },"required":["chave","valor"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Salvar na memória: ${arguments.optString("chave")} = ${arguments.optString("valor").take(80)}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val key = arguments.requireString("chave")
        val value = arguments.requireString("valor")
        val category = arguments.optStringOrNull("categoria") ?: "fato"
        memory.remember(key, value, category)
        return ToolResult.ok("Memória salva: $key = $value")
    }
}

class SearchMemoryTool(private val memory: MemoryProvider) : AiTool {
    override val name = "buscar_memoria"
    override val description =
        "Consulta a memória permanente da BBS IA (preferências, projetos, decisões e fatos " +
            "guardados em conversas anteriores). Use antes de perguntar algo que o Bruno " +
            "já pode ter dito, e para retomar projetos em andamento."
    override val parametersSchema = """
        {"type":"object","properties":{
          "consulta":{"type":"string","description":"Palavras-chave do que procurar."}
        },"required":["consulta"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Consultar a memória: ${arguments.optString("consulta")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val query = arguments.requireString("consulta")
        val facts = memory.recall(query, limit = 15)
        if (facts.isEmpty()) {
            return ToolResult.ok("Nenhuma memória encontrada para \"$query\".")
        }
        val text = facts.joinToString("\n") { "- [${it.category}] ${it.key}: ${it.value}" }
        return ToolResult.ok("Memórias encontradas:\n$text")
    }
}

class DeleteMemoryTool(private val memory: MemoryProvider) : AiTool {
    override val name = "apagar_memoria"
    override val description =
        "Apaga um fato da memória permanente. Ação sensível: pede confirmação do Bruno. " +
            "Só use quando ele pedir explicitamente para esquecer algo."
    override val parametersSchema = """
        {"type":"object","properties":{
          "chave":{"type":"string","description":"Chave exata da memória a apagar."}
        },"required":["chave"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Apagar da memória a chave \"${arguments.optString("chave")}\" (não tem volta)."

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val key = arguments.requireString("chave")
        val removed = memory.forget(key)
        return if (removed) {
            ToolResult.ok("Memória apagada: $key")
        } else {
            ToolResult.error("Não existe memória com a chave \"$key\". Nada foi apagado.")
        }
    }
}
