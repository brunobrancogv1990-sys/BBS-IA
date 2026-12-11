package com.bbs.ai.domain.tools

import com.bbs.ai.domain.finance.dollarReport
import com.bbs.ai.domain.finance.parseAwesomeDollar
import com.bbs.ai.domain.finance.parseBrapiStock
import com.bbs.ai.domain.finance.stockReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Consulta de mercado (v4) com fontes gratuitas sem chave:
 * dólar via AwesomeAPI e ações da B3 via brapi. Quando a fonte não
 * responder (ou exigir token), o erro é relatado com honestidade —
 * nenhum número é inventado. Sem recomendação garantida de investimento.
 */
class MarketTool : AiTool {
    override val name = "consultar_mercado"
    override val description =
        "Consulta dados reais de mercado: dólar (USD/BRL) e ações da B3 " +
            "(ex.: PETR4, VALE3, BOVA11, ABEV3), com variação do dia e médias " +
            "quando há histórico. Fontes gratuitas; sem promessa de lucro."
    override val parametersSchema = """
        {"type":"object","properties":{
          "ativo":{"type":"string","description":"\"dolar\" ou o código da ação/ETF na B3, ex.: PETR4."}
        },"required":["ativo"]}
    """.trimIndent()
    override val category = ToolCategory.LEITURA

    override fun describeAction(arguments: JSONObject): String =
        "Consultar mercado: ${arguments.optString("ativo")}"

    override suspend fun execute(arguments: JSONObject): ToolResult {
        val asset = arguments.requireString("ativo").trim()
        val http = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        return try {
            if (asset.lowercase() in listOf("dolar", "dólar", "usd", "usd-brl", "usdbrl")) {
                val body = fetch(http, "https://economia.awesomeapi.com.br/last/USD-BRL")
                val quote = parseAwesomeDollar(body)
                    ?: return ToolResult.error(
                        "A fonte gratuita do dólar (AwesomeAPI) devolveu uma " +
                            "resposta inesperada. Tente de novo em alguns minutos."
                    )
                ToolResult.ok(dollarReport(quote))
            } else {
                val symbol = asset.uppercase().filter { it.isLetterOrDigit() }
                if (symbol.isBlank()) {
                    return ToolResult.error("Informe \"dolar\" ou o código da ação, ex.: PETR4.")
                }
                val body = fetch(
                    http,
                    "https://brapi.dev/api/quote/$symbol?range=3mo&interval=1d"
                )
                val quote = parseBrapiStock(body)
                    ?: return ToolResult.error(
                        "Não consegui cotação de $symbol na fonte gratuita (brapi). " +
                            "Ela pode exigir token para esse ativo ou estar fora do ar. " +
                            "Confira o código (ex.: PETR4, VALE3, BOVA11) ou veja na " +
                            "corretora do Bruno. Nenhum número foi inventado."
                    )
                ToolResult.ok(stockReport(quote))
            }
        } catch (e: Exception) {
            ToolResult.error(
                "Falha ao consultar o mercado: ${e.message ?: "sem conexão"}. " +
                    "Confira a internet e tente de novo."
            )
        }
    }

    private suspend fun fetch(http: OkHttpClient, url: String): String =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url)
                .header("User-Agent", "BBS-IA/4.0 (Android)")
                .build()
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful && body.isBlank()) {
                    throw IllegalStateException("a fonte respondeu HTTP ${response.code}")
                }
                body
            }
        }
}
