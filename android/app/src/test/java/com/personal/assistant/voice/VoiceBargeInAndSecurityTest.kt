package com.personal.assistant.voice

import com.personal.assistant.action.call.PhoneCallManagerImpl
import org.junit.Assert.*
import org.junit.Test

class VoiceBargeInAndSecurityTest {

    @Test
    fun testSpeechStateTransitions() {
        val idle = SpeechState.Idle
        val listening = SpeechState.Listening
        val transcribing = SpeechState.Transcribing("call mom")
        val success = SpeechState.Success("call mom")
        val error = SpeechState.Error("No match")

        assertTrue(idle is SpeechState.Idle)
        assertTrue(listening is SpeechState.Listening)
        assertTrue(transcribing is SpeechState.Transcribing)
        assertTrue(success is SpeechState.Success)
        assertTrue(error is SpeechState.Error)

        assertEquals("call mom", (transcribing as SpeechState.Transcribing).partialText)
        assertEquals("call mom", (success as SpeechState.Success).text)
        assertEquals("No match", (error as SpeechState.Error).message)
    }

    @Test
    fun testPhoneNumberMaskingForPrivacy() {
        fun maskPhoneNumber(phoneNumber: String): String {
            val clean = phoneNumber.trim().replace(" ", "").replace("-", "")
            if (clean.isBlank()) return "****"
            if (clean.length <= 4) return "***${clean.last()}"
            val last4 = clean.takeLast(4)
            return "****$last4"
        }

        assertEquals("****3467", maskPhoneNumber("+1 555-123-3467"))
        assertEquals("****9876", maskPhoneNumber("+91 9876549876"))
        assertEquals("***4", maskPhoneNumber("1234"))
        assertEquals("****", maskPhoneNumber(""))
    }
}
