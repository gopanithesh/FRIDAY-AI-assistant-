package com.personal.assistant.data.remote.dto

import com.google.gson.annotations.SerializedName

// ============================================================
// Auth DTOs
// ============================================================

data class RegisterRequestDto(
    val email: String,
    val password: String,
    val locale: String = "en-US",
    val timezone: String = "UTC"
)

data class LoginRequestDto(
    val email: String,
    val password: String
)

data class TokenResponseDto(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("token_type") val tokenType: String
)

data class UserProfileDto(
    val id: String,
    val email: String? = null,
    @SerializedName("phone_number") val phoneNumber: String? = null,
    @SerializedName("display_name") val displayName: String? = null,
    val locale: String = "en-US",
    val timezone: String = "UTC",
    @SerializedName("created_at") val createdAt: String? = null
)

// ============================================================
// Chat / Conversation DTOs
// ============================================================

data class ChatRequestDto(
    val message: String,
    @SerializedName("conversation_id") val conversationId: String? = null,
    val locale: String = "en-US",
    val timezone: String = "UTC"
)

data class ConversationCreateDto(
    val title: String = "New Conversation"
)

data class ConversationTitleUpdateDto(
    val title: String
)

data class ConversationResponseDto(
    val id: String,
    val title: String,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

data class MessageResponseDto(
    val id: String,
    @SerializedName("conversation_id") val conversationId: String,
    val role: String,
    val content: String,
    val status: String,
    @SerializedName("created_at") val createdAt: String? = null
)

// ============================================================
// Task DTOs
// ============================================================

data class TaskRequestDto(
    val title: String,
    val notes: String? = null
)

data class TaskResponseDto(
    val id: String,
    val title: String,
    val notes: String? = null,
    val status: String,
    @SerializedName("due_at") val dueAt: String? = null,
    @SerializedName("is_synced") val isSynced: Boolean = true,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

// ============================================================
// Memory DTOs
// ============================================================

data class MemoryRequestDto(
    val type: String,
    val value: String,
    val source: String = "USER_EXPLICIT"
)

data class MemoryResponseDto(
    val id: String,
    val type: String,
    val value: String,
    val source: String,
    @SerializedName("created_at") val createdAt: String? = null
)

// ============================================================
// Action DTOs
// ============================================================

data class ActionConfirmRequestDto(
    @SerializedName("idempotency_key") val idempotencyKey: String,
    val edits: Map<String, Any> = emptyMap()
)

data class ActionResponseDto(
    val id: String,
    val status: String,
    @SerializedName("action_type") val actionType: String? = null,
    @SerializedName("result_summary") val resultSummary: String? = null,
    @SerializedName("created_at") val createdAt: String? = null
)
