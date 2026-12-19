package com.example.engines

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.PreferredLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val VOICE_TAG = "JarvisVoiceEngine"

data class VoiceStatus(
    val isRecognizerAvailable: Boolean = false,
    val isListening: Boolean = false,
    val isWakeWordListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isTtsReady: Boolean = false,
    val amplitude: Float = 0f,
    val partialTranscript: String = "",
    val lastError: String? = null
)

class VoiceEngine(
    private val context: Context,
    private val onCommandRecognized: (transcript: String, fromWakeWord: Boolean) -> Unit
) {
    private val appContext = context.applicationContext
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var activeLanguage: PreferredLanguage = PreferredLanguage.AUTO
    private var activeSpeechRate: Float = 1.0f
    private var wakeWordModeActive: Boolean = false
    private var continuousWakeWordRequested: Boolean = false
    private var isStoppedByEmergency: Boolean = false

    private val _status = MutableStateFlow(
        VoiceStatus(isRecognizerAvailable = SpeechRecognizer.isRecognitionAvailable(appContext))
    )
    val status: StateFlow<VoiceStatus> = _status.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appContext) { initStatus ->
                val ready = initStatus == TextToSpeech.SUCCESS
                if (ready) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _status.value = _status.value.copy(isSpeaking = true, amplitude = 0.6f)
                        }

                        override fun onDone(utteranceId: String?) {
                            _status.value = _status.value.copy(isSpeaking = false, amplitude = 0f)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _status.value = _status.value.copy(isSpeaking = false, amplitude = 0f)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _status.value = _status.value.copy(isSpeaking = false, amplitude = 0f)
                        }
                    })
                    applyTtsLanguage(activeLanguage)
                }
                _status.value = _status.value.copy(isTtsReady = ready)
            }
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "TTS initialization failed", e)
            _status.value = _status.value.copy(isTtsReady = false, lastError = "Text-to-speech unavailable on this device.")
        }
    }

    fun updateVoicePreferences(language: PreferredLanguage, speechRate: Double) {
        activeLanguage = language
        activeSpeechRate = speechRate.toFloat().coerceIn(0.5f, 2.0f)
        if (_status.value.isTtsReady) {
            applyTtsLanguage(language)
        }
    }

    private fun applyTtsLanguage(language: PreferredLanguage) {
        val locale = when (language) {
            PreferredLanguage.HI -> Locale.forLanguageTag("hi-IN")
            PreferredLanguage.UR -> Locale.forLanguageTag("ur-PK")
            PreferredLanguage.EN, PreferredLanguage.AUTO -> Locale.US
        }
        try {
            tts?.setSpeechRate(activeSpeechRate)
            val result = tts?.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts?.setLanguage(Locale.US)
            }
        } catch (e: Exception) {
            Log.w(VOICE_TAG, "Unable to set TTS locale $locale", e)
        }
    }

    fun startSingleCommandListening() {
        isStoppedByEmergency = false
        wakeWordModeActive = false
        stopSpeaking()
        startRecognizerInternal(forWakeWord = false)
    }

    fun setWakeWordMonitoring(enabled: Boolean) {
        continuousWakeWordRequested = enabled
        isStoppedByEmergency = false
        if (enabled) {
            wakeWordModeActive = true
            if (!_status.value.isListening && !_status.value.isSpeaking) {
                startRecognizerInternal(forWakeWord = true)
            }
        } else {
            wakeWordModeActive = false
            stopListening()
        }
    }

    private fun startRecognizerInternal(forWakeWord: Boolean) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _status.value = _status.value.copy(
                isRecognizerAvailable = false,
                isListening = false,
                isWakeWordListening = false,
                lastError = "Speech recognition service is not installed on this device."
            )
            return
        }

        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(createListener())
                }
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguage.localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }

            _status.value = _status.value.copy(
                isListening = true,
                isWakeWordListening = forWakeWord,
                partialTranscript = "",
                lastError = null
            )
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "Failed to start speech recognizer", e)
            _status.value = _status.value.copy(
                isListening = false,
                isWakeWordListening = false,
                lastError = e.localizedMessage ?: "Microphone could not start."
            )
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _status.value = _status.value.copy(isListening = true, lastError = null)
        }

        override fun onBeginningOfSpeech() {
            _status.value = _status.value.copy(amplitude = 0.25f)
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize typical SpeechRecognizer rmsdB (-2..10) to 0..1
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            _status.value = _status.value.copy(amplitude = normalized)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _status.value = _status.value.copy(amplitude = 0f)
        }

        override fun onError(error: Int) {
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_CLIENT -> null
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NO_MATCH -> if (wakeWordModeActive) null else "Didn't catch that. Tap mic to try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (wakeWordModeActive) null else "No speech detected."
                else -> "Speech recognition error ($error)."
            }
            _status.value = _status.value.copy(
                isListening = false,
                amplitude = 0f,
                lastError = message,
                isWakeWordListening = wakeWordModeActive && continuousWakeWordRequested && !isStoppedByEmergency
            )
            if (wakeWordModeActive && continuousWakeWordRequested && !isStoppedByEmergency &&
                error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
            ) {
                startRecognizerInternal(forWakeWord = true)
            }
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull().orEmpty().trim()
            _status.value = _status.value.copy(
                isListening = false,
                amplitude = 0f,
                partialTranscript = ""
            )

            if (text.isNotBlank()) {
                val lower = text.lowercase(Locale.ROOT)
                if (wakeWordModeActive) {
                    val wakePhrases = listOf("hey jarvis", "hi jarvis", "ok jarvis", "jarvis")
                    val matchedPhrase = wakePhrases.firstOrNull { it in lower }
                    if (matchedPhrase != null) {
                        val stripped = text.substringAfter(matchedPhrase, missingDelimiterValue = "")
                            .replace(Regex("^[ ,.:!]+"), "")
                            .trim()
                        val command = stripped.ifBlank { text }
                        onCommandRecognized(command, true)
                    } else if (continuousWakeWordRequested && !isStoppedByEmergency) {
                        startRecognizerInternal(forWakeWord = true)
                    }
                } else {
                    onCommandRecognized(text, false)
                }
            } else if (wakeWordModeActive && continuousWakeWordRequested && !isStoppedByEmergency) {
                startRecognizerInternal(forWakeWord = true)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            _status.value = _status.value.copy(partialTranscript = partial)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun speak(text: String, languageOverride: PreferredLanguage? = null) {
        if (text.isBlank() || !_status.value.isTtsReady) return
        val cleanText = text
            .replace(Regex("```[\\s\\S]*?```"), "Code block provided on screen.")
            .replace(Regex("[*_`#>]"), "")
            .take(1800)
        if (cleanText.isBlank()) return
        try {
            applyTtsLanguage(languageOverride ?: activeLanguage)
            tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
            _status.value = _status.value.copy(isSpeaking = true)
        } catch (e: Exception) {
            Log.e(VOICE_TAG, "TTS speak failed", e)
            _status.value = _status.value.copy(isSpeaking = false, lastError = "Could not speak response.")
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _status.value = _status.value.copy(isSpeaking = false, amplitude = 0f)
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        _status.value = _status.value.copy(
            isListening = false,
            isWakeWordListening = false,
            amplitude = 0f,
            partialTranscript = ""
        )
    }

    fun emergencyStop() {
        isStoppedByEmergency = true
        continuousWakeWordRequested = false
        wakeWordModeActive = false
        stopSpeaking()
        stopListening()
    }

    fun clearError() {
        _status.value = _status.value.copy(lastError = null)
    }

    fun release() {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {
        }
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
        } catch (_: Exception) {
        }
    }
}
