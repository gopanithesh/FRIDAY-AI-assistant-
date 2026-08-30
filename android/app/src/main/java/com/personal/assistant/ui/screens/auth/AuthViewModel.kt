package com.personal.assistant.ui.screens.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.personal.assistant.data.repository.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * State machine for Phase 1 Authentication.
 *
 * States are mutually exclusive and fully describe each phase of auth.
 */
sealed class AuthUiState {
    object Idle : AuthUiState()
    object SendingOtp : AuthUiState()
    data class OtpSent(val phoneNumber: String, val canResendAfterMs: Long) : AuthUiState()
    object VerifyingOtp : AuthUiState()
    object AuthenticatingGoogle : AuthUiState()
    object Success : AuthUiState()
    data class Error(val message: String) : AuthUiState()
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    val isAuthenticated: Boolean
        get() = authRepository.isAuthenticated()

    // ── Mobile OTP Authentication ───────────────────────────────────────────────

    fun requestOtp(phoneNumber: String) {
        if (activeJob?.isActive == true) return
        val cleaned = phoneNumber.trim()
        if (cleaned.isBlank()) {
            _uiState.value = AuthUiState.Error("Please enter your mobile phone number.")
            return
        }
        _uiState.value = AuthUiState.SendingOtp
        activeJob = viewModelScope.launch {
            val result = authRepository.requestOtp(cleaned)
            _uiState.value = result.fold(
                onSuccess = {
                    AuthUiState.OtpSent(
                        phoneNumber = cleaned,
                        canResendAfterMs = System.currentTimeMillis() + 60_000L
                    )
                },
                onFailure = { AuthUiState.Error(it.message ?: "Failed to send verification code. Try again.") }
            )
        }
    }

    fun verifyOtp(phoneNumber: String, code: String) {
        if (activeJob?.isActive == true) return
        if (code.length != 6 || !code.all { it.isDigit() }) {
            _uiState.value = AuthUiState.Error("Please enter the complete 6-digit code.")
            return
        }
        _uiState.value = AuthUiState.VerifyingOtp
        activeJob = viewModelScope.launch {
            val result = authRepository.verifyOtp(phoneNumber, code)
            _uiState.value = result.fold(
                onSuccess = { AuthUiState.Success },
                onFailure = { AuthUiState.Error(it.message ?: "Verification failed. Please check the code.") }
            )
        }
    }

    // ── Google Authentication ───────────────────────────────────────────────────

    fun loginWithGoogle(idToken: String) {
        if (activeJob?.isActive == true) return
        _uiState.value = AuthUiState.AuthenticatingGoogle
        activeJob = viewModelScope.launch {
            val result = authRepository.loginWithGoogle(idToken)
            _uiState.value = result.fold(
                onSuccess = { AuthUiState.Success },
                onFailure = { AuthUiState.Error(it.message ?: "Google authentication failed.") }
            )
        }
    }

    fun onGoogleSignInStarted() {
        _uiState.value = AuthUiState.AuthenticatingGoogle
    }

    // ── Email / Password Auth (Fallback) ────────────────────────────────────────

    fun login(email: String, password: String) {
        if (activeJob?.isActive == true) return
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = AuthUiState.Error("Email and password are required.")
            return
        }
        _uiState.value = AuthUiState.SendingOtp
        activeJob = viewModelScope.launch {
            val result = authRepository.login(email.trim(), password)
            _uiState.value = result.fold(
                onSuccess = { AuthUiState.Success },
                onFailure = { AuthUiState.Error(it.message ?: "Login failed.") }
            )
        }
    }

    fun register(email: String, password: String, confirmPassword: String) {
        if (activeJob?.isActive == true) return
        if (email.isBlank() || password.isBlank()) {
            _uiState.value = AuthUiState.Error("All fields are required.")
            return
        }
        if (password != confirmPassword) {
            _uiState.value = AuthUiState.Error("Passwords do not match.")
            return
        }
        if (password.length < 8) {
            _uiState.value = AuthUiState.Error("Password must be at least 8 characters.")
            return
        }
        _uiState.value = AuthUiState.SendingOtp
        activeJob = viewModelScope.launch {
            val result = authRepository.register(email.trim(), password)
            _uiState.value = result.fold(
                onSuccess = { AuthUiState.Success },
                onFailure = { AuthUiState.Error(it.message ?: "Registration failed.") }
            )
        }
    }

    // ── Session Controls ────────────────────────────────────────────────────────

    fun logout() {
        activeJob?.cancel()
        authRepository.clearTokens()
        _uiState.value = AuthUiState.Idle
    }

    fun clearError() {
        if (_uiState.value is AuthUiState.Error) {
            _uiState.value = AuthUiState.Idle
        }
    }

    fun resetToIdle() {
        activeJob?.cancel()
        _uiState.value = AuthUiState.Idle
    }
}
