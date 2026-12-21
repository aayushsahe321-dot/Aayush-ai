package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.UUID

data class VoiceUiState(
    val isSpeechAvailable: Boolean = false,
    val isTtsReady: Boolean = false,
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val speakingId: String? = null,
    val partialTranscript: String = "",
    val rmsDb: Float = 0f,
    val errorMessage: String? = null,
)

class VoiceManager(
    context: Context,
    private val onFinalTranscript: (String) -> Unit,
) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(
        VoiceUiState(
            isSpeechAvailable = SpeechRecognizer.isRecognitionAvailable(appContext),
        ),
    )
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = TextToSpeech(appContext, this)
    private var speechRate: Float = 1.0f

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            textToSpeech?.language = Locale.getDefault()
            textToSpeech?.setSpeechRate(speechRate)
            textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    mainHandler.post {
                        _state.update {
                            it.copy(isSpeaking = true, speakingId = utteranceId)
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    mainHandler.post {
                        _state.update {
                            it.copy(isSpeaking = false, speakingId = null)
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    mainHandler.post {
                        _state.update {
                            it.copy(isSpeaking = false, speakingId = null)
                        }
                    }
                }
            })
            _state.update { it.copy(isTtsReady = true) }
        } else {
            _state.update { it.copy(isTtsReady = false) }
        }
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.6f, 1.6f)
        textToSpeech?.setSpeechRate(speechRate)
    }

    fun startListening() {
        mainHandler.post {
            stopSpeaking()
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _state.update {
                    it.copy(
                        isSpeechAvailable = false,
                        isListening = false,
                        errorMessage = "Speech recognition isn't available on this device.",
                    )
                }
                return@post
            }
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                    setRecognitionListener(createRecognitionListener())
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _state.update {
                it.copy(
                    isListening = true,
                    partialTranscript = "",
                    rmsDb = 0f,
                    errorMessage = null,
                )
            }
            runCatching {
                speechRecognizer?.startListening(intent)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isListening = false,
                        errorMessage = err.localizedMessage ?: "Couldn't start listening.",
                    )
                }
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { speechRecognizer?.stopListening() }
            _state.update { it.copy(isListening = false, rmsDb = 0f) }
        }
    }

    fun speak(
        text: String,
        utteranceId: String = UUID.randomUUID().toString(),
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        mainHandler.post {
            if (!_state.value.isTtsReady) {
                return@post
            }
            textToSpeech?.setSpeechRate(speechRate)
            textToSpeech?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            _state.update { it.copy(isSpeaking = true, speakingId = utteranceId) }
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { textToSpeech?.stop() }
            _state.update { it.copy(isSpeaking = false, speakingId = null) }
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        mainHandler.post {
            runCatching {
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            }
            speechRecognizer = null
            runCatching {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            }
            textToSpeech = null
        }
    }

    private fun createRecognitionListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.update { it.copy(isListening = true, errorMessage = null) }
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            _state.update { it.copy(rmsDb = rmsdB.coerceAtLeast(0f)) }
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.update { it.copy(isListening = false, rmsDb = 0f) }
        }

        override fun onError(error: Int) {
            val friendly = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording issue. Please retry."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the orb to try again."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap the orb to speak."
                else -> "Speech recognition paused. Please try again."
            }
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    errorMessage = friendly,
                )
            }
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            _state.update {
                it.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = best,
                )
            }
            if (best.isNotEmpty()) {
                onFinalTranscript(best)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
                _state.update { it.copy(partialTranscript = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
