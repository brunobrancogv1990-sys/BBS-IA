package com.bbs.ai.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Configurações do provedor de IA (o "cérebro" da BBS IA) e da autonomia.
 * Segredos digitados pelo Bruno (chave manual e token do servidor) são
 * guardados apenas neste aparelho, criptografados
 * (EncryptedSharedPreferences).
 *
 * A chave do Gemini NUNCA fica no APK: ela mora somente no servidor
 * (pasta backend/). Com servidor + token configurados, o chat e as
 * missões falam com o servidor, que injeta a chave. Sem servidor, o
 * Bruno pode colar uma chave própria nas Configurações (opcional).
 */
data class AiSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val apiKey: String = "",
    /** Modelo com visão (analisar captura de tela), se o provedor tiver. */
    val visionModel: String = DEFAULT_VISION_MODEL,
    /** Instrução extra do Bruno, somada ao prompt principal da BBS IA. */
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    /** Ler a resposta final em voz alta (português). */
    val voiceReplies: Boolean = false,
    /** Modo professora: explicar passo a passo enquanto executa. */
    val teacherMode: Boolean = false,
    /** Limite de ações de ferramenta por missão em segundo plano. */
    val maxMissionSteps: Int = DEFAULT_MAX_MISSION_STEPS,
    /** Limite de minutos por execução de missão. */
    val maxMissionMinutes: Int = DEFAULT_MAX_MISSION_MINUTES,
    /**
     * Endereço do servidor da BBS IA (backend). É lá que a chave do
     * Gemini fica guardada. Vazio = sem servidor (nenhuma nuvem ativa
     * é fingida).
     */
    val backendUrl: String = DEFAULT_BACKEND_URL,
    /**
     * Token pessoal de acesso ao servidor (o mesmo BBS_ACCESS_TOKEN
     * configurado na hospedagem). Guardado criptografado no aparelho.
     */
    val backendToken: String = "",
    /**
     * Chave da API pública DataJud (CNJ). Vazio = usa a chave pública
     * oficial publicada pelo CNJ (igual para todos). Só preencher se o
     * CNJ trocar a chave pública.
     */
    val datajudApiKey: String = ""
) {
    /** Servidor configurado de verdade (endereço + token)? */
    val usesServer: Boolean
        get() = backendUrl.isNotBlank() && backendToken.isNotBlank()

    /**
     * Endereço que vale de verdade: com servidor, o endpoint dele
     * (…/v1), que guarda a chave do Gemini; sem servidor, o provedor
     * configurado diretamente.
     */
    val effectiveBaseUrl: String
        get() = if (usesServer) backendUrl.trim().trimEnd('/') + "/v1" else baseUrl

    /**
     * Credencial que vale de verdade: com servidor, o token pessoal
     * (a chave do Gemini nunca sai do servidor); sem servidor, a
     * chave manual que o Bruno colou (pode estar vazia).
     */
    val effectiveApiKey: String
        get() = if (usesServer) backendToken else apiKey

    /** Há como falar com o cérebro? (servidor ou chave manual) */
    val hasBrainAccess: Boolean
        get() = effectiveApiKey.isNotBlank()

    companion object {
        // Padrão gratuito para começar: Google Gemini (chave gratuita no
        // AI Studio, modelos com suporte a ferramentas e visão) pelo
        // endpoint compatível com OpenAI. O Bruno pode trocar pelo
        // provedor que preferir nas configurações (ex.: Groq).
        const val DEFAULT_BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/openai/"
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_VISION_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_SYSTEM_PROMPT = ""
        /**
         * URL padrão do servidor da BBS IA — ÚNICO lugar para trocar
         * após a implantação gratuita no Render (ex.:
         * "https://bbs-ia-backend.onrender.com"). Vazia por enquanto:
         * nenhum servidor é fingido antes de existir de verdade. O
         * Bruno também pode colar o endereço nas Configurações.
         */
        const val DEFAULT_BACKEND_URL = "https://bbs-ia-backend.vercel.app"
        const val DEFAULT_MAX_MISSION_STEPS = 40
        const val DEFAULT_MAX_MISSION_MINUTES = 30
    }
}

class SettingsRepository(context: Context) {

    // Preferências criptografadas (security-crypto 1.0.0: MasterKeys + alias).
    // Se o cofre do aparelho falhar, cai para preferências comuns para o app
    // não travar na primeira abertura — a chave fica só neste aparelho.
    private val prefs: SharedPreferences = createPrefs(context)

    private fun createPrefs(context: Context): SharedPreferences {
        return try {
            val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            EncryptedSharedPreferences.create(
                PREFS_NAME,
                masterKeyAlias,
                context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    suspend fun load(): AiSettings = withContext(Dispatchers.IO) {
        AiSettings(
            baseUrl = prefs.getString(KEY_BASE_URL, AiSettings.DEFAULT_BASE_URL)
                ?: AiSettings.DEFAULT_BASE_URL,
            model = prefs.getString(KEY_MODEL, AiSettings.DEFAULT_MODEL)
                ?: AiSettings.DEFAULT_MODEL,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            visionModel = prefs.getString(KEY_VISION_MODEL, AiSettings.DEFAULT_VISION_MODEL)
                ?: AiSettings.DEFAULT_VISION_MODEL,
            systemPrompt = prefs.getString(KEY_SYSTEM_PROMPT, AiSettings.DEFAULT_SYSTEM_PROMPT)
                ?: AiSettings.DEFAULT_SYSTEM_PROMPT,
            voiceReplies = prefs.getBoolean(KEY_VOICE_REPLIES, false),
            teacherMode = prefs.getBoolean(KEY_TEACHER_MODE, false),
            maxMissionSteps = prefs.getInt(
                KEY_MAX_MISSION_STEPS, AiSettings.DEFAULT_MAX_MISSION_STEPS
            ).coerceIn(1, 500),
            maxMissionMinutes = prefs.getInt(
                KEY_MAX_MISSION_MINUTES, AiSettings.DEFAULT_MAX_MISSION_MINUTES
            ).coerceIn(1, 24 * 60),
            backendUrl = prefs.getString(KEY_BACKEND_URL, AiSettings.DEFAULT_BACKEND_URL)
                ?: AiSettings.DEFAULT_BACKEND_URL,
            backendToken = prefs.getString(KEY_BACKEND_TOKEN, "") ?: "",
            datajudApiKey = prefs.getString(KEY_DATAJUD_KEY, "") ?: ""
        )
    }

    suspend fun save(settings: AiSettings) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putString(KEY_BASE_URL, settings.baseUrl.trim())
            .putString(KEY_MODEL, settings.model.trim())
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(KEY_VISION_MODEL, settings.visionModel.trim())
            .putString(KEY_SYSTEM_PROMPT, settings.systemPrompt)
            .putBoolean(KEY_VOICE_REPLIES, settings.voiceReplies)
            .putBoolean(KEY_TEACHER_MODE, settings.teacherMode)
            .putInt(KEY_MAX_MISSION_STEPS, settings.maxMissionSteps.coerceIn(1, 500))
            .putInt(KEY_MAX_MISSION_MINUTES, settings.maxMissionMinutes.coerceIn(1, 24 * 60))
            .putString(KEY_BACKEND_URL, settings.backendUrl.trim())
            .putString(KEY_BACKEND_TOKEN, settings.backendToken.trim())
            .putString(KEY_DATAJUD_KEY, settings.datajudApiKey.trim())
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "bbs_ai_settings"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_VISION_MODEL = "vision_model"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val KEY_VOICE_REPLIES = "voice_replies"
        private const val KEY_TEACHER_MODE = "teacher_mode"
        private const val KEY_MAX_MISSION_STEPS = "max_mission_steps"
        private const val KEY_MAX_MISSION_MINUTES = "max_mission_minutes"
        private const val KEY_BACKEND_URL = "backend_url"
        private const val KEY_BACKEND_TOKEN = "backend_token"
        private const val KEY_DATAJUD_KEY = "datajud_api_key"
    }
}
