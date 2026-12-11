package com.bbs.ai.ui.screens

import android.content.Intent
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.bbs.ai.domain.tools.formatSize
import com.bbs.ai.ui.ChatViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Central de arquivos: tudo que a BBS IA criou (documentos, planilhas,
 * imagens, vídeos, áudios, projetos) num lugar só, com compartilhar e
 * apagar. Fica na pasta privada do aplicativo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(viewModel: ChatViewModel) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    val files = remember(refreshTick) { viewModel.listWorkspaceFiles() }
    val dateFormat = remember {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Central de arquivos",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = "Documentos, planilhas, imagens, vídeos, áudios e projetos " +
                "que a BBS IA criou para você. Toque em Compartilhar para " +
                "enviar para outro aplicativo.",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedButton(onClick = { refreshTick++ }) { Text("Atualizar lista") }

        if (files.isEmpty()) {
            Text(
                text = "Nenhum arquivo ainda. Peça no chat, por exemplo: " +
                    "\"crie uma planilha de gastos\" ou \"gere uma imagem de...\".",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        val grouped = files.groupBy {
            viewModel.workspaceRelativePath(it).substringBefore('/', "(raiz)")
        }
        grouped.forEach { (folder, folderFiles) ->
            Text(
                text = "📁 $folder (${folderFiles.size})",
                style = MaterialTheme.typography.titleMedium
            )
            folderFiles.forEach { file ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = viewModel.workspaceRelativePath(file),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${formatSize(file.length())} · " +
                                dateFormat.format(Date(file.lastModified())),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { shareFile(context, file) }) {
                                Text("Compartilhar")
                            }
                            OutlinedButton(onClick = {
                                viewModel.deleteWorkspaceFile(file)
                                refreshTick++
                            }) { Text("Apagar") }
                        }
                    }
                }
            }
        }
    }
}

private fun shareFile(context: android.content.Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "com.bbs.ai.fileprovider", file)
        val mime = when (file.extension.lowercase()) {
            "pdf" -> "application/pdf"
            "md", "txt", "csv" -> "text/plain"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "mp4" -> "video/mp4"
            "wav" -> "audio/wav"
            "zip" -> "application/zip"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            else -> "*/*"
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar ${file.name}"))
    } catch (e: Exception) {
        // Sem aplicativo de destino; nada a fazer aqui.
    }
}
