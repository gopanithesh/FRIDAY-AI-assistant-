package com.personal.assistant.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VoiceTextToSpeech @Inject constructor(
    @ApplicationContext private val context: Context,
    private val audioManager: VoiceAudioManager
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var currentUtteranceId: String? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking

    private val _speechRate = MutableStateFlow(1.0f)
    val speechRate: StateFlow<Float> = _speechRate

    private val _pitch = MutableStateFlow(1.0f)
    val pitch: StateFlow<Float> = _pitch

    private val _autoSpeak = MutableStateFlow(true)
    val autoSpeak: StateFlow<Boolean> = _autoSpeak

    var onSpeechCompleted: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context, this)
        audioManager.onFocusLost = { stop() }
        audioManager.onBecomingNoisy = { stop() }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.getDefault()
            tts?.setSpeechRate(_speechRate.value)
            tts?.setPitch(_pitch.value)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == currentUtteranceId) {
                        _isSpeaking.value = false
                        audioManager.abandonAudioFocus()
                        onSpeechCompleted?.invoke()
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == currentUtteranceId) {
                        _isSpeaking.value = false
                        audioManager.abandonAudioFocus()
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    if (utteranceId == currentUtteranceId) {
                        _isSpeaking.value = false
                        audioManager.abandonAudioFocus()
                    }
                }
            })
            isInitialized = true
        }
    }

    fun setSpeechRate(rate: Float) {
        _speechRate.value = rate
        if (isInitialized) {
            tts?.setSpeechRate(rate)
        }
    }

    fun setPitch(pitchValue: Float) {
        _pitch.value = pitchValue
        if (isInitialized) {
            tts?.setPitch(pitchValue)
        }
    }

    fun setAutoSpeak(enabled: Boolean) {
        _autoSpeak.value = enabled
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (!isInitialized || text.isBlank()) return

        // Instant barge-in: flush existing speech and request audio focus
        stop()

        if (!audioManager.requestAudioFocus()) return

        val utteranceId = "utt_${UUID.randomUUID()}"
        currentUtteranceId = utteranceId
        onSpeechCompleted = onDone

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }

        _isSpeaking.value = true
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun stop() {
        currentUtteranceId = null
        if (isInitialized) {
            tts?.stop()
        }
        _isSpeaking.value = false
        audioManager.abandonAudioFocus()
    }

    fun shutdown() {
        stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}
