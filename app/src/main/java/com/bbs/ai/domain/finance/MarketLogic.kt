package com.bbs.ai.domain.finance

import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * Finanças — lógica pura de leitura de mercado (sem Android).
 *
 * Fontes gratuitas sem chave:
 * - Dólar: AwesomeAPI (economia.awesomeapi.com.br/last/USD-BRL).
 * - Ações B3: brapi.dev (sem token responde para alguns ativos; quando
 *   exigir token ou falhar, a ferramenta relata o erro com honestidade).
 *
 * Nada aqui promete retorno nem recomenda compra/venda como certeza:
 * são dados e contas simples (variação, médias) para o Bruno decidir.
 */

data class DollarQuote(
    val bid: Double,
    val ask: Double,
    val high: Double,
    val low: Double,
    val variationPercent: Double,
    val dateTime: String
)

/** Lê a resposta da AwesomeAPI para USD-BRL. Null se vier inesperada. */
fun parseAwesomeDollar(json: String): DollarQuote? {
    return try {
        val usd = JSONObject(json).optJSONObject("USDBRL") ?: return null
        DollarQuote(
            bid = usd.optString("bid").toDoubleOrNull() ?: return null,
            ask = usd.optString("ask").toDoubleOrNull() ?: 0.0,
            high = usd.optString("high").toDoubleOrNull() ?: 0.0,
            low = usd.optString("low").toDoubleOrNull() ?: 0.0,
            variationPercent = usd.optString("pctChange").toDoubleOrNull() ?: 0.0,
            dateTime = usd.optString("create_date")
        )
    } catch (e: Exception) {
        null
    }
}

data class StockQuote(
    val symbol: String,
    val name: String,
    val price: Double,
    val changePercent: Double,
    val dayHigh: Double,
    val dayLow: Double,
    /** Fechamentos históricos (mais antigo -> mais recente), se vierem. */
    val closes: List<Double>
)

/** Lê a resposta da brapi para um ativo. Null se vier inesperada/erro. */
fun parseBrapiStock(json: String): StockQuote? {
    return try {
        val root = JSONObject(json)
        if (root.has("error") && root.optBoolean("error")) return null
        val results = root.optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val item = results.optJSONObject(0) ?: return null
        val closes = mutableListOf<Double>()
        item.optJSONArray("historicalDataPrice")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optDouble("close", Double.NaN)
                    ?.takeIf { !it.isNaN() && it > 0 }
                    ?.let { closes.add(it) }
            }
        }
        StockQuote(
            symbol = item.optString("symbol"),
            name = item.optString("longName").ifBlank { item.optString("shortName") },
            price = item.optDouble("regularMarketPrice", Double.NaN),
            changePercent = item.optDouble("regularMarketChangePercent", 0.0),
            dayHigh = item.optDouble("regularMarketDayHigh", 0.0),
            dayLow = item.optDouble("regularMarketDayLow", 0.0),
            closes = closes
        ).takeIf { !it.price.isNaN() }
    } catch (e: Exception) {
        null
    }
}

/** Média simples dos últimos [window] valores (null se não houver). */
fun movingAverage(values: List<Double>, window: Int): Double? {
    if (values.isEmpty() || window <= 0) return null
    val slice = values.takeLast(window)
    return slice.sum() / slice.size
}

/** Variação percentual de [from] para [to]. */
fun percentChange(from: Double, to: Double): Double =
    if (from == 0.0) 0.0 else (to - from) / abs(from) * 100.0

fun formatBrl(value: Double): String =
    "R$ " + String.format(Locale("pt", "BR"), "%,.2f", value)

fun formatPercent(value: Double): String =
    String.format(Locale("pt", "BR"), "%+.2f%%", value)

/** Relatório do dólar em linguagem simples, com fonte. */
fun dollarReport(quote: DollarQuote): String = buildString {
    append("DÓLAR (USD/BRL) — fonte: AwesomeAPI (gratuita)\n")
    append("- Compra: ${formatBrl(quote.bid)} · Venda: ${formatBrl(quote.ask)}\n")
    append("- Hoje: máxima ${formatBrl(quote.high)}, mínima ${formatBrl(quote.low)}\n")
    append("- Variação do dia: ${formatPercent(quote.variationPercent)}\n")
    if (quote.dateTime.isNotBlank()) append("- Atualizado em: ${quote.dateTime}\n")
    append(
        "Leitura simples: dólar subindo encarece importados e viagens; " +
            "caindo, o contrário. Isto é dado de mercado, não recomendação."
    )
}

/** Relatório de uma ação com médias quando há histórico. */
fun stockReport(quote: StockQuote): String = buildString {
    append("${quote.symbol}")
    if (quote.name.isNotBlank()) append(" — ${quote.name}")
    append(" (B3, fonte: brapi)\n")
    append("- Preço: ${formatBrl(quote.price)} (${formatPercent(quote.changePercent)} hoje)\n")
    if (quote.dayHigh > 0 && quote.dayLow > 0) {
        append("- Hoje: máxima ${formatBrl(quote.dayHigh)}, mínima ${formatBrl(quote.dayLow)}\n")
    }
    val ma20 = movingAverage(quote.closes, 20)
    val ma50 = movingAverage(quote.closes, 50)
    if (ma20 != null && quote.closes.size >= 5) {
        append("- Média dos últimos ${minOf(20, quote.closes.size)} fechamentos: ${formatBrl(ma20)}")
        append(
            if (quote.price >= ma20) " (preço ACIMA da média curta)\n"
            else " (preço ABAIXO da média curta)\n"
        )
    }
    if (ma50 != null && quote.closes.size >= 30) {
        append("- Média dos últimos ${minOf(50, quote.closes.size)} fechamentos: ${formatBrl(ma50)}\n")
    }
    if (quote.closes.size >= 2) {
        append(
            "- No período do histórico (${quote.closes.size} fechamentos): " +
                formatPercent(percentChange(quote.closes.first(), quote.price)) + "\n"
        )
    }
    append(
        "Aviso: dado de mercado para você decidir; não é recomendação de " +
            "compra/venda nem promessa de lucro. Operação real é na sua " +
            "corretora, com a sua decisão."
    )
}
