package com.bbs.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Voz da BBS IA em português brasileiro:
 * - entrada: reconhecimento de fala do Android (SpeechRecognizer);
 * - saída: leitura em voz alta (TextToSpeech).
 *
 * O microfone só é usado quando o Bruno toca no botão de voz e concede
 * a permissão. Nada é gravado nem enviado pela BBS IA: quem processa a
 * fala é o serviço de reconhecimento do próprio Android.
 */
class VoiceManager(context: Context) {

    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    val isRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    /**
     * Começa a ouvir. Deve ser chamado na thread principal.
     * [onResult] recebe o texto reconhecido; [onError] uma mensagem em pt-BR.
     */
    fun startListening(
        onListening: () -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!isRecognitionAvailable) {
            onError("O reconhecimento de voz não está disponível neste aparelho.")
            return
        }
        stopListening()
        val speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
        recognizer = speechRecognizer
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = onListening()
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onResults(results: Bundle?) {
                val matches = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isBlank()) {
                    onError("Não entendi o que foi falado. Tente de novo, perto do microfone.")
                } else {
                    onResult(text)
                }
                releaseRecognizer()
            }

            override fun onError(error: Int) {
                onError(recognitionErrorMessage(error))
                releaseRecognizer()
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Fale sua ordem para a BBS IA")
        }
        try {
            speechRecognizer.startListening(intent)
        } catch (e: Exception) {
            onError("Não consegui iniciar o microfone: ${e.message ?: "erro inesperado"}")
            releaseRecognizer()
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
        } catch (e: Exception) {
            // Ignora: o reconhecedor pode já ter encerrado.
        }
        releaseRecognizer()
    }

    private fun releaseRecognizer() {
        try {
            recognizer?.destroy()
        } catch (e: Exception) {
            // Ignora.
        }
        recognizer = null
    }

    private fun recognitionErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH ->
            "Não entendi o que foi falado. Tente de novo."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
            "Não ouvi nada. Toque no microfone e fale em seguida."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            "Sem permissão do microfone. Autorize na tela Permissões."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "O reconhecimento de voz precisa de internet neste aparelho."
        SpeechRecognizer.ERROR_AUDIO ->
            "Problema com o microfone do aparelho."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
            "O microfone está ocupado. Aguarde um instante e tente de novo."
        else -> "Falha no reconhecimento de voz (código $error)."
    }

    /** Lê um texto em voz alta (pt-BR). Inicializa o TTS na primeira vez. */
    fun speak(text: String) {
        val clean = cleanForSpeech(text)
        if (clean.isBlank()) return
        val engine = tts
        if (engine != null && ttsReady) {
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "bbs_ia_reply")
            return
        }
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("pt", "BR")
                ttsReady = true
                tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "bbs_ia_reply")
            }
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (e: Exception) {
            // Ignora.
        }
    }

    /** Remove marcações que soam mal na leitura em voz alta. */
    private fun cleanForSpeech(text: String): String {
        return text
            .replace(Regex("https?://\\S+"), "link")
            .replace(Regex("[#*_`>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1200)
    }
}
