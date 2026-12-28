package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.ui.theme.containsRtlScript
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceManager"

sealed interface VoiceListenState {
    data object Idle : VoiceListenState
    data class Listening(val partialText: String = "", val rmsDb: Float = 0f) : VoiceListenState
    data class Error(val message: String) : VoiceListenState
}

class VoiceManager(private val context: Context) {

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _listenState = MutableStateFlow<VoiceListenState>(VoiceListenState.Idle)
    val listenState: StateFlow<VoiceListenState> = _listenState.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsInitialized = false

    private var speechRecognizer: SpeechRecognizer? = null

    init {
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsInitialized = status == TextToSpeech.SUCCESS
            if (!ttsInitialized) {
                Log.w(TAG, "TextToSpeech initialization failed with status $status")
            } else {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        _speakingMessageId.value = null
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _speakingMessageId.value = null
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _speakingMessageId.value = null
                    }
                })
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    fun speak(messageId: String, rawText: String, preferredLocaleTag: String) {
        if (!ttsInitialized) {
            Log.w(TAG, "TTS not ready yet")
            return
        }
        val cleaned = cleanMarkdownForSpeech(rawText)
        if (cleaned.isBlank()) return

        val locale = if (containsRtlScript(cleaned)) {
            val ckbLocale = Locale.forLanguageTag("ckb-IQ")
            val arLocale = Locale.forLanguageTag("ar")
            when {
                isLocaleSupported(ckbLocale) -> ckbLocale
                isLocaleSupported(arLocale) -> arLocale
                else -> Locale.forLanguageTag(preferredLocaleTag)
            }
        } else {
            resolveLatinLocale(preferredLocaleTag)
        }

        tts?.language = locale
        _speakingMessageId.value = messageId
        tts?.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun stopSpeaking() {
        tts?.stop()
        _speakingMessageId.value = null
    }

    private fun resolveLatinLocale(preferredLocaleTag: String): Locale {
        val preferred = Locale.forLanguageTag(preferredLocaleTag)
        if (isLocaleSupported(preferred)) return preferred

        val tagLower = preferredLocaleTag.lowercase()
        if (tagLower.startsWith("kmr") || tagLower.startsWith("ku")) {
            val candidates = listOf("kmr-IQ", "kmr", "ku-TR", "ku-IQ", "ku", "tr-TR")
            for (tag in candidates) {
                val candidate = Locale.forLanguageTag(tag)
                if (isLocaleSupported(candidate)) return candidate
            }
        }
        return Locale.US
    }

    private fun isLocaleSupported(locale: Locale): Boolean {
        val result = tts?.isLanguageAvailable(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        return result >= TextToSpeech.LANG_AVAILABLE
    }

    fun startListening(
        localeTag: String,
        onFinalTranscript: (String) -> Unit,
    ) {
        if (!isSpeechRecognitionAvailable()) {
            _listenState.value = VoiceListenState.Error("Speech recognition service unavailable on this device.")
            return
        }
        stopSpeaking()
        destroyRecognizer()

        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        speechRecognizer = recognizer
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _listenState.value = VoiceListenState.Listening()
            }

            override fun onBeginningOfSpeech() {}

            override fun onRmsChanged(rmsdB: Float) {
                val current = _listenState.value
                if (current is VoiceListenState.Listening) {
                    _listenState.value = current.copy(rmsDb = rmsdB)
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                val message = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech detected. Please try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                    else -> "Voice recognition failed ($error)"
                }
                Log.w(TAG, "SpeechRecognizer error: $message")
                _listenState.value = VoiceListenState.Error(message)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val transcript = matches?.firstOrNull().orEmpty().trim()
                _listenState.value = VoiceListenState.Idle
                if (transcript.isNotEmpty()) {
                    onFinalTranscript(transcript)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val partial = matches?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) {
                    val current = _listenState.value
                    _listenState.value = VoiceListenState.Listening(
                        partialText = partial,
                        rmsDb = (current as? VoiceListenState.Listening)?.rmsDb ?: 0f,
                    )
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        _listenState.value = VoiceListenState.Listening()
        recognizer.startListening(intent)
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
    }

    fun cancelListening() {
        destroyRecognizer()
        _listenState.value = VoiceListenState.Idle
    }

    fun clearListenError() {
        if (_listenState.value is VoiceListenState.Error) {
            _listenState.value = VoiceListenState.Idle
        }
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    fun release() {
        destroyRecognizer()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun cleanMarkdownForSpeech(raw: String): String =
        raw.replace(Regex("```[\\s\\S]*?```"), " code block ")
            .replace(Regex("[#*_`~>]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
