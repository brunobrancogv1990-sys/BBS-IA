package com.bbs.ai.domain.tools

import android.accessibilityservice.AccessibilityService
import com.bbs.ai.accessibility.AccessibilityController
import com.bbs.ai.accessibility.BbsAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Ferramentas de controle do aparelho (Etapa 3).
 *
 * Só funcionam se o Bruno tiver ativado o serviço de acessibilidade da
 * BBS IA nas configurações do Android. Sem isso, devolvem um erro claro
 * explicando como ativar — nunca fingem que executaram.
 *
 * Tocar e digitar são ações sensíveis: o portão de autorização pede a
 * confirmação do Bruno (com a opção de permitir durante a tarefa).
 */

private const val NOT_ENABLED_MESSAGE =
    "O controle do aparelho está desligado. Para a BBS IA poder ler a tela e tocar " +
        "por você, o Bruno precisa ativar em Configurações do Android > Acessibilidade > " +
        "BBS IA — controle do aparelho (ou na tela Permissões do aplicativo). " +
        "Sem essa permissão, eu não consigo ver nem tocar na tela."

private fun serviceOrNull(): BbsAccessibilityService? = AccessibilityController.service

class ReadScreenTool : AiTool {
    override val name = "ler_tela"
    override val description =
        "Lê a tela atual do celular: qual aplicativo está aberto e quais textos, botões " +
            "e campos estão visíveis (com posição). Use antes de tocar em qualquer coisa " +
            "e para verificar o resultado de uma ação. Exige o controle do aparelho ativado."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String = "Ler a tela atual do celular"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val service = serviceOrNull()
                ?: return@withContext ToolResult.error(NOT_ENABLED_MESSAGE)
            val result = service.readScreen()
            ToolResult(result.success, result.message)
        }
}

class TapScreenTool : AiTool {
    override val name = "tocar_na_tela"
    override val description =
        "Toca num elemento da tela atual pelo texto dele (ex.: nome de um botão) ou por " +
            "coordenadas x/y obtidas com ler_tela. Ação sensível: pede confirmação do Bruno. " +
            "Nunca toque em confirmar pagamento, enviar, excluir ou aceitar sem ele autorizar " +
            "explicitamente aquela ação."
    override val parametersSchema = """
        {"type":"object","properties":{
          "texto":{"type":"string","description":"Texto ou descrição do elemento a tocar."},
          "x":{"type":"integer","description":"Coordenada X (alternativa ao texto)."},
          "y":{"type":"integer","description":"Coordenada Y (alternativa ao texto)."}
        }}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String {
        val text = arguments.optStringOrNull("texto")
        return if (text != null) {
            "Tocar em \"$text\" na tela do celular."
        } else {
            "Tocar na posição x=${arguments.optInt("x")}, y=${arguments.optInt("y")} da tela."
        }
    }

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val service = serviceOrNull()
                ?: return@withContext ToolResult.error(NOT_ENABLED_MESSAGE)
            val text = arguments.optStringOrNull("texto")
            if (text != null) {
                val result = service.tapByText(text)
                ToolResult(result.success, result.message)
            } else if (arguments.has("x") && arguments.has("y")) {
                val x = arguments.optInt("x")
                val y = arguments.optInt("y")
                if (service.tapAt(x, y)) {
                    ToolResult.ok("Toquei na posição x=$x, y=$y.")
                } else {
                    ToolResult.error("O toque na posição x=$x, y=$y não foi aceito pelo aparelho.")
                }
            } else {
                ToolResult.error("Informe o texto do elemento ou as coordenadas x e y.")
            }
        }
}

class TypeOnScreenTool : AiTool {
    override val name = "digitar_na_tela"
    override val description =
        "Digita um texto no campo em foco da tela atual (ou no primeiro campo de texto). " +
            "Ação sensível: pede confirmação do Bruno. Nunca digite senhas, códigos de " +
            "autenticação ou dados bancários."
    override val parametersSchema = """
        {"type":"object","properties":{
          "texto":{"type":"string","description":"Texto a digitar no campo."}
        },"required":["texto"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Digitar na tela: \"${arguments.optString("texto").take(80)}\""

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val service = serviceOrNull()
                ?: return@withContext ToolResult.error(NOT_ENABLED_MESSAGE)
            val result = service.typeText(arguments.requireString("texto"))
            ToolResult(result.success, result.message)
        }
}

class ScrollScreenTool : AiTool {
    override val name = "rolar_tela"
    override val description =
        "Rola a tela atual para baixo ou para cima, para ver mais conteúdo."
    override val parametersSchema = """
        {"type":"object","properties":{
          "direcao":{"type":"string","enum":["baixo","cima"],
            "description":"Para onde rolar."}
        },"required":["direcao"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Rolar a tela para ${arguments.optString("direcao")}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val service = serviceOrNull()
                ?: return@withContext ToolResult.error(NOT_ENABLED_MESSAGE)
            val forward = arguments.optString("direcao").lowercase() != "cima"
            val result = service.scroll(forward)
            ToolResult(result.success, result.message)
        }
}

class GlobalActionTool : AiTool {
    override val name = "acao_do_aparelho"
    override val description =
        "Executa uma ação global do celular: voltar, inicio (tela inicial) ou recentes " +
            "(aplicativos recentes)."
    override val parametersSchema = """
        {"type":"object","properties":{
          "acao":{"type":"string","enum":["voltar","inicio","recentes"],
            "description":"Ação global a executar."}
        },"required":["acao"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Ação do aparelho: ${arguments.optString("acao")}"

    override suspend fun execute(arguments: JSONObject): ToolResult =
        withContext(Dispatchers.Main) {
            val service = serviceOrNull()
                ?: return@withContext ToolResult.error(NOT_ENABLED_MESSAGE)
            val action = when (arguments.optString("acao").lowercase()) {
                "voltar" -> AccessibilityService.GLOBAL_ACTION_BACK
                "inicio", "início" -> AccessibilityService.GLOBAL_ACTION_HOME
                "recentes" -> AccessibilityService.GLOBAL_ACTION_RECENTS
                else -> return@withContext ToolResult.error(
                    "Ação inválida. Use voltar, inicio ou recentes."
                )
            }
            val result = service.globalAction(action)
            ToolResult(result.success, result.message)
        }
}
