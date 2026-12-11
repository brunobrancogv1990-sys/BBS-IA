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
 * Cliente HTTP compatível com o padrão OpenAI Chat Completions.
 *
 * Funciona com qualquer provedor que siga esse padrão (OpenAI, Groq,
 * Together, DeepSeek, OpenRouter, LM Studio local etc.): basta configurar
 * o endereço base (base URL), o modelo e a chave de API nas configurações
 * do aplicativo. Nenhuma credencial é fixada no código.
 */
class ChatCompletionsClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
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
    ): String = withContext(Dispatchers.IO) {
        val url = normalizeUrl(baseUrl)
        val bodyJson = JSONObject().apply {
            put("model", model)
            put("messages", JSONArray().apply {
                messages.forEach { message ->
                    put(
                        JSONObject().apply {
                            put("role", message.role)
                            put("content", message.content)
                        }
                    )
                }
            })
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
                    throw ApiException(mapHttpError(response.code, body))
                }
                parseContent(body)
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

    private fun parseContent(body: String): String {
        return try {
            val json = JSONObject(body)
            val choices = json.optJSONArray("choices")
                ?: throw ApiException("O provedor não retornou resposta. Confira o modelo configurado.")
            if (choices.length() == 0) {
                throw ApiException("O provedor não retornou resposta.")
            }
            val content = choices.getJSONObject(0)
                .optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            if (content.isBlank()) {
                throw ApiException("O provedor retornou uma resposta vazia.")
            }
            content
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(
                "Não foi possível entender a resposta do provedor. " +
                    "Confira o endereço e o modelo."
            )
        }
    }

    private fun mapHttpError(code: Int, body: String): String {
        val providerMessage = try {
            JSONObject(body).optJSONObject("error")?.optString("message")
        } catch (e: Exception) {
            null
        }
        return when (code) {
            401 -> "Chave de API inválida ou expirada. Confira a chave nas configurações."
            403 -> "Acesso negado pelo provedor. Confira a chave e o modelo."
            404 -> "Modelo ou endereço não encontrado. Confira o modelo e o endereço do provedor."
            429 -> "Muitas requisições. Aguarde um pouco e tente novamente."
            in 500..599 -> "Erro no servidor do provedor. Tente novamente mais tarde."
            else -> providerMessage?.takeIf { it.isNotBlank() }
                ?: "O provedor retornou erro HTTP $code."
        }
    }
}
