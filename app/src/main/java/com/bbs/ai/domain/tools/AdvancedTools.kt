package com.bbs.ai.domain.tools

import android.content.Context
import android.content.Intent
import com.bbs.ai.browser.BrowserNav
import com.bbs.ai.browser.BrowserController
import com.bbs.ai.browser.BrowserScripts
import com.bbs.ai.data.api.ApiException
import com.bbs.ai.data.api.ApiMessage
import com.bbs.ai.data.api.ChatCompletionsClient
import com.bbs.ai.data.prefs.AiSettings
import com.bbs.ai.data.repository.MissionRepository
import com.bbs.ai.domain.missions.ExecutionContext
import com.bbs.ai.domain.missions.MissionPauseException
import com.bbs.ai.domain.ride.RideAnalyzer
import com.bbs.ai.domain.ride.RideInput
import com.bbs.ai.missions.MissionScheduler
import com.bbs.ai.vision.CaptureConsentActivity
import com.bbs.ai.vision.ScreenCapture
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Ferramentas novas da v3: navegador automatizável no aplicativo,
 * visão de tela com consentimento, analisador de corridas e criação
 * de missões em segundo plano.
 *
 * Limites honestos: navegador e captura precisam do Bruno presente;
 * em missão em segundo plano eles PAUSAM a missão e notificam.
 */

private fun requireForeground(what: String) {
    if (ExecutionContext.backgroundMode || ExecutionContext.foregroundActivity() == null) {
        throw MissionPauseException(
            reason = "Esta etapa ($what) precisa de você com o aplicativo aberto. " +
                "A missão pausou aqui e continua quando você retomar."
        )
    }
}

// ---------------------------------------------------------------------------
// Navegador
// ---------------------------------------------------------------------------

class BrowserOpenTool(private val context: Context) : AiTool {
    override val name = "navegador_abrir"
    override val description =
        "Abre um site no navegador da BBS IA (dentro do aplicativo, com o Bruno " +
            "vendo) para navegar, preencher formulários e trabalhar em plataformas. " +
            "Depois use navegador_ler, navegador_clicar e navegador_preencher."
    override val parametersSchema = """
        {"type":"object","properties":{
          "url":{"type":"string","description":"Endereço completo (https://...)."}
        },"required":["url"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Abrir no navegador: ${arguments.optString("url")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        requireForeground("abrir o navegador")
        val url = arguments.requireString("url").trim()
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return ToolResult.error("Endereço inválido: informe uma URL completa (https://...).")
        }
        val intent = Intent()
            .setClassName(context, BrowserNav.ACTIVITY_CLASS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(BrowserNav.EXTRA_URL, url)
        context.startActivity(intent)
        // Espera o navegador abrir e a página carregar.
        repeat(20) {
            if (BrowserController.isOpen()) {
                val loaded = BrowserController.loadUrl(url)
                delay(800)
                val title = BrowserController.pageTitle
                return ToolResult.ok(
                    "Navegador aberto em ${BrowserController.currentUrl.ifBlank { url }}" +
                        (if (title.isNotBlank()) " — título: $title" else "") +
                        (if (loaded) "" else " (a página ainda pode estar carregando)") +
                        ". Use navegador_ler para ver o conteúdo."
                )
            }
            delay(300)
        }
        return ToolResult.error(
            "O navegador não abriu a tempo. Peça para o Bruno abrir o aplicativo " +
                "e tente de novo."
        )
    }
}

class BrowserReadTool : AiTool {
    override val name = "navegador_ler"
    override val description =
        "Lê o texto visível da página aberta no navegador da BBS IA, para " +
            "entender o que está na tela antes de clicar ou preencher."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Ler a página do navegador"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        requireForeground("ler o navegador")
        if (!BrowserController.isOpen()) {
            return ToolResult.error(
                "O navegador não está aberto. Use navegador_abrir primeiro."
            )
        }
        val captcha = BrowserController.evalJs(BrowserScripts.detectCaptcha())
        val text = BrowserController.evalJs(BrowserScripts.extractText())
            ?: return ToolResult.error("Não consegui ler a página (ela pode estar carregando).")
        val warning = if (captcha == "CAPTCHA") {
            "\n\nATENÇÃO: a página pede verificação humana (CAPTCHA). " +
                "Não tente contornar: peça para o Bruno resolver na tela."
        } else {
            ""
        }
        return ToolResult.ok(text.take(8000) + warning)
    }
}

class BrowserClickTool : AiTool {
    override val name = "navegador_clicar"
    override val description =
        "Clica num botão ou link da página aberta, pelo texto visível " +
            "(ex.: \"Entrar\", \"Salvar\") ou por seletor CSS. Confirme o efeito " +
            "depois com navegador_ler."
    override val parametersSchema = """
        {"type":"object","properties":{
          "alvo":{"type":"string","description":"Texto do botão/link ou seletor CSS."}
        },"required":["alvo"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Clicar no navegador em: ${arguments.optString("alvo")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        requireForeground("clicar no navegador")
        if (!BrowserController.isOpen()) {
            return ToolResult.error("O navegador não está aberto. Use navegador_abrir primeiro.")
        }
        val target = arguments.requireString("alvo")
        val result = BrowserController.evalJs(BrowserScripts.clickByTextOrSelector(target))
        delay(1200)
        return when {
            result == null -> ToolResult.error("O clique não respondeu (página carregando?).")
            result == "NAO_ENCONTRADO" -> ToolResult.error(
                "Não encontrei \"$target\" na página. Leia a página com " +
                    "navegador_ler e tente o texto exato do botão."
            )
            else -> ToolResult.ok(
                "$result. Página atual: ${BrowserController.currentUrl}. " +
                    "Confira o efeito com navegador_ler."
            )
        }
    }
}

class BrowserFillTool : AiTool {
    override val name = "navegador_preencher"
    override val description =
        "Preenche um campo de formulário da página aberta, pelo nome/dica do " +
            "campo ou seletor CSS. Campos de senha são recusados: senha é sempre " +
            "o Bruno quem digita."
    override val parametersSchema = """
        {"type":"object","properties":{
          "campo":{"type":"string","description":"Nome, dica (placeholder) ou seletor CSS do campo."},
          "valor":{"type":"string","description":"Texto a preencher (nunca senha)."}
        },"required":["campo","valor"]}
    """.trimIndent()
    override val category = ToolCategory.SENSIVEL

    override fun describeAction(arguments: JSONObject): String =
        "Preencher o campo \"${arguments.optString("campo")}\" no navegador"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        requireForeground("preencher formulário no navegador")
        if (!BrowserController.isOpen()) {
            return ToolResult.error("O navegador não está aberto. Use navegador_abrir primeiro.")
        }
        val field = arguments.requireString("campo")
        val value = arguments.requireString("valor")
        val result = BrowserController.evalJs(BrowserScripts.fillField(field, value))
        return when (result) {
            "PREENCHIDO" -> ToolResult.ok("Campo \"$field\" preenchido. Confira com navegador_ler.")
            "SENHA_RECUSADA" -> ToolResult.error(
                "Esse campo é de senha. A BBS IA nunca digita senhas: peça para " +
                    "o Bruno digitar a senha ele mesmo na tela."
            )
            "NAO_ENCONTRADO" -> ToolResult.error(
                "Não encontrei o campo \"$field\". Leia a página com navegador_ler " +
                    "e tente a dica exata do campo."
            )
            else -> ToolResult.error("Não consegui preencher o campo (página carregando?).")
        }
    }
}

class BrowserBackTool : AiTool {
    override val name = "navegador_voltar"
    override val description = "Volta para a página anterior no navegador da BBS IA."
    override val parametersSchema = """{"type":"object","properties":{}}"""
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Voltar no navegador"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        requireForeground("voltar no navegador")
        if (!BrowserController.isOpen()) {
            return ToolResult.error("O navegador não está aberto.")
        }
        return if (BrowserController.goBack()) {
            delay(800)
            ToolResult.ok("Voltei. Página atual: ${BrowserController.currentUrl}.")
        } else {
            ToolResult.error("Não há página anterior no navegador.")
        }
    }
}

// ---------------------------------------------------------------------------
// Visão de tela (captura com consentimento + modelo de visão)
// ---------------------------------------------------------------------------

class CaptureAndAnalyzeScreenTool(
    private val context: Context,
    private val apiClient: ChatCompletionsClient,
    private val settingsProvider: suspend () -> AiSettings
) : AiTool {
    override val name = "capturar_e_analisar_tela"
    override val description =
        "Captura a tela do celular (o Android pede a autorização do Bruno na " +
            "hora; sem autorização, nada é capturado) e analisa a imagem com o " +
            "modelo de visão: descreve botões, textos, erros e o que aparece. " +
            "Use quando ler_tela (acessibilidade) não bastar."
    override val parametersSchema = """
        {"type":"object","properties":{
          "pergunta":{"type":"string","description":"O que você quer saber da tela."}
        },"required":["pergunta"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Capturar a tela (com sua autorização) e analisar: ${arguments.optString("pergunta")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        requireForeground("capturar a tela")
        val question = arguments.requireString("pergunta")
        val capture = ScreenCapture.capture(context)
        val file = capture.getOrElse { error ->
            return ToolResult.error(
                error.message ?: "A captura de tela não foi autorizada."
            )
        }
        val settings = settingsProvider()
        if (settings.effectiveApiKey.isBlank()) {
            return ToolResult.error(
                "Capturei a tela (salva em capturas/${file.name}), mas não há " +
                    "servidor nem chave configurados para analisar a imagem."
            )
        }
        val base64 = CaptureConsentActivity.fileToBase64(file)
        return try {
            val answer = apiClient.chat(
                baseUrl = settings.effectiveBaseUrl,
                apiKey = settings.effectiveApiKey,
                model = settings.visionModel,
                messages = listOf(
                    ApiMessage(
                        role = "user",
                        content = "Analise esta captura de tela do celular do Bruno " +
                            "e responda em português: $question\n" +
                            "Descreva os elementos visíveis relevantes (botões, " +
                            "campos, textos, erros) sem inventar o que não aparece.",
                        imageBase64 = base64
                    )
                )
            )
            ToolResult.ok("Análise da tela (captura salva em capturas/${file.name}):\n$answer")
        } catch (e: ApiException) {
            ToolResult.error(
                "Capturei a tela (salva em capturas/${file.name}), mas o modelo " +
                    "de visão (${settings.visionModel}) não analisou: ${e.message} " +
                    "Confira o modelo de visão em Configurações ou use ler_tela " +
                    "(acessibilidade) para ler os textos da tela."
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Analisador de corridas (99)
// ---------------------------------------------------------------------------

class RideAnalyzerTool : AiTool {
    override val name = "analisar_corrida_99"
    override val description =
        "Analisa uma corrida (99 ou similar) com os números que o Bruno " +
            "informar: valor, distância em km, tempo em minutos, preço do " +
            "combustível e consumo do veículo. Devolve custo, lucro, lucro " +
            "por hora/km e recomendação. Nunca invente os números: peça ao Bruno."
    override val parametersSchema = """
        {"type":"object","properties":{
          "valor":{"type":"number","description":"Valor da corrida em R$."},
          "km":{"type":"number","description":"Distância em km."},
          "minutos":{"type":"number","description":"Tempo estimado em minutos."},
          "preco_combustivel":{"type":"number","description":"Preço do combustível em R$/litro."},
          "consumo_km_litro":{"type":"number","description":"Consumo do veículo em km/litro."},
          "outros_custos":{"type":"number","description":"Outros custos em R$ (opcional)."}
        },"required":["valor","km","minutos","preco_combustivel","consumo_km_litro"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Analisar corrida de ${arguments.optString("valor")} reais, " +
            "${arguments.optString("km")} km"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val input = RideInput(
            fare = arguments.optDouble("valor", Double.NaN),
            distanceKm = arguments.optDouble("km", Double.NaN),
            minutes = arguments.optDouble("minutos", Double.NaN),
            fuelPricePerLiter = arguments.optDouble("preco_combustivel", Double.NaN),
            consumptionKmPerLiter = arguments.optDouble("consumo_km_litro", Double.NaN),
            otherCosts = arguments.optDouble("outros_custos", 0.0)
        )
        if (listOf(
                input.fare, input.distanceKm, input.minutes,
                input.fuelPricePerLiter, input.consumptionKmPerLiter
            ).any { it.isNaN() }
        ) {
            return ToolResult.error(
                "Faltam números da corrida. Peça ao Bruno: valor, km, minutos, " +
                    "preço do combustível e consumo do veículo (km/litro)."
            )
        }
        return try {
            val analysis = RideAnalyzer.analyze(input)
            ToolResult.ok(RideAnalyzer.report(input, analysis))
        } catch (e: IllegalArgumentException) {
            ToolResult.error(e.message ?: "Dados da corrida inválidos.")
        }
    }
}

// ---------------------------------------------------------------------------
// Criar missão em segundo plano
// ---------------------------------------------------------------------------

class CreateMissionTool(
    private val context: Context,
    private val missions: MissionRepository,
    private val conversationIdProvider: () -> Long?
) : AiTool {
    override val name = "criar_missao"
    override val description =
        "Cria uma missão em segundo plano: o trabalho continua mesmo com o " +
            "aplicativo fechado, com etapas registradas, notificações e retomada " +
            "automática. Use para trabalhos longos (pesquisa, preparar loja, " +
            "organizar informações) ou quando o Bruno pedir para continuar " +
            "trabalhando sem ele acompanhar."
    override val parametersSchema = """
        {"type":"object","properties":{
          "objetivo":{"type":"string","description":"Objetivo completo da missão, em português."}
        },"required":["objetivo"]}
    """.trimIndent()
    override val category = ToolCategory.ESCRITA

    override fun describeAction(arguments: JSONObject): String =
        "Criar missão em segundo plano: ${arguments.optString("objetivo").take(80)}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val objective = arguments.requireString("objetivo")
        val id = missions.createMission(objective, conversationIdProvider())
        MissionScheduler.enqueue(context, id)
        return ToolResult.ok(
            "Missão #$id criada e agendada em segundo plano: \"$objective\". " +
                "Ela continua mesmo com o aplicativo fechado; o andamento fica " +
                "na tela de Missões e as notificações avisam progresso, " +
                "problemas e pedidos de autorização."
        )
    }
}
