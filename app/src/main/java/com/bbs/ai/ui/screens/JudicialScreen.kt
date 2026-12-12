package com.bbs.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bbs.ai.domain.judicial.CnjNumber
import com.bbs.ai.ui.ChatViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tela Judicial (BBS Judicial Intelligence): pesquisa de processos
 * públicos na API DataJud do CNJ e monitoramento com notificação de
 * movimentação nova. Não é certidão oficial; só dados públicos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JudicialScreen(viewModel: ChatViewModel) {
    var numero by remember { mutableStateOf("") }
    var nome by remember { mutableStateOf("") }
    var cpf by remember { mutableStateOf("") }
    var tribunalAlias by remember { mutableStateOf("api_publica_tjes") }
    var apelido by remember { mutableStateOf("") }
    val result by viewModel.judicialResult.collectAsState()
    val busy by viewModel.judicialBusy.collectAsState()
    val processes by viewModel.monitoredProcesses.collectAsState()
    val dateFormat = remember {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Judicial — processos públicos",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Consulta na base pública oficial do CNJ (DataJud): tribunal, " +
                "vara, classe, assunto e últimas movimentações. Só processos " +
                "públicos — isto NÃO é certidão oficial e pode estar " +
                "desatualizado. Busca por nome pode trazer homônimos " +
                "(pessoas diferentes com o mesmo nome).",
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedTextField(
            value = numero,
            onValueChange = { numero = it },
            label = { Text("Número do processo (CNJ)") },
            placeholder = { Text("Ex.: 0000000-00.2024.8.08.0000") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { viewModel.searchProcess(numero, "", "") },
                enabled = !busy && numero.isNotBlank()
            ) { Text("Pesquisar número") }
            OutlinedButton(
                onClick = { viewModel.startMonitoringProcess(numero, apelido) },
                enabled = !busy && numero.isNotBlank()
            ) { Text("Monitorar") }
        }
        OutlinedTextField(
            value = apelido,
            onValueChange = { apelido = it },
            label = { Text("Apelido do processo monitorado (opcional)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Busca por nome ou CPF: a base pública do CNJ só encontra " +
                "pelo número do processo (nome/CPF não são públicos nela). " +
                "Por isso, nome/CPF aqui vira uma ordem pra BBS IA pesquisar " +
                "nas consultas públicas do tribunal e no Jusbrasil, achar os " +
                "números e confirmar cada um no CNJ.",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = cpf,
            onValueChange = { cpf = it },
            label = { Text("CPF (para busca no tribunal)") },
            placeholder = { Text("Ex.: 000.000.000-00") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Button(
            onClick = {
                viewModel.sendMessage(
                    "Pesquise meus processos públicos pelo CPF " + cpf +
                        " e pelo nome Bruno Branco da Silva: use a web e as " +
                        "consultas públicas oficiais (TJ-ES e outros tribunais) " +
                        "e o Jusbrasil para achar os números, confirme cada " +
                        "número no DataJud e me entregue a lista com tribunal, " +
                        "número, situação e últimas movimentações, separando " +
                        "homônimos."
                )
            },
            enabled = !busy && cpf.isNotBlank()
        ) { Text("Pesquisar pelo CPF") }

        Text(
            text = "Ou pesquise pelo nome da parte:",
            style = MaterialTheme.typography.titleSmall
        )
        OutlinedTextField(
            value = nome,
            onValueChange = { nome = it },
            label = { Text("Nome completo da parte") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = tribunalAlias,
            onValueChange = { tribunalAlias = it },
            label = { Text("Tribunal (índice DataJud)") },
            placeholder = { Text("api_publica_tjes = TJ-ES") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Text(
            text = "Exemplos: api_publica_tjes (TJ-ES), api_publica_tjsp (TJ-SP), " +
                "api_publica_trt17 (Trabalho ES), api_publica_trf2 (Federal RJ/ES), " +
                "api_publica_stj (STJ). A base nem sempre traz nomes das partes.",
            style = MaterialTheme.typography.bodySmall
        )
        Button(
            onClick = { viewModel.searchProcess("", nome, tribunalAlias) },
            enabled = !busy && nome.isNotBlank()
        ) { Text("Pesquisar nome") }

        if (busy) {
            Text(
                text = "Consultando a base pública do CNJ…",
                style = MaterialTheme.typography.bodyMedium
            )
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
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Processos monitorados (${processes.size})",
            style = MaterialTheme.typography.titleMedium
        )
        if (processes.isEmpty()) {
            Text(
                text = "Nenhum processo monitorado ainda. Informe o número " +
                    "acima e toque em Monitorar: aviso por notificação quando " +
                    "houver movimentação nova.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        processes.forEach { process ->
            val formatted = CnjNumber.parse(process.numero)?.formatado ?: process.numero
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = process.apelido,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "$formatted · ${process.tribunalNome}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = if (process.ativo) {
                            "Monitoramento ativo" +
                                (process.lastCheckedAt?.let {
                                    " · última verificação ${dateFormat.format(Date(it))}"
                                } ?: "")
                        } else {
                            "Monitoramento pausado"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (process.ultimoResumo.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = process.ultimoResumo,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                viewModel.toggleProcessMonitoring(
                                    process.id, !process.ativo
                                )
                            }
                        ) {
                            Text(if (process.ativo) "Pausar" else "Retomar")
                        }
                        OutlinedButton(
                            onClick = { viewModel.deleteMonitoredProcess(process.id) }
                        ) { Text("Excluir") }
                    }
                }
            }
        }
    }
}
