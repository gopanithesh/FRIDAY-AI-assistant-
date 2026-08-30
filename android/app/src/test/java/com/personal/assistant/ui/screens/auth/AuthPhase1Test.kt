package com.personal.assistant.ui.screens.auth

import org.junit.Assert.*
import org.junit.Test

class AuthPhase1Test {

    @Test
    fun testAuthUiStateTransitions() {
        val idle: AuthUiState = AuthUiState.Idle
        val sending: AuthUiState = AuthUiState.SendingOtp
        val otpSent: AuthUiState = AuthUiState.OtpSent(
            phoneNumber = "+1234567890",
            canResendAfterMs = 1787673600000L
        )
        val verifying: AuthUiState = AuthUiState.VerifyingOtp
        val google: AuthUiState = AuthUiState.AuthenticatingGoogle
        val success: AuthUiState = AuthUiState.Success
        val error: AuthUiState = AuthUiState.Error("Invalid OTP")

        assertTrue(idle is AuthUiState.Idle)
        assertTrue(sending is AuthUiState.SendingOtp)
        assertTrue(otpSent is AuthUiState.OtpSent)
        assertTrue(verifying is AuthUiState.VerifyingOtp)
        assertTrue(google is AuthUiState.AuthenticatingGoogle)
        assertTrue(success is AuthUiState.Success)
        assertTrue(error is AuthUiState.Error)

        assertEquals("+1234567890", (otpSent as AuthUiState.OtpSent).phoneNumber)
        assertEquals("Invalid OTP", (error as AuthUiState.Error).message)
    }

    @Test
    fun testOtpCodeValidationRules() {
        fun isValidOtp(code: String): Boolean {
            return code.length == 6 && code.all { it.isDigit() }
        }

        assertTrue(isValidOtp("123456"))
        assertTrue(isValidOtp("000000"))
        assertTrue(isValidOtp("999999"))

        assertFalse(isValidOtp("12345"))     // 5 digits
        assertFalse(isValidOtp("1234567"))   // 7 digits
        assertFalse(isValidOtp("12345a"))   // contains char
        assertFalse(isValidOtp("      "))   // spaces
        assertFalse(isValidOtp(""))         // empty
    }

    @Test
    fun testPhoneNumberCleanAndValidation() {
        fun cleanPhoneNumber(raw: String): String {
            return raw.replace(Regex("[\\s\\-\\(\\)]"), "")
        }

        assertEquals("+1234567890", cleanPhoneNumber("+1 (234) 567-890"))
        assertEquals("+919876543210", cleanPhoneNumber("+91 98765-43210"))
    }
}
