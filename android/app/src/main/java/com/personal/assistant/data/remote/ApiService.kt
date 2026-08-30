package com.personal.assistant.data.remote

import com.personal.assistant.data.remote.dto.*
import retrofit2.Response
import retrofit2.http.*

// ======================== Auth request bodies ========================

data class RegisterRequest(
    val email: String,
    val password: String,
    val locale: String = "en-US",
    val timezone: String = "UTC"
)

data class LoginRequest(
    val email: String,
    val password: String
)

data class OtpRequestBody(
    val phone_number: String
)

data class OtpVerifyRequest(
    val phone_number: String,
    val code: String
)

data class GoogleAuthBody(
    val id_token: String
)

data class RefreshTokenRequest(
    val refresh_token: String
)

data class TokenResponse(
    val access_token: String,
    val refresh_token: String,
    val token_type: String
)

data class OtpRequestResponse(
    val message: String
)

// ======================== API Contract ========================

interface ApiService {

    // ---- Auth ----

    @POST("auth/register")
    suspend fun register(@Body request: RegisterRequest): Response<TokenResponse>

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<TokenResponse>

    @POST("auth/otp/request")
    suspend fun requestOtp(@Body request: OtpRequestBody): Response<OtpRequestResponse>

    @POST("auth/otp/verify")
    suspend fun verifyOtp(@Body request: OtpVerifyRequest): Response<TokenResponse>

    @POST("auth/google")
    suspend fun googleAuth(@Body request: GoogleAuthBody): Response<TokenResponse>

    @POST("auth/refresh")
    suspend fun refreshToken(@Body request: RefreshTokenRequest): Response<TokenResponse>

    @GET("auth/me")
    suspend fun getProfile(): Response<UserProfileDto>

    // ---- Chat / Conversations ----

    @GET("chat/conversations")
    suspend fun getConversations(): Response<List<ConversationResponseDto>>

    @POST("chat/conversations")
    suspend fun createConversation(@Body body: ConversationCreateDto): Response<ConversationResponseDto>

    @GET("chat/conversations/{id}/messages")
    suspend fun getConversationMessages(@Path("id") id: String): Response<List<MessageResponseDto>>

    @PATCH("chat/conversations/{id}/title")
    suspend fun updateConversationTitle(
        @Path("id") id: String,
        @Body body: ConversationTitleUpdateDto
    ): Response<ConversationResponseDto>

    @DELETE("chat/conversations/{id}")
    suspend fun deleteConversation(@Path("id") id: String): Response<Unit>

    // ---- Tasks ----

    @GET("tasks")
    suspend fun getTasks(): Response<List<TaskResponseDto>>

    @POST("tasks")
    suspend fun createTask(@Body task: TaskRequestDto): Response<TaskResponseDto>

    @PATCH("tasks/{id}/status")
    suspend fun updateTaskStatus(
        @Path("id") id: String,
        @Body status: Map<String, String>
    ): Response<TaskResponseDto>

    @DELETE("tasks/{id}")
    suspend fun deleteTask(@Path("id") id: String): Response<Unit>

    // ---- Memories ----

    @GET("memories")
    suspend fun getMemories(): Response<List<MemoryResponseDto>>

    @POST("memories")
    suspend fun createMemory(@Body memory: MemoryRequestDto): Response<MemoryResponseDto>

    @DELETE("memories/{id}")
    suspend fun deleteMemory(@Path("id") id: String): Response<Unit>

    // ---- Actions ----

    @GET("actions")
    suspend fun getActionHistory(): Response<List<ActionResponseDto>>

    @POST("actions/{actionId}/confirm")
    suspend fun confirmAction(
        @Path("actionId") actionId: String,
        @Body request: ActionConfirmRequestDto
    ): Response<ActionResponseDto>
}
