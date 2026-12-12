package com.bbs.ai.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.bbs.ai.domain.tools.formatSize
import com.bbs.ai.ui.ChatViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Central de arquivos: tudo que a BBS IA criou (documentos, planilhas,
 * imagens, vídeos, áudios, projetos) num lugar só. Foto abre dentro do
 * aplicativo; vídeo/áudio/PDF abrem no reprodutor do celular;
 * compartilhar e apagar (com confirmação) também ficam aqui.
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
    var viewing by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<File?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }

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
                "que a BBS IA criou para você. Toque em Abrir para ver aqui " +
                "mesmo, ou Compartilhar para enviar para outro aplicativo.",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedButton(onClick = { refreshTick++ }) { Text("Atualizar lista") }
        aviso?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }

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
                        if (isImage(file)) {
                            val thumb = remember(file.absolutePath, file.lastModified()) {
                                decodeSampled(file, 480)
                            }
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = file.name,
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(220.dp)
                                        .clickable { viewing = file }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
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
                            Button(onClick = {
                                if (isImage(file) || isText(file)) {
                                    viewing = file
                                } else {
                                    aviso = openFile(context, file)
                                }
                            }) { Text("Abrir") }
                            OutlinedButton(onClick = {
                                aviso = shareFile(context, file)
                            }) { Text("Compartilhar") }
                            OutlinedButton(onClick = { deleting = file }) {
                                Text("Apagar")
                            }
                        }
                    }
                }
            }
        }
    }

    viewing?.let { file ->
        Dialog(onDismissRequest = { viewing = null }) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .padding(16.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (isImage(file)) {
                        val bitmap = remember(file.absolutePath) {
                            decodeSampled(file, 1400)
                        }
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = file.name,
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text("Não consegui abrir esta imagem.")
                        }
                    } else {
                        val texto = remember(file.absolutePath) {
                            try {
                                file.readText().take(20000)
                            } catch (e: Exception) {
                                "Não consegui ler este arquivo."
                            }
                        }
                        SelectionContainer {
                            Text(text = texto)
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            aviso = shareFile(context, file)
                        }) { Text("Compartilhar") }
                        Button(onClick = { viewing = null }) { Text("Fechar") }
                    }
                }
            }
        }
    }

    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Apagar arquivo?") },
            text = { Text("\"${file.name}\" será apagado de vez. Tem certeza?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteWorkspaceFile(file)
                    deleting = null
                    refreshTick++
                }) { Text("Apagar") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancelar") }
            }
        )
    }
}

private fun isImage(file: File): Boolean =
    file.extension.lowercase() in listOf("jpg", "jpeg", "png", "webp")

private fun isText(file: File): Boolean =
    file.extension.lowercase() in listOf("txt", "md", "csv", "json")

private fun decodeSampled(file: File, maxSize: Int) = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxSize ||
        bounds.outHeight / sample > maxSize
    ) {
        sample *= 2
    }
    BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample }
    )
} catch (e: Exception) {
    null
}

private fun mimeOf(file: File): String = when (file.extension.lowercase()) {
    "pdf" -> "application/pdf"
    "md", "txt", "csv" -> "text/plain"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "mp4" -> "video/mp4"
    "wav" -> "audio/wav"
    "mp3" -> "audio/mpeg"
    "zip" -> "application/zip"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    else -> "*/*"
}

/** Abre no aplicativo do celular (vídeo, áudio, PDF). Devolve erro ou null. */
private fun openFile(context: android.content.Context, file: File): String? {
    return try {
        val uri = FileProvider.getUriForFile(context, "com.bbs.ai.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeOf(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        null
    } catch (e: Exception) {
        "Não achei um aplicativo no celular para abrir ${file.name}. " +
            "Use Compartilhar para enviar para outro aplicativo."
    }
}

/** Compartilha o arquivo. Devolve erro ou null. */
private fun shareFile(context: android.content.Context, file: File): String? {
    return try {
        val uri = FileProvider.getUriForFile(context, "com.bbs.ai.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(file)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartilhar ${file.name}"))
        null
    } catch (e: Exception) {
        "Não consegui compartilhar ${file.name}: ${e.message ?: "erro desconhecido"}"
    }
}
