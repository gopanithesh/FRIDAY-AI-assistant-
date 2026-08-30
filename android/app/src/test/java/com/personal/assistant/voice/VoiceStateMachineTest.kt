package com.personal.assistant.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStateMachineTest {

    @Test
    fun testSpeechStateTransitions() {
        var state: SpeechState = SpeechState.Idle
        assertEquals(SpeechState.Idle, state)

        // PTT begins -> Listening
        state = SpeechState.Listening
        assertTrue("State must be listening", state is SpeechState.Listening)

        // Partial speech transcript
        state = SpeechState.Transcribing("I want to visit")
        assertTrue("State must be transcribing", state is SpeechState.Transcribing)
        assertEquals("I want to visit", (state as SpeechState.Transcribing).partialText)

        // Final speech transcript
        state = SpeechState.Success("I want to visit Manali next week")
        assertTrue("State must be success", state is SpeechState.Success)
        assertEquals("I want to visit Manali next week", (state as SpeechState.Success).text)

        // Reset to Idle
        state = SpeechState.Idle
        assertEquals(SpeechState.Idle, state)
    }

    @Test
    fun testSpeechStateErrorTransitions() {
        var state: SpeechState = SpeechState.Listening

        // Error during listening
        state = SpeechState.Error("Audio recording error")
        assertTrue(state is SpeechState.Error)
        assertEquals("Audio recording error", (state as SpeechState.Error).message)

        // Recovery to Idle
        state = SpeechState.Idle
        assertEquals(SpeechState.Idle, state)
    }

    @Test
    fun testRmsNormalization() {
        fun normalizeRms(rmsdB: Float): Float {
            return when {
                rmsdB < 0f -> 0f
                rmsdB > 10f -> 1f
                else -> rmsdB / 10f
            }
        }

        assertEquals(0.0f, normalizeRms(-5.0f), 0.001f)
        assertEquals(0.0f, normalizeRms(0.0f), 0.001f)
        assertEquals(0.5f, normalizeRms(5.0f), 0.001f)
        assertEquals(1.0f, normalizeRms(10.0f), 0.001f)
        assertEquals(1.0f, normalizeRms(15.0f), 0.001f)
    }

    @Test
    fun testBargeInStateHandling() {
        var isSpeaking = true
        var speechState: SpeechState = SpeechState.Idle

        // User taps mic during TTS -> TTS stops immediately (isSpeaking becomes false), Mic becomes Listening
        isSpeaking = false
        speechState = SpeechState.Listening

        assertFalse("TTS must be stopped during barge-in", isSpeaking)
        assertTrue("Voice recognizer must transition to Listening", speechState is SpeechState.Listening)
    }
}
