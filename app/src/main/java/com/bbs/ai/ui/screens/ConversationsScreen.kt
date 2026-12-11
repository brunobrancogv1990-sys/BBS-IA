package com.bbs.ai.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.bbs.ai.domain.model.Conversation
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(
    conversations: List<Conversation>,
    onSelect: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onNewChat: () -> Unit
) {
    var toDelete by remember { mutableStateOf<Conversation?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Button(
            onClick = onNewChat,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) { Text("Nova conversa") }

        if (conversations.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("Nenhuma conversa ainda.\nToque em “Nova conversa” para começar.")
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(conversations) { conversation ->
                    ListItem(
                        headlineContent = { Text(conversation.title) },
                        supportingContent = { Text(formatDate(conversation.updatedAt)) },
                        trailingContent = {
                            TextButton(onClick = { toDelete = conversation }) {
                                Text("Excluir")
                            }
                        },
                        modifier = Modifier.clickable { onSelect(conversation.id) }
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    toDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Excluir conversa?") },
            text = { Text("Esta conversa e todas as mensagens serão apagadas deste aparelho.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(conversation.id)
                        toDelete = null
                    }
                ) { Text("Confirmar") }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text("Cancelar") }
            }
        )
    }
}

private fun formatDate(timestamp: Long): String {
    val format = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    return format.format(Date(timestamp))
}
