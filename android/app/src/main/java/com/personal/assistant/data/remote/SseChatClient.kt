package com.personal.assistant.data.remote

import com.google.gson.Gson
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.domain.model.ActionStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

sealed class SseEvent {
    data class Token(val delta: String) : SseEvent()
    data class ActionProposed(val proposal: ActionProposal) : SseEvent()
    data class Usage(val promptTokens: Long, val completionTokens: Long, val totalTokens: Long, val model: String, val authoritative: Boolean) : SseEvent()
    data class Done(val status: String, val actionId: String? = null) : SseEvent()
    data class Error(val message: String) : SseEvent()
}

@Singleton
class SseChatClient @Inject constructor(
    private val client: OkHttpClient
) {
    private val gson = Gson()

    fun streamChat(
        baseUrl: String,
        authToken: String?,
        conversationId: String?,
        message: String,
        memories: List<String>? = null
    ): Flow<SseEvent> = callbackFlow {
        val url = "${baseUrl}chat/stream"
        val payload = mutableMapOf<String, Any?>(
            "conversation_id" to conversationId,
            "message" to message,
            "locale" to "en-US",
            "timezone" to "UTC"
        )
        if (!memories.isNullOrEmpty()) {
            payload["memories"] = memories
        }
        val jsonPayload = gson.toJson(payload)

        val requestBuilder = Request.Builder()
            .url(url)
            .post(jsonPayload.toRequestBody("application/json".toMediaType()))
            .header("Accept", "text/event-stream")

        if (!authToken.isNullOrEmpty()) {
            requestBuilder.header("Authorization", "Bearer $authToken")
        }

        val eventSourceFactory = EventSources.createFactory(client)
        val eventSource = eventSourceFactory.newEventSource(
            requestBuilder.build(),
            object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    try {
                        when (type) {
                            "token" -> {
                                val map = gson.fromJson(data, Map::class.java)
                                val delta = map["delta"] as? String ?: ""
                                trySend(SseEvent.Token(delta))
                            }
                            "action_proposal" -> {
                                val map = gson.fromJson(data, Map::class.java)
                                val payloadRaw = map["payload"] as? Map<*, *>
                                val safePayload = payloadRaw?.entries?.associate {
                                    it.key.toString() to it.value
                                } ?: emptyMap()

                                val rawSideEffects = map["side_effects"] as? List<*>
                                val safeSideEffects = rawSideEffects?.mapNotNull { it?.toString() } ?: emptyList()

                                val proposal = ActionProposal(
                                    actionId = map["action_id"] as? String ?: "",
                                    actionType = map["action_type"] as? String ?: "",
                                    title = map["title"] as? String ?: "",
                                    summary = map["summary"] as? String ?: "",
                                    requiresConfirmation = map["requires_confirmation"] as? Boolean ?: true,
                                    payload = safePayload,
                                    accountOrTarget = map["account_or_target"] as? String ?: "Local System",
                                    sideEffects = safeSideEffects,
                                    status = ActionStatus.PROPOSED
                                )
                                trySend(SseEvent.ActionProposed(proposal))
                            }
                            "usage" -> {
                                val map = gson.fromJson(data, Map::class.java)
                                val promptTok = (map["prompt_tokens"] as? Number)?.toLong() ?: 0L
                                val compTok = (map["completion_tokens"] as? Number)?.toLong() ?: 0L
                                val totalTok = (map["total_tokens"] as? Number)?.toLong() ?: (promptTok + compTok)
                                val model = map["model"] as? String ?: "meta/llama-3.1-8b-instruct"
                                val auth = map["authoritative"] as? Boolean ?: false
                                trySend(SseEvent.Usage(promptTok, compTok, totalTok, model, auth))
                            }
                            "done" -> {
                                val map = gson.fromJson(data, Map::class.java)
                                val status = map["status"] as? String ?: "completed"
                                val actionId = map["action_id"] as? String
                                trySend(SseEvent.Done(status, actionId))
                                close()
                            }
                            "error" -> {
                                val map = gson.fromJson(data, Map::class.java)
                                val msg = map["message"] as? String ?: "Unknown error"
                                trySend(SseEvent.Error(msg))
                                close()
                            }
                        }
                    } catch (e: Exception) {
                        trySend(SseEvent.Error(e.localizedMessage ?: "Parsing error"))
                    }
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    trySend(SseEvent.Error(t?.localizedMessage ?: response?.message ?: "Connection failed"))
                    close()
                }
            }
        )

        awaitClose {
            eventSource.cancel()
        }
    }
}
