package com.bbs.ai.domain.ride

import java.util.Locale
import kotlin.math.max

/**
 * Analisador de corridas (99 e similares) — lógica pura, testável.
 *
 * Usa SOMENTE os dados que o Bruno informar (valor, distância, tempo,
 * combustível e consumo). Não acessa o aplicativo 99 nem inventa dados.
 */
data class RideInput(
    /** Valor que a corrida paga, em R$. */
    val fare: Double,
    /** Distância da corrida, em km. */
    val distanceKm: Double,
    /** Tempo estimado da corrida, em minutos. */
    val minutes: Double,
    /** Preço do combustível, em R$/litro. */
    val fuelPricePerLiter: Double,
    /** Consumo do veículo, em km por litro. */
    val consumptionKmPerLiter: Double,
    /** Outros custos da corrida (pedágio etc.), em R$. */
    val otherCosts: Double = 0.0
)

data class RideAnalysis(
    val fuelLiters: Double,
    val fuelCost: Double,
    val totalCost: Double,
    val profit: Double,
    val profitPerHour: Double,
    val profitPerKm: Double,
    val farePerKm: Double,
    /** "boa", "razoavel", "fraca" ou "recusar". */
    val verdict: String,
    val recommendation: String
)

object RideAnalyzer {

    // Referências de lucro por hora (R$/h) para a recomendação.
    // São parâmetros de bom senso, explicados no relatório — o Bruno
    // pode pedir outra régua e a BBS IA recalcula com os números dele.
    const val GOOD_PROFIT_PER_HOUR = 35.0
    const val OK_PROFIT_PER_HOUR = 25.0

    fun analyze(input: RideInput): RideAnalysis {
        require(input.fare >= 0) { "O valor da corrida não pode ser negativo." }
        require(input.distanceKm > 0) { "Informe a distância da corrida em km (maior que zero)." }
        require(input.minutes > 0) { "Informe o tempo estimado em minutos (maior que zero)." }
        require(input.fuelPricePerLiter >= 0) { "O preço do combustível não pode ser negativo." }
        require(input.consumptionKmPerLiter > 0) {
            "Informe o consumo do veículo em km por litro (maior que zero)."
        }
        require(input.otherCosts >= 0) { "Outros custos não podem ser negativos." }

        val fuelLiters = input.distanceKm / input.consumptionKmPerLiter
        val fuelCost = fuelLiters * input.fuelPricePerLiter
        val totalCost = fuelCost + input.otherCosts
        val profit = input.fare - totalCost
        val hours = input.minutes / 60.0
        val profitPerHour = profit / hours
        val profitPerKm = profit / input.distanceKm
        val farePerKm = input.fare / input.distanceKm

        val (verdict, recommendation) = when {
            profit <= 0 -> "recusar" to
                "Não vale a pena: o custo estimado (${money(totalCost)}) " +
                "come o valor da corrida (${money(input.fare)}). " +
                "Você terminaria com ${money(profit)}."
            profitPerHour >= GOOD_PROFIT_PER_HOUR -> "boa" to
                "Corrida boa: lucro estimado de ${money(profit)} " +
                "(${money(profitPerHour)}/hora e ${money(profitPerKm)}/km). Vale aceitar."
            profitPerHour >= OK_PROFIT_PER_HOUR -> "razoavel" to
                "Corrida razoável: lucro estimado de ${money(profit)} " +
                "(${money(profitPerHour)}/hora). Aceite se o destino ajudar " +
                "a próxima corrida; se for para longe de movimento, pense duas vezes."
            else -> "fraca" to
                "Corrida fraca: lucro estimado de só ${money(profit)} " +
                "(${money(profitPerHour)}/hora e ${money(profitPerKm)}/km). " +
                "Só aceite se estiver parado sem opção melhor."
        }

        return RideAnalysis(
            fuelLiters = fuelLiters,
            fuelCost = fuelCost,
            totalCost = totalCost,
            profit = profit,
            profitPerHour = profitPerHour,
            profitPerKm = profitPerKm,
            farePerKm = farePerKm,
            verdict = verdict,
            recommendation = recommendation
        )
    }

    /** Relatório completo em português, para a ferramenta e para a tela. */
    fun report(input: RideInput, analysis: RideAnalysis): String {
        return buildString {
            append("Análise da corrida (com os dados informados):\n")
            append("- Valor da corrida: ${money(input.fare)}\n")
            append("- Distância: ${number(input.distanceKm)} km em ${number(input.minutes)} min\n")
            append(
                "- Combustível: ${number(analysis.fuelLiters)} L " +
                    "(consumo ${number(input.consumptionKmPerLiter)} km/L, " +
                    "${money(input.fuelPricePerLiter)}/L) = ${money(analysis.fuelCost)}\n"
            )
            if (input.otherCosts > 0) {
                append("- Outros custos: ${money(input.otherCosts)}\n")
            }
            append("- Custo total estimado: ${money(analysis.totalCost)}\n")
            append("- Lucro estimado: ${money(analysis.profit)}\n")
            append("- Lucro por hora: ${money(analysis.profitPerHour)}/h\n")
            append("- Lucro por km: ${money(analysis.profitPerKm)}/km ")
            append("(valor bruto ${money(analysis.farePerKm)}/km)\n")
            append("\nRecomendação: ${analysis.recommendation}\n")
            append(
                "Observação: estimativa só com os números informados; não inclui " +
                    "desgaste do veículo, tempo de espera nem deslocamento até o passageiro."
            )
        }
    }

    fun money(value: Double): String =
        "R$ " + String.format(Locale("pt", "BR"), "%,.2f", value)

    fun number(value: Double): String {
        val rounded = max(value, 0.0)
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            String.format(Locale("pt", "BR"), "%.2f", rounded)
        }
    }
}
