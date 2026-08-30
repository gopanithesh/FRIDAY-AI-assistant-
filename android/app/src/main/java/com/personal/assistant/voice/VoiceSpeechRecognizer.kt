package com.personal.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

sealed class SpeechState {
    object Idle : SpeechState()
    object Listening : SpeechState()
    data class Transcribing(val partialText: String) : SpeechState()
    data class Success(val text: String) : SpeechState()
    data class Error(val message: String) : SpeechState()
}

@Singleton
class VoiceSpeechRecognizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioManager: VoiceAudioManager,
    private val textToSpeech: VoiceTextToSpeech
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null

    private val _speechState = MutableStateFlow<SpeechState>(SpeechState.Idle)
    val speechState: StateFlow<SpeechState> = _speechState

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel

    fun isSpeechRecognitionAvailable(): Boolean {
        return SpeechRecognizer.isRecognitionAvailable(context)
    }

    fun startListening() {
        mainHandler.post {
            startListeningInternal()
        }
    }

    private fun startListeningInternal() {
        if (!isSpeechRecognitionAvailable()) {
            _speechState.value = SpeechState.Error("Speech recognition is not available on this device.")
            return
        }

        // Explicit barge-in: cancel TTS immediately so mic doesn't record speaker audio
        textToSpeech.stop()

        // Request audio focus before starting microphone
        audioManager.requestAudioFocus()

        stopListening() // Clean up existing listener if active

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _speechState.value = SpeechState.Listening
                    _rmsLevel.value = 0f
                }

                override fun onBeginningOfSpeech() {
                    _speechState.value = SpeechState.Listening
                }

                override fun onRmsChanged(rmsdB: Float) {
                    // Normalize RMS dB (typical range -2dB to 10dB or 0 to 10) to 0.0f..1.0f
                    val normalized = when {
                        rmsdB < 0f -> 0f
                        rmsdB > 10f -> 1f
                        else -> rmsdB / 10f
                    }
                    _rmsLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    _rmsLevel.value = 0f
                    if (_speechState.value is SpeechState.Listening) {
                        _speechState.value = SpeechState.Transcribing("")
                    }
                }

                override fun onError(error: Int) {
                    _rmsLevel.value = 0f
                    audioManager.abandonAudioFocus()
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                        SpeechRecognizer.ERROR_CLIENT -> "Client side error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permissions needed for microphone"
                        SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition"
                        SpeechRecognizer.ERROR_NO_MATCH -> "No speech match found"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input"
                        else -> "Speech recognition error ($error)"
                    }
                    _speechState.value = SpeechState.Error(message)
                }

                override fun onResults(results: Bundle?) {
                    _rmsLevel.value = 0f
                    audioManager.abandonAudioFocus()
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull() ?: ""
                    if (text.isNotBlank()) {
                        _speechState.value = SpeechState.Success(text)
                    } else {
                        _speechState.value = SpeechState.Error("No speech captured")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull() ?: ""
                    if (partial.isNotBlank()) {
                        _speechState.value = SpeechState.Transcribing(partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            audioManager.abandonAudioFocus()
            _speechState.value = SpeechState.Error("Failed to start microphone: ${e.localizedMessage}")
        }
    }

    fun stopListening() {
        mainHandler.post {
            _rmsLevel.value = 0f
            audioManager.abandonAudioFocus()
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.destroy()
            } catch (_: Exception) {}
            speechRecognizer = null
            if (_speechState.value is SpeechState.Listening || _speechState.value is SpeechState.Transcribing) {
                _speechState.value = SpeechState.Idle
            }
        }
    }

    fun resetState() {
        _rmsLevel.value = 0f
        _speechState.value = SpeechState.Idle
    }
}
