package com.personal.assistant.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class TokenUsageState(
    val sessionPromptTokens: Long = 0L,
    val sessionCompletionTokens: Long = 0L,
    val sessionTotalTokens: Long = 0L,
    val totalRequests: Int = 0,
    val modelName: String = "meta/llama-3.1-8b-instruct",
    val quotaStatus: String = "Quota unavailable (Not exposed by NVIDIA NIM API)",
    val isAuthoritative: Boolean = false
)

@Singleton
class TokenUsageRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences("friday_token_usage", Context.MODE_PRIVATE)

    private val _usageState = MutableStateFlow(
        TokenUsageState(
            sessionPromptTokens = prefs.getLong("prompt_tokens", 0L),
            sessionCompletionTokens = prefs.getLong("completion_tokens", 0L),
            sessionTotalTokens = prefs.getLong("total_tokens", 0L),
            totalRequests = prefs.getInt("total_requests", 0),
            modelName = prefs.getString("model_name", "meta/llama-3.1-8b-instruct") ?: "meta/llama-3.1-8b-instruct",
            quotaStatus = "Quota unavailable (Not exposed by NVIDIA NIM API)"
        )
    )
    val usageState: StateFlow<TokenUsageState> = _usageState.asStateFlow()

    fun recordUsage(promptTokens: Long, completionTokens: Long, totalTokens: Long, model: String, isAuthoritative: Boolean) {
        val current = _usageState.value
        val newPrompt = current.sessionPromptTokens + promptTokens
        val newComp = current.sessionCompletionTokens + completionTokens
        val newTotal = current.sessionTotalTokens + totalTokens
        val newRequests = current.totalRequests + 1

        prefs.edit()
            .putLong("prompt_tokens", newPrompt)
            .putLong("completion_tokens", newComp)
            .putLong("total_tokens", newTotal)
            .putInt("total_requests", newRequests)
            .putString("model_name", model)
            .apply()

        _usageState.value = TokenUsageState(
            sessionPromptTokens = newPrompt,
            sessionCompletionTokens = newComp,
            sessionTotalTokens = newTotal,
            totalRequests = newRequests,
            modelName = model,
            quotaStatus = "Quota unavailable (Not exposed by NVIDIA NIM API)",
            isAuthoritative = isAuthoritative
        )
    }
}
