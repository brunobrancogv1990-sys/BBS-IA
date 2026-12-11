package com.bbs.ai.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.bbs.ai.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Configurações do provedor de IA (o "cérebro" da BBS IA) e da autonomia.
 * A chave de API digitada pelo Bruno é guardada apenas neste aparelho,
 * criptografada (EncryptedSharedPreferences).
 *
 * Chave pré-configurada: se o APK foi compilado com a variável de
 * ambiente/segredo BBS_GROQ_API_KEY, ela entra em [BuildConfig] (nunca
 * fica escrita no código-fonte) e é usada quando o campo das
 * Configurações está vazio — assim o Bruno só instala e usa. Se ele
 * colar outra chave nas Configurações, a dele passa a valer.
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
     * Endereço do servidor (backend) opcional para sincronizar missões.
     * Vazio = somente local (nenhuma nuvem ativa é fingida).
     */
    val backendUrl: String = ""
) {
    /** Chave que vale de verdade: a do Bruno ou, se vazia, a pré-configurada. */
    val effectiveApiKey: String
        get() = apiKey.ifBlank { BuildConfig.GROQ_API_KEY }

    /** O APK veio com chave pré-configurada? (para avisar na tela) */
    val hasBuiltInKey: Boolean
        get() = BuildConfig.GROQ_API_KEY.isNotBlank()

    companion object {
        // Padrão gratuito para começar (Groq tem plano gratuito e modelos
        // com suporte a ferramentas). O Bruno pode trocar pelo provedor
        // que preferir nas configurações.
        const val DEFAULT_BASE_URL = "https://api.groq.com/openai/v1"
        const val DEFAULT_MODEL = "llama-3.3-70b-versatile"
        const val DEFAULT_VISION_MODEL = "meta-llama/llama-4-scout-17b-16e-instruct"
        const val DEFAULT_SYSTEM_PROMPT = ""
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
            backendUrl = prefs.getString(KEY_BACKEND_URL, "") ?: ""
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
    }
}
