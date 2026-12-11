package com.bbs.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bbs.ai.domain.agents.SpecialistAgents

/**
 * Painel de agentes: os 20 especialistas da BBS IA. O agente principal
 * delega partes do trabalho a eles (delegar_para_agente); cada um tem
 * instrução própria e só usa as ferramentas da especialidade dele.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentsScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Agentes especializados",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "A BBS IA trabalha com ${SpecialistAgents.all.size} agentes " +
                "especializados. Você só dá a ordem no chat: o agente principal " +
                "delega cada parte ao especialista certo, ele executa com as " +
                "ferramentas dele e o resultado é verificado antes de chegar " +
                "a você. Ações sensíveis continuam pedindo sua autorização.",
            style = MaterialTheme.typography.bodyMedium
        )
        SpecialistAgents.all.forEach { agent ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = agent.nome,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = agent.descricao,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Ferramentas: ${agent.ferramentas.size}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
