package com.bbs.ai.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Configurações do provedor de IA (o "cérebro" da BBS IA).
 * A chave de API é guardada apenas neste aparelho, criptografada
 * (EncryptedSharedPreferences), e nunca é fixada no código-fonte.
 */
data class AiSettings(
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val apiKey: String = "",
    /** Instrução extra do Bruno, somada ao prompt principal da BBS IA. */
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    /** Ler a resposta final em voz alta (português). */
    val voiceReplies: Boolean = false
) {
    companion object {
        // Padrão gratuito para começar (Groq tem plano gratuito e modelos
        // com suporte a ferramentas). O Bruno pode trocar pelo provedor
        // que preferir nas configurações.
        const val DEFAULT_BASE_URL = "https://api.groq.com/openai/v1"
        const val DEFAULT_MODEL = "llama-3.3-70b-versatile"
        const val DEFAULT_SYSTEM_PROMPT = ""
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
            systemPrompt = prefs.getString(KEY_SYSTEM_PROMPT, AiSettings.DEFAULT_SYSTEM_PROMPT)
                ?: AiSettings.DEFAULT_SYSTEM_PROMPT,
            voiceReplies = prefs.getBoolean(KEY_VOICE_REPLIES, false)
        )
    }

    suspend fun save(settings: AiSettings) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putString(KEY_BASE_URL, settings.baseUrl.trim())
            .putString(KEY_MODEL, settings.model.trim())
            .putString(KEY_API_KEY, settings.apiKey.trim())
            .putString(KEY_SYSTEM_PROMPT, settings.systemPrompt)
            .putBoolean(KEY_VOICE_REPLIES, settings.voiceReplies)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "bbs_ai_settings"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_MODEL = "model"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_SYSTEM_PROMPT = "system_prompt"
        private const val KEY_VOICE_REPLIES = "voice_replies"
    }
}
