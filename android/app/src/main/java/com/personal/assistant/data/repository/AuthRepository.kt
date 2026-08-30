package com.personal.assistant.data.repository

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.personal.assistant.data.remote.ApiService
import com.personal.assistant.data.remote.GoogleAuthBody
import com.personal.assistant.data.remote.LoginRequest
import com.personal.assistant.data.remote.OtpRequestBody
import com.personal.assistant.data.remote.OtpVerifyRequest
import com.personal.assistant.data.remote.RefreshTokenRequest
import com.personal.assistant.data.remote.RegisterRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AuthRepository"
private const val PREFS_NAME = "auth_encrypted_prefs"
private const val KEY_ACCESS_TOKEN = "access_token"
private const val KEY_REFRESH_TOKEN = "refresh_token"

@Singleton
class AuthRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val apiService: ApiService
) {
    private val encryptedPrefs by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialise EncryptedSharedPreferences — clearing auth", e)
            context.deleteSharedPreferences(PREFS_NAME)
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
    }

    private val _tokenFlow = MutableStateFlow<String?>(getAccessToken())
    val tokenFlow: StateFlow<String?> = _tokenFlow

    fun getAccessToken(): String? = try {
        encryptedPrefs.getString(KEY_ACCESS_TOKEN, null)
    } catch (e: Exception) {
        Log.e(TAG, "Error reading access token", e)
        null
    }

    fun getRefreshToken(): String? = try {
        encryptedPrefs.getString(KEY_REFRESH_TOKEN, null)
    } catch (e: Exception) {
        Log.e(TAG, "Error reading refresh token", e)
        null
    }

    fun isAuthenticated(): Boolean = getAccessToken() != null

    private fun saveTokens(accessToken: String, refreshToken: String) {
        encryptedPrefs.edit()
            .putString(KEY_ACCESS_TOKEN, accessToken)
            .putString(KEY_REFRESH_TOKEN, refreshToken)
            .apply()
        _tokenFlow.value = accessToken
    }

    fun clearTokens() {
        encryptedPrefs.edit().clear().apply()
        _tokenFlow.value = null
    }

    // ── Mobile OTP Authentication ───────────────────────────────────────────────

    /**
     * Requests an OTP verification code for the phone number.
     * The OTP code is delivered out-of-band and never returned in the response.
     */
    suspend fun requestOtp(phoneNumber: String): Result<String> {
        return try {
            val response = apiService.requestOtp(OtpRequestBody(phone_number = phoneNumber))
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!.message)
            } else {
                val msg = response.errorBody()?.string() ?: response.message()
                Result.failure(Exception(friendlyError(msg, response.code())))
            }
        } catch (e: Exception) {
            Log.e(TAG, "OTP request network error", e)
            Result.failure(networkError(e))
        }
    }

    /**
     * Verifies the OTP code entered by the user.
     * Tokens are securely persisted in EncryptedSharedPreferences on success.
     */
    suspend fun verifyOtp(phoneNumber: String, code: String): Result<Unit> {
        return try {
            val response = apiService.verifyOtp(OtpVerifyRequest(phone_number = phoneNumber, code = code))
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                saveTokens(body.access_token, body.refresh_token)
                Result.success(Unit)
            } else {
                val msg = response.errorBody()?.string() ?: response.message()
                Result.failure(Exception(friendlyError(msg, response.code())))
            }
        } catch (e: Exception) {
            Log.e(TAG, "OTP verify network error", e)
            Result.failure(networkError(e))
        }
    }

    // ── Google Authentication ───────────────────────────────────────────────────

    /**
     * Authenticates using a Google ID token from the Credential Manager.
     */
    suspend fun loginWithGoogle(idToken: String): Result<Unit> {
        return try {
            val response = apiService.googleAuth(GoogleAuthBody(id_token = idToken))
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                saveTokens(body.access_token, body.refresh_token)
                Result.success(Unit)
            } else {
                val msg = response.errorBody()?.string() ?: response.message()
                Result.failure(Exception(friendlyError(msg, response.code())))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Google auth network error", e)
            Result.failure(networkError(e))
        }
    }

    // ── Email / Password Auth (Fallback) ────────────────────────────────────────

    suspend fun login(email: String, password: String): Result<Unit> {
        return try {
            val response = apiService.login(LoginRequest(email, password))
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                saveTokens(body.access_token, body.refresh_token)
                Result.success(Unit)
            } else {
                val msg = response.errorBody()?.string() ?: response.message()
                Result.failure(Exception(friendlyError(msg, response.code())))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Login network error", e)
            Result.failure(networkError(e))
        }
    }

    suspend fun register(email: String, password: String, locale: String = "en-US", timezone: String = "UTC"): Result<Unit> {
        return try {
            val response = apiService.register(RegisterRequest(email, password, locale, timezone))
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                saveTokens(body.access_token, body.refresh_token)
                Result.success(Unit)
            } else {
                val msg = response.errorBody()?.string() ?: response.message()
                Result.failure(Exception(friendlyError(msg, response.code())))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Register network error", e)
            Result.failure(networkError(e))
        }
    }

    // ── Token Refresh ───────────────────────────────────────────────────────────

    suspend fun refreshToken(): Result<String> {
        val refresh = getRefreshToken()
        if (refresh.isNullOrBlank()) {
            return Result.failure(IllegalStateException("No refresh token available"))
        }
        return try {
            val response = apiService.refreshToken(RefreshTokenRequest(refresh))
            if (response.isSuccessful && response.body() != null) {
                val body = response.body()!!
                saveTokens(body.access_token, body.refresh_token)
                Result.success(body.access_token)
            } else {
                clearTokens()
                Result.failure(Exception("Session expired, please log in again"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Refresh token network error", e)
            Result.failure(e)
        }
    }

    // ── Error Helpers ───────────────────────────────────────────────────────────

    private fun friendlyError(rawMessage: String, httpCode: Int): String = when (httpCode) {
        429 -> extractDetail(rawMessage) ?: "Too many requests. Please wait before trying again."
        401 -> extractDetail(rawMessage) ?: "Authentication failed. Please verify your credentials."
        400 -> extractDetail(rawMessage) ?: "Invalid request. Please check your input."
        503 -> "Authentication service is temporarily unavailable."
        else -> extractDetail(rawMessage) ?: "An unexpected error occurred. Please try again."
    }

    private fun extractDetail(json: String): String? {
        return try {
            val detailIndex = json.indexOf("\"detail\"")
            if (detailIndex == -1) return null
            val start = json.indexOf('"', detailIndex + 9) + 1
            val end = json.indexOf('"', start)
            if (start > 0 && end > start) json.substring(start, end) else null
        } catch (_: Exception) {
            null
        }
    }

    private fun networkError(e: Exception): Exception = when {
        e.message?.contains("Unable to resolve host") == true ||
        e.message?.contains("failed to connect") == true ->
            Exception("Cannot reach the FRIDAY server. Check your connection and try again.")
        else -> e
    }
}
