package com.bbs.ai.data.judicial

import com.bbs.ai.domain.judicial.DataJud
import com.bbs.ai.domain.judicial.ProcessoResumo
import com.bbs.ai.domain.judicial.parseDataJudResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Erro de consulta judicial com mensagem em português. */
class JudicialException(message: String) : Exception(message)

/**
 * Cliente da API pública DataJud (CNJ).
 *
 * Autenticação: chave pública oficial publicada pelo CNJ (igual para
 * todos; ver [DataJud.PUBLIC_API_KEY]) ou a chave que o Bruno colar
 * nas Configurações se o CNJ trocar a pública. Só metadados de
 * processos públicos; nenhum login de tribunal é usado nem contornado.
 */
class DataJudClient {

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    /**
     * Executa uma busca no índice de um tribunal (alias, ex.:
     * api_publica_tjes) e devolve os processos encontrados.
     */
    suspend fun search(
        alias: String,
        queryJson: String,
        apiKeyOverride: String = ""
    ): List<ProcessoResumo> = withContext(Dispatchers.IO) {
        val key = apiKeyOverride.ifBlank { DataJud.PUBLIC_API_KEY }
        val request = Request.Builder()
            .url("${DataJud.BASE_URL}/$alias/_search")
            .header("Authorization", "APIKey $key")
            .header("Content-Type", "application/json")
            .post(queryJson.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> parseDataJudResponse(body)
                    response.code == 401 || response.code == 403 -> throw JudicialException(
                        "A API pública do CNJ recusou a chave (HTTP ${response.code}). " +
                            "O CNJ pode ter trocado a chave pública: confira a atual em " +
                            "${DataJud.WIKI_ACESSO} e cole em Configurações > " +
                            "Chave DataJud. Nada foi consultado."
                    )
                    response.code == 404 -> throw JudicialException(
                        "O índice \"$alias\" não foi encontrado na API pública do CNJ " +
                            "(HTTP 404). Esse tribunal pode não estar na base pública " +
                            "ou o endereço mudou."
                    )
                    else -> throw JudicialException(
                        "A API pública do CNJ respondeu com erro HTTP ${response.code}. " +
                            "Tente de novo mais tarde ou confirme na consulta oficial do tribunal."
                    )
                }
            }
        } catch (e: JudicialException) {
            throw e
        } catch (e: IOException) {
            throw JudicialException(
                "Sem conexão com a API pública do CNJ (${e.message ?: "falha de rede"}). " +
                    "Confira a internet e tente de novo."
            )
        }
    }
}
