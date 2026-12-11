package com.bbs.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.bbs.ai.domain.ride.RideAnalyzer
import com.bbs.ai.domain.ride.RideInput

/**
 * Calculadora de corridas (99 e similares).
 * Só usa os números que o Bruno digitar — nenhum acesso ao aplicativo
 * 99 é inventado.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RideScreen() {
    var fare by remember { mutableStateOf("") }
    var km by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var fuelPrice by remember { mutableStateOf("") }
    var consumption by remember { mutableStateOf("") }
    var otherCosts by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun parse(value: String): Double? =
        value.trim().replace(",", ".").toDoubleOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Vale a corrida?",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Informe os números da corrida (99 ou similar) e a BBS IA " +
                "calcula custo, lucro, lucro por hora e por km, com recomendação.",
            style = MaterialTheme.typography.bodyMedium
        )

        NumberField(fare, { fare = it }, "Valor da corrida (R$)", "Ex.: 18,50")
        NumberField(km, { km = it }, "Distância (km)", "Ex.: 7,5")
        NumberField(minutes, { minutes = it }, "Tempo estimado (minutos)", "Ex.: 22")
        NumberField(fuelPrice, { fuelPrice = it }, "Preço do combustível (R$/litro)", "Ex.: 5,89")
        NumberField(consumption, { consumption = it }, "Consumo do veículo (km/litro)", "Ex.: 12")
        NumberField(otherCosts, { otherCosts = it }, "Outros custos (R$, opcional)", "Ex.: 0")

        Button(
            onClick = {
                val input = RideInput(
                    fare = parse(fare) ?: Double.NaN,
                    distanceKm = parse(km) ?: Double.NaN,
                    minutes = parse(minutes) ?: Double.NaN,
                    fuelPricePerLiter = parse(fuelPrice) ?: Double.NaN,
                    consumptionKmPerLiter = parse(consumption) ?: Double.NaN,
                    otherCosts = parse(otherCosts) ?: 0.0
                )
                if (listOf(
                        input.fare, input.distanceKm, input.minutes,
                        input.fuelPricePerLiter, input.consumptionKmPerLiter
                    ).any { it.isNaN() }
                ) {
                    error = "Preencha valor, km, minutos, preço do combustível e consumo."
                    result = null
                } else {
                    try {
                        val analysis = RideAnalyzer.analyze(input)
                        result = RideAnalyzer.report(input, analysis)
                        error = null
                    } catch (e: IllegalArgumentException) {
                        error = e.message
                        result = null
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Analisar corrida") }

        error?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }
        result?.let { text ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}
