package com.bbs.ai.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Cliente HTTP compatível com o padrão OpenAI Chat Completions,
 * incluindo chamadas de ferramenta (function calling).
 *
 * Funciona com qualquer provedor que siga esse padrão (OpenAI, Groq,
 * Google Gemini via endpoint compatível, OpenRouter, Cerebras, Together,
 * DeepSeek, LM Studio local etc.): basta configurar o endereço base
 * (base URL), o modelo e a chave de API nas configurações do aplicativo.
 * Nenhuma credencial é fixada no código.
 */
open class ChatCompletionsClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {

    /** Envia as mensagens e devolve o texto da resposta do assistente. */
    @Throws(ApiException::class)
    suspend fun chat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>
    ): String {
        val result = chatWithTools(baseUrl, apiKey, model, messages, emptyList())
        val content = result.content
        if (content.isNullOrBlank()) {
            throw ApiException("O provedor retornou uma resposta vazia.")
        }
        return content
    }

    /**
     * Envia as mensagens oferecendo [tools] ao modelo e devolve texto
     * e/ou pedidos de execução de ferramenta.
     */
    @Throws(ApiException::class)
    open suspend fun chatWithTools(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<ApiMessage>,
        tools: List<ToolDefinition>
    ): ChatResult = withContext(Dispatchers.IO) {
        val url = normalizeUrl(baseUrl)
        val bodyJson = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                messages.forEach { message -> put(messageToJson(message)) }
            })
            if (tools.isNotEmpty()) {
                put("tools", JSONArray().apply {
                    tools.forEach { tool ->
                        put(
                            JSONObject().apply {
                                put("type", "function")
                                put(
                                    "function",
                                    JSONObject().apply {
                                        put("name", tool.name)
                                        put("description", tool.description)
                                        put(
                                            "parameters",
                                            try {
                                                JSONObject(tool.parametersSchemaJson)
                                            } catch (e: Exception) {
                                                JSONObject()
                                                    .put("type", "object")
                                                    .put("properties", JSONObject())
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                })
                put("tool_choice", "auto")
            }
            put("temperature", 0.7)
        }
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val providerMessage = extractProviderMessage(body)
                    throw ApiException(
                        mapHttpError(response.code, providerMessage),
                        httpCode = response.code,
                        providerMessage = providerMessage
                    )
                }
                parseResult(body)
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: UnknownHostException) {
            throw ApiException(
                "Sem conexão com a internet ou endereço do servidor inválido. " +
                    "Confira o endereço do provedor nas configurações."
            )
        } catch (e: SocketTimeoutException) {
            throw ApiException("O servidor demorou demais para responder. Tente novamente.")
        } catch (e: IOException) {
            throw ApiException("Falha de conexão: ${e.message ?: "erro desconhecido"}")
        }
    }

    private fun messageToJson(message: ApiMessage): JSONObject {
        return JSONObject().apply {
            put("role", message.role)
            if (message.toolCallId != null) {
                put("tool_call_id", message.toolCallId)
            }
            // Conteúdo: sempre presente para role "tool" e mensagens comuns.
            // Na mensagem do assistente que só pede ferramentas, alguns
            // provedores preferem a ausência do campo a um texto vazio.
            if (message.imageBase64 != null) {
                // Formato de visão do padrão OpenAI: texto + imagem.
                put(
                    "content",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("type", "text")
                                .put("text", message.content)
                        )
                        .put(
                            JSONObject()
                                .put("type", "image_url")
                                .put(
                                    "image_url",
                                    JSONObject().put(
                                        "url",
                                        "data:image/jpeg;base64," + message.imageBase64
                                    )
                                )
                        )
                )
            } else if (message.content.isNotBlank() || message.toolCalls.isEmpty()) {
                put("content", message.content)
            }
            if (message.toolCalls.isNotEmpty()) {
                put("tool_calls", JSONArray().apply {
                    message.toolCalls.forEach { call ->
                        put(
                            JSONObject().apply {
                                put("id", call.id)
                                put("type", "function")
                                put(
                                    "function",
                                    JSONObject().apply {
                                        put("name", call.name)
                                        put("arguments", call.argumentsJson)
                                    }
                                )
                                call.extraContentJson?.let { extra ->
                                    try {
                                        put("extra_content", JSONObject(extra))
                                    } catch (e: Exception) {
                                        // extra ilegível: segue sem ele
                                    }
                                }
                            }
                        )
                    }
                })
            }
        }
    }

    private fun parseResult(body: String): ChatResult {
        return try {
            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
                ?: throw ApiException("O provedor não retornou resposta. Confira o modelo configurado.")
            if (choices.length() == 0) {
                throw ApiException("O provedor não retornou resposta.")
            }
            val choice = choices.getJSONObject(0)
            val message = choice.optJSONObject("message")
                ?: throw ApiException("O provedor retornou uma resposta incompleta.")
            val content = message.optString("content").takeIf { it.isNotBlank() }
            val toolCalls = mutableListOf<ToolCall>()
            val rawCalls = message.optJSONArray("tool_calls")
            if (rawCalls != null) {
                for (i in 0 until rawCalls.length()) {
                    val raw = rawCalls.optJSONObject(i) ?: continue
                    val function = raw.optJSONObject("function") ?: continue
                    val name = function.optString("name")
                    if (name.isBlank()) continue
                    toolCalls.add(
                        ToolCall(
                            id = raw.optString("id").ifBlank { "call_$i" },
                            name = name,
                            argumentsJson = function.optString("arguments").ifBlank { "{}" },
                            extraContentJson = raw.optJSONObject("extra_content")?.toString()
                        )
                    )
                }
            }
            if (content == null && toolCalls.isEmpty()) {
                throw ApiException("O provedor retornou uma resposta vazia.")
            }
            ChatResult(
                content = content,
                toolCalls = toolCalls,
                finishReason = choice.optString("finish_reason").takeIf { it.isNotBlank() }
            )
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(
                "Não foi possível entender a resposta do provedor. " +
                    "Confira o endereço e o modelo."
            )
        }
    }

    /**
     * Normaliza o endereço informado pelo usuário para o endpoint
     * /chat/completions, aceitando:
     * - https://api.openai.com/v1
     * - https://api.openai.com/v1/chat/completions
     * - https://provedor.exemplo.com (vira .../v1/chat/completions)
     */
    fun normalizeUrl(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }

    private fun extractProviderMessage(body: String): String? {
        return try {
            JSONObject(body).optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        }
    }

    private fun mapHttpError(code: Int, providerMessage: String?): String {
        return when (code) {
            401 -> "Chave de API inválida ou expirada. Confira a chave nas configurações."
            403 -> "Acesso negado pelo provedor. Confira a chave e o modelo."
            404 -> "Modelo ou endereço não encontrado. Confira o modelo e o endereço do provedor."
            429 -> "Muitas requisições. Aguarde um pouco e tente novamente."
            in 500..599 -> "Erro no servidor do provedor. Tente novamente mais tarde."
            else -> providerMessage
                ?: "O provedor retornou erro HTTP $code."
        }
    }
}
