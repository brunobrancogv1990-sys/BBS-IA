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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Configure o provedor de inteligência artificial. O BBS AI funciona com " +
                "qualquer serviço compatível com o padrão OpenAI Chat Completions.",
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Endereço do provedor (base URL)") },
            placeholder = { Text("Ex.: https://api.openai.com/v1") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Modelo") },
            placeholder = { Text("Ex.: gpt-4o-mini") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("Chave de API") },
            placeholder = { Text("Cole aqui a sua chave de API") },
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
        OutlinedTextField(
            value = systemPrompt,
            onValueChange = { systemPrompt = it },
            label = { Text("Instrução do assistente (opcional)") },
            placeholder = { Text("Ex.: Responda sempre em português e de forma simples.") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 5
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        status = null
                        val result = onSave(AiSettings(baseUrl, model, apiKey, systemPrompt))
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
                        val current = AiSettings(baseUrl, model, apiKey, systemPrompt)
                        val result = onTest(current)
                        status = if (result.isSuccess) {
                            "Conexão funcionando! O provedor respondeu."
                        } else {
                            result.exceptionOrNull()?.message ?: "Falha na conexão."
                        }
                        busy = false
                    }
                },
                enabled = !busy && apiKey.isNotBlank()
            ) { Text("Testar conexão") }
        }

        status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

        Text(
            text = "Sua chave de API fica guardada apenas neste aparelho, criptografada. " +
                "Ela só é enviada para o provedor que você configurou. " +
                "Nunca coloque a chave no código nem compartilhe com ninguém.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
