package com.bbs.ai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.bbs.ai.domain.agents.ConfirmationDecision
import com.bbs.ai.domain.model.ChatMessage
import com.bbs.ai.domain.model.Role
import com.bbs.ai.ui.ChatViewModel
import com.bbs.ai.ui.PanelStatus
import com.bbs.ai.ui.PanelStep
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: ChatViewModel) {
    val messages by viewModel.messages.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val panelSteps by viewModel.panelSteps.collectAsState()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val voiceText by viewModel.voiceText.collectAsState()

    var input by rememberSaveable { mutableStateOf("") }
    var anexoBase64 by remember { mutableStateOf<String?>(null) }
    var micDenied by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceInput()
        } else {
            micDenied = true
        }
    }

    val fotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            anexoBase64 = imagemParaBase64(context, uri)
        }
    }

    // Texto reconhecido por voz vai para o campo, para o Bruno conferir e enviar.
    LaunchedEffect(voiceText) {
        voiceText?.let { text ->
            input = text
            viewModel.clearVoiceText()
        }
    }

    LaunchedEffect(messages.size, panelSteps.size) {
        val total = messages.size + if (panelSteps.isNotEmpty()) 1 else 0
        if (total > 0) {
            scope.launch { listState.animateScrollToItem(total - 1) }
        }
    }

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        if (messages.isEmpty() && panelSteps.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Olá! Eu sou a BBS IA.",
                    style = MaterialTheme.typography.headlineSmall
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Não sou só um chat: eu executo. Peça, por exemplo:\n" +
                        "“Pesquise na web e resuma as opções”\n" +
                        "“Crie um documento em PDF com este texto”\n" +
                        "“Abra o WhatsApp”\n" +
                        "“Lembre que eu prefiro respostas curtas”\n" +
                        "“Pesquise isso e continue trabalhando mesmo se eu fechar o app”",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(messages) { message ->
                    MessageBubble(
                        message = message,
                        onSpeak = { viewModel.speak(message.content) }
                    )
                }
                if (panelSteps.isNotEmpty() || isLoading) {
                    item {
                        ExecutionPanel(steps = panelSteps, isRunning = isLoading)
                    }
                }
            }
        }

        error?.let { message ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = message,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    TextButton(onClick = { viewModel.clearError() }) { Text("OK") }
                }
            }
        }

        if (isListening) {
            Text(
                text = "Ouvindo… fale agora",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    if (isListening) {
                        viewModel.stopVoiceInput()
                    } else {
                        val granted = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            viewModel.startVoiceInput()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }
            ) {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = "Falar por voz",
                    tint = if (isListening) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
            IconButton(onClick = {
                fotoLauncher.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageOnly
                    )
                )
            }) {
                Icon(
                    Icons.Default.AttachFile,
                    contentDescription = "Anexar foto",
                    tint = if (anexoBase64 != null) {
                        MaterialTheme.colorScheme.secondary
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Dê uma ordem ou faça uma pergunta…") },
                maxLines = 5
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (isLoading) {
                Button(onClick = { viewModel.cancelRun() }) {
                    Icon(Icons.Default.Stop, contentDescription = "Parar")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Parar")
                }
            } else {
                Button(
                    onClick = {
                        if (input.isNotBlank() || anexoBase64 != null) {
                            viewModel.sendMessage(input, anexoBase64)
                            input = ""
                            anexoBase64 = null
                        }
                    },
                    enabled = input.isNotBlank() || anexoBase64 != null
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Enviar")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Enviar")
                }
            }
        }

        // Missão em segundo plano: continua mesmo com o aplicativo fechado.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    if (input.isNotBlank()) {
                        viewModel.startMission(input)
                        input = ""
                    }
                },
                enabled = input.isNotBlank() && !isLoading
            ) {
                Icon(
                    Icons.Default.RocketLaunch,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Missão em segundo plano")
            }
        }
    }

    // Portão de autorização: ação sensível espera a decisão do Bruno.
    pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = {
                viewModel.answerConfirmation(ConfirmationDecision.CANCELAR)
            },
            icon = { Icon(Icons.Default.Lock, contentDescription = null) },
            title = { Text("Preciso da sua autorização") },
            text = {
                Text(
                    pending.descricao +
                        "\n\nVocê pode autorizar só desta vez, permitir durante " +
                        "esta tarefa, ou cancelar esta ação."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.answerConfirmation(ConfirmationDecision.CONFIRMAR)
                    }
                ) { Text("Confirmar") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            viewModel.answerConfirmation(
                                ConfirmationDecision.PERMITIR_NA_EXECUCAO
                            )
                        }
                    ) { Text("Permitir nesta tarefa") }
                    TextButton(
                        onClick = {
                            viewModel.answerConfirmation(ConfirmationDecision.CANCELAR)
                        }
                    ) { Text("Cancelar") }
                }
            }
        )
    }

    if (micDenied) {
        AlertDialog(
            onDismissRequest = { micDenied = false },
            title = { Text("Microfone sem permissão") },
            text = {
                Text(
                    "Para falar com a BBS IA por voz, autorize o microfone. " +
                        "Você pode liberar na tela Permissões do aplicativo."
                )
            },
            confirmButton = {
                TextButton(onClick = { micDenied = false }) { Text("Entendi") }
            }
        )
    }
}

/** Painel de execução: plano, passos, resultados e problemas em tempo real. */
@Composable
private fun ExecutionPanel(steps: List<PanelStep>, isRunning: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Execução",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            if (steps.isEmpty() && isRunning) {
                Text(
                    text = "Entendendo a ordem e planejando…",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            steps.forEach { step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    StepIcon(step.status)
                    Spacer(modifier = Modifier.width(8.dp))
                    SelectionContainer(modifier = Modifier.weight(1f)) {
                    Text(
                        text = step.texto,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepIcon(status: PanelStatus) {
    val modifier = Modifier.size(18.dp)
    when (status) {
        PanelStatus.PLANO -> Icon(
            Icons.Default.Info, contentDescription = "Plano", modifier = modifier,
            tint = MaterialTheme.colorScheme.primary
        )
        PanelStatus.EXECUTANDO -> CircularProgressIndicator(modifier = modifier)
        PanelStatus.OK -> Icon(
            Icons.Default.CheckCircle, contentDescription = "Concluído", modifier = modifier,
            tint = MaterialTheme.colorScheme.secondary
        )
        PanelStatus.ERRO -> Icon(
            Icons.Default.Error, contentDescription = "Erro", modifier = modifier,
            tint = MaterialTheme.colorScheme.error
        )
        PanelStatus.AUTORIZACAO -> Icon(
            Icons.Default.Lock, contentDescription = "Autorização", modifier = modifier,
            tint = MaterialTheme.colorScheme.primary
        )
        PanelStatus.PROBLEMA -> Icon(
            Icons.Default.Warning, contentDescription = "Problema", modifier = modifier,
            tint = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, onSpeak: () -> Unit) {
    val isUser = message.role == Role.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isUser) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                SelectionContainer {
                Text(
                    text = markdownLeve(message.content),
                    color = if (isUser) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                }
                if (!isUser) {
                    val clipboard = LocalClipboardManager.current
                    Row {
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(message.content))
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "Copiar resposta",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onSpeak,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.VolumeUp,
                            contentDescription = "Ouvir resposta",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    }
                }
            }
        }
    }
}

/** Renderiza **negrito** simples e remove crases de código do texto da IA. */
private fun markdownLeve(texto: String) = buildAnnotatedString {
    val limpo = texto.replace("`", "")
        .replace(Regex("(?m)^#{1,6}\\s+"), "")
        .replace(Regex("\\[(.+?)\\]\\((.+?)\\)"), "$1 ($2)")
    var i = 0
    while (i < limpo.length) {
        val abre = limpo.indexOf("**", i)
        if (abre < 0) { append(limpo.substring(i)); break }
        val fecha = limpo.indexOf("**", abre + 2)
        if (fecha < 0) { append(limpo.substring(i)); break }
        append(limpo.substring(i, abre))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(limpo.substring(abre + 2, fecha))
        }
        i = fecha + 2
    }
}

/** Lê a foto escolhida, reduz para no máximo 1024px e devolve JPEG base64. */
private fun imagemParaBase64(
    context: android.content.Context,
    uri: android.net.Uri
): String? = try {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    val bitmap = bytes?.let {
        android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)
    }
    if (bitmap == null) {
        null
    } else {
        val maior = maxOf(bitmap.width, bitmap.height)
        val escala = if (maior > 1024) 1024f / maior else 1f
        val reduzida = if (escala < 1f) {
            android.graphics.Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * escala).toInt().coerceAtLeast(1),
                (bitmap.height * escala).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val saida = java.io.ByteArrayOutputStream()
        reduzida.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, saida)
        android.util.Base64.encodeToString(
            saida.toByteArray(), android.util.Base64.NO_WRAP
        )
    }
} catch (e: Exception) {
    null
}
