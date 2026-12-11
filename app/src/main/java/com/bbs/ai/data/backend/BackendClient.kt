package com.bbs.ai.data.backend

import com.bbs.ai.domain.model.Mission
import com.bbs.ai.domain.model.MissionStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Sincronização OPCIONAL com o servidor da BBS IA (pasta backend/).
 *
 * Se o endereço do servidor estiver vazio nas Configurações, nada é
 * enviado e o aplicativo trabalha somente local — nenhuma nuvem ativa
 * é fingida. Com endereço configurado, o estado da missão (objetivo,
 * plano, etapas, relatório) é espelhado no servidor para continuidade
 * e acompanhamento. Senhas nunca são enviadas.
 */
class BackendClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {

    /** Testa se o servidor responde (GET /health). */
    suspend fun health(backendUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(normalize(backendUrl) + "/health")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("Servidor respondeu HTTP ${response.code}.")
                }
                body
            }
        }
    }

    /**
     * Espelha o estado da missão no servidor (melhor esforço: se falhar,
     * a missão local continua normalmente e sincroniza na próxima vez).
     */
    suspend fun syncMission(
        backendUrl: String,
        mission: Mission,
        steps: List<MissionStep>
    ): Boolean {
        if (backendUrl.isBlank()) return false
        return withContext(Dispatchers.IO) {
            try {
                val payload = JSONObject().apply {
                    put("id", mission.id)
                    put("objective", mission.objective)
                    put("plan", mission.plan)
                    put("status", mission.status)
                    put("progress", mission.progress)
                    put("report", mission.report)
                    put("pendingAuthorization", mission.pendingAuthorization ?: JSONObject.NULL)
                    put("createdAt", mission.createdAt)
                    put("updatedAt", mission.updatedAt)
                    put(
                        "steps",
                        JSONArray().apply {
                            steps.forEach { step ->
                                put(
                                    JSONObject().apply {
                                        put("description", step.description)
                                        put("kind", step.kind)
                                        put("status", step.status)
                                        put("result", step.result)
                                        put("timestamp", step.timestamp)
                                    }
                                )
                            }
                        }
                    )
                }
                val request = Request.Builder()
                    .url(normalize(backendUrl) + "/missions/${mission.id}/sync")
                    .post(payload.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                http.newCall(request).execute().use { it.isSuccessful }
            } catch (e: Exception) {
                false
            }
        }
    }

    private fun normalize(url: String): String = url.trim().trimEnd('/')
}
