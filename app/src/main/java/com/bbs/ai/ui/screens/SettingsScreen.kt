package com.bbs.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.bbs.ai.data.prefs.AiSettings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AiSettings?,
    onSave: suspend (AiSettings) -> Result<Unit>,
    onTest: suspend (AiSettings) -> Result<String>
) {
    var baseUrl by remember { mutableStateOf(settings?.baseUrl ?: AiSettings.DEFAULT_BASE_URL) }
    var model by remember { mutableStateOf(settings?.model ?: AiSettings.DEFAULT_MODEL) }
    var apiKey by remember { mutableStateOf(settings?.apiKey ?: "") }
    var systemPrompt by remember {
        mutableStateOf(settings?.systemPrompt ?: AiSettings.DEFAULT_SYSTEM_PROMPT)
    }
    var voiceReplies by remember { mutableStateOf(settings?.voiceReplies ?: false) }
    var visionModel by remember {
        mutableStateOf(settings?.visionModel ?: AiSettings.DEFAULT_VISION_MODEL)
    }
    var teacherMode by remember { mutableStateOf(settings?.teacherMode ?: false) }
    var maxMissionSteps by remember {
        mutableStateOf((settings?.maxMissionSteps ?: AiSettings.DEFAULT_MAX_MISSION_STEPS).toString())
    }
    var maxMissionMinutes by remember {
        mutableStateOf((settings?.maxMissionMinutes ?: AiSettings.DEFAULT_MAX_MISSION_MINUTES).toString())
    }
    var backendUrl by remember {
        mutableStateOf(settings?.backendUrl ?: AiSettings.DEFAULT_BACKEND_URL)
    }
    var backendToken by remember { mutableStateOf(settings?.backendToken ?: "") }
    var datajudApiKey by remember { mutableStateOf(settings?.datajudApiKey ?: "") }
    var showKey by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Preenche os campos quando as configurações salvas terminam de carregar.
    LaunchedEffect(settings) {
        settings?.let {
            baseUrl = it.baseUrl
            model = it.model
            apiKey = it.apiKey
            systemPrompt = it.systemPrompt
            voiceReplies = it.voiceReplies
            visionModel = it.visionModel
            teacherMode = it.teacherMode
            maxMissionSteps = it.maxMissionSteps.toString()
            maxMissionMinutes = it.maxMissionMinutes.toString()
            backendUrl = it.backendUrl
            backendToken = it.backendToken
            datajudApiKey = it.datajudApiKey
        }
    }

    fun currentSettings() = AiSettings(
        baseUrl = baseUrl,
        model = model,
        apiKey = apiKey,
        visionModel = visionModel,
        systemPrompt = systemPrompt,
        voiceReplies = voiceReplies,
        teacherMode = teacherMode,
        maxMissionSteps = maxMissionSteps.toIntOrNull()
            ?: AiSettings.DEFAULT_MAX_MISSION_STEPS,
        maxMissionMinutes = maxMissionMinutes.toIntOrNull()
            ?: AiSettings.DEFAULT_MAX_MISSION_MINUTES,
        backendUrl = backendUrl,
        backendToken = backendToken,
        datajudApiKey = datajudApiKey
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "O cérebro da BBS IA roda no servidor dela: a chave do " +
                "Gemini fica guardada lá, nunca neste aplicativo. Configure " +
                "abaixo o endereço do servidor e o seu token pessoal. A " +
                "chave manual é só uma alternativa para quem não usa o servidor.",
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Endereço do provedor (base URL)") },
            placeholder = { Text("Ex.: https://generativelanguage.googleapis.com/v1beta/openai/") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Modelo") },
            placeholder = { Text("Ex.: gemini-3.5-flash-lite") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("Chave de API manual (opcional)") },
            placeholder = { Text("Só se não for usar o servidor da BBS IA") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = if (showKey) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "Ocultar" else "Mostrar")
                }
            }
        )
        if (backendUrl.isNotBlank() && backendToken.isNotBlank()) {
            Text(
                text = "Servidor configurado: o chat e as missões usam o " +
                    "servidor da BBS IA, onde a chave do Gemini fica guardada.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        OutlinedTextField(
            value = visionModel,
            onValueChange = { visionModel = it },
            label = { Text("Modelo de visão (analisar tela)") },
            placeholder = { Text("Ex.: gemini-3.5-flash-lite") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = systemPrompt,
            onValueChange = { systemPrompt = it },
            label = { Text("Instrução extra para a BBS IA (opcional)") },
            placeholder = { Text("Ex.: Seja direto e explique de forma simples.") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 5
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Responder por voz",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "A BBS IA lê a resposta final em voz alta (português).",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = voiceReplies,
                onCheckedChange = { voiceReplies = it }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Modo professora",
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text = "A BBS IA explica passo a passo, em linguagem simples, " +
                        "enquanto executa — para você aprender junto.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Switch(
                checked = teacherMode,
                onCheckedChange = { teacherMode = it }
            )
        }

        Text(
            text = "Limites das missões em segundo plano",
            style = MaterialTheme.typography.titleMedium
        )
        OutlinedTextField(
            value = maxMissionSteps,
            onValueChange = { maxMissionSteps = it.filter { c -> c.isDigit() } },
            label = { Text("Máximo de ações por missão") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        OutlinedTextField(
            value = maxMissionMinutes,
            onValueChange = { maxMissionMinutes = it.filter { c -> c.isDigit() } },
            label = { Text("Máximo de minutos por execução") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        OutlinedTextField(
            value = backendUrl,
            onValueChange = { backendUrl = it },
            label = { Text("Servidor da BBS IA") },
            placeholder = { Text("Ex.: https://bbs-ia-backend.onrender.com") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedTextField(
            value = backendToken,
            onValueChange = { backendToken = it },
            label = { Text("Token pessoal do servidor") },
            placeholder = { Text("O token criado na implantação do servidor") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = PasswordVisualTransformation()
        )
        OutlinedTextField(
            value = datajudApiKey,
            onValueChange = { datajudApiKey = it },
            label = { Text("Chave DataJud/CNJ (opcional)") },
            placeholder = { Text("Vazio = chave pública oficial do CNJ") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Text(
            text = "A consulta judicial usa a chave PÚBLICA oficial do CNJ " +
                "(igual para todos). Só preencha se o CNJ trocar a chave e a " +
                "consulta judicial parar de funcionar.",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Com servidor + token, o chat e as missões falam com o " +
                "servidor (que tem a chave do Gemini) e o andamento é " +
                "sincronizado. Sem servidor, é preciso colar uma chave " +
                "manual acima; as missões rodam neste aparelho, em " +
                "segundo plano.",
            style = MaterialTheme.typography.bodySmall
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        status = null
                        val result = onSave(currentSettings())
                        status = if (result.isSuccess) {
                            "Configurações salvas."
                        } else {
                            "Não foi possível salvar. Tente novamente."
                        }
                        busy = false
                    }
                },
                enabled = !busy
            ) { Text("Salvar") }

            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        status = "Testando…"
                        val result = onTest(currentSettings())
                        status = if (result.isSuccess) {
                            "Conexão funcionando! O provedor respondeu."
                        } else {
                            result.exceptionOrNull()?.message ?: "Falha na conexão."
                        }
                        busy = false
                    }
                },
                enabled = !busy && (apiKey.isNotBlank() ||
                    (backendUrl.isNotBlank() && backendToken.isNotBlank()))
            ) { Text("Testar conexão") }
        }

        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        Text(
            text = "Opções gratuitas ou baratas (crie a conta e pegue a chave no site " +
                "do provedor):\n" +
                "• Google Gemini (grátis no AI Studio — padrão): " +
                "https://generativelanguage.googleapis.com/v1beta/openai/\n" +
                "• Groq (grátis): https://api.groq.com/openai/v1\n" +
                "• OpenRouter (modelos :free): https://openrouter.ai/api/v1\n" +
                "• Cerebras (grátis): https://api.cerebras.ai/v1\n" +
                "• OpenAI (pago): https://api.openai.com/v1\n\n" +
                "Atenção: nem todo modelo sabe usar ferramentas. Se o modelo não " +
                "suportar, a BBS IA avisa e responde só com conversa.",
            style = MaterialTheme.typography.bodySmall
        )

        Text(
            text = "A chave do Gemini fica somente no servidor — nunca neste " +
                "aplicativo. O token do servidor e a chave manual (se você " +
                "colar uma) ficam guardados apenas neste aparelho, " +
                "criptografados, e só são enviados ao servidor/provedor " +
                "configurado. Nunca compartilhe o token com ninguém.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
