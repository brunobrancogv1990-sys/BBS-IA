package com.bbs.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bbs.ai.domain.missions.MissionStatus
import com.bbs.ai.domain.missions.StepKind
import com.bbs.ai.domain.model.Mission
import com.bbs.ai.ui.ChatViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tela de Missões: trabalhos em segundo plano que continuam com o
 * aplicativo fechado. Mostra objetivo, estado, plano, etapas com
 * classificação, relatório e os controles (pausar, retomar, cancelar,
 * autorizar/recusar ação sensível).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MissionsScreen(viewModel: ChatViewModel) {
    val missions by viewModel.missions.collectAsState()
    val learningRecords by viewModel.learningRecords.collectAsState()
    var expandedId by remember { mutableStateOf<Long?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Missões em segundo plano",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Trabalhos que continuam mesmo com o aplicativo fechado. " +
                "Para criar, peça no chat ou toque em \"Missão em segundo plano\" " +
                "embaixo da conversa. Etapas que precisam da tela ou da sua " +
                "autorização pausam e avisam por notificação.",
            style = MaterialTheme.typography.bodyMedium
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Text(
                text = viewModel.learningSummary(learningRecords),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(16.dp)
            )
        }

        if (missions.isEmpty()) {
            Text(
                text = "Nenhuma missão ainda.\n" +
                    "Exemplo: \"Pesquise opções de loja virtual e continue " +
                    "trabalhando mesmo se eu fechar o app.\"",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        missions.forEach { mission ->
            MissionCard(
                mission = mission,
                expanded = expandedId == mission.id,
                viewModel = viewModel,
                onToggle = {
                    expandedId = if (expandedId == mission.id) null else mission.id
                }
            )
        }
    }
}

@Composable
private fun MissionCard(
    mission: Mission,
    expanded: Boolean,
    viewModel: ChatViewModel,
    onToggle: () -> Unit
) {
    val dateFormat = remember {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Missão #${mission.id} — ${MissionStatus.label(mission.status)}",
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = mission.objective, style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Andamento: ${mission.progress}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = "Criada em ${dateFormat.format(Date(mission.createdAt))} · " +
                    "atualizada em ${dateFormat.format(Date(mission.updatedAt))}",
                style = MaterialTheme.typography.bodySmall
            )

            if (mission.status == MissionStatus.AGUARDANDO_AUTORIZACAO &&
                !mission.pendingAuthorization.isNullOrBlank()
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Preciso da sua autorização para:\n${mission.pendingAuthorization}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        viewModel.decideMissionAuthorization(mission.id, approved = true)
                    }) { Text("Autorizar e continuar") }
                    OutlinedButton(onClick = {
                        viewModel.decideMissionAuthorization(mission.id, approved = false)
                    }) { Text("Recusar") }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onToggle) {
                    Text(if (expanded) "Ocultar detalhes" else "Ver plano e etapas")
                }
                when (mission.status) {
                    MissionStatus.EXECUTANDO, MissionStatus.PENDENTE -> {
                        OutlinedButton(onClick = { viewModel.pauseMission(mission.id) }) {
                            Text("Pausar")
                        }
                    }
                    MissionStatus.PAUSADA, MissionStatus.FALHOU -> {
                        Button(onClick = { viewModel.resumeMission(mission.id) }) {
                            Text("Retomar")
                        }
                    }
                }
                if (!MissionStatus.isFinal(mission.status)) {
                    OutlinedButton(onClick = { viewModel.cancelMission(mission.id) }) {
                        Text("Cancelar")
                    }
                }
            }

            if (expanded) {
                MissionDetails(mission = mission, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun MissionDetails(mission: Mission, viewModel: ChatViewModel) {
    val steps by viewModel.observeMissionSteps(mission.id)
        .collectAsState(initial = emptyList())

    Spacer(modifier = Modifier.height(10.dp))
    if (mission.plan.isNotBlank()) {
        Text(text = "Plano", style = MaterialTheme.typography.titleSmall)
        Text(text = mission.plan, style = MaterialTheme.typography.bodySmall)
        Spacer(modifier = Modifier.height(8.dp))
    }
    Text(text = "Etapas (${steps.size})", style = MaterialTheme.typography.titleSmall)
    if (steps.isEmpty()) {
        Text(
            text = "Nenhuma etapa executada ainda.",
            style = MaterialTheme.typography.bodySmall
        )
    }
    steps.forEach { step ->
        val mark = when (step.status) {
            "ok" -> "✓"
            "erro" -> "✗"
            else -> "•"
        }
        Text(
            text = "$mark ${step.description} [${StepKind.label(step.kind)}]" +
                if (step.result.isNotBlank()) "\n   ${step.result}" else "",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 2.dp)
        )
    }
    if (mission.report.isNotBlank()) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = "Relatório", style = MaterialTheme.typography.titleSmall)
        Text(text = mission.report, style = MaterialTheme.typography.bodySmall)
    }
    Spacer(modifier = Modifier.height(8.dp))
    var confirmandoExclusao by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { confirmandoExclusao = true }) {
        Text("Excluir missão")
    }
    if (confirmandoExclusao) {
        AlertDialog(
            onDismissRequest = { confirmandoExclusao = false },
            title = { Text("Excluir missão?") },
            text = { Text("A missão e o andamento dela serão apagados. Tem certeza?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmandoExclusao = false
                    viewModel.deleteMission(mission.id)
                }) { Text("Excluir") }
            },
            dismissButton = {
                TextButton(onClick = { confirmandoExclusao = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
