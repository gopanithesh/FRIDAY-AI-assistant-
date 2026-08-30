package com.personal.assistant.data.repository

import com.google.gson.Gson
import com.personal.assistant.BuildConfig
import com.personal.assistant.data.local.dao.MessageDao
import com.personal.assistant.data.local.entities.MessageEntity
import com.personal.assistant.data.remote.SseChatClient
import com.personal.assistant.data.remote.SseEvent
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.domain.model.ChatMessage
import com.personal.assistant.domain.model.MessageRole
import com.personal.assistant.domain.model.MessageStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository @Inject constructor(
    private val messageDao: MessageDao,
    private val sseChatClient: SseChatClient,
    private val authRepository: AuthRepository
) {
    private val gson = Gson()
    private val baseUrl = BuildConfig.BASE_URL

    fun getMessagesForConversation(conversationId: String): Flow<List<ChatMessage>> {
        return messageDao.getMessagesForConversation(conversationId).map { it.map { e -> e.toChatMessage() } }
    }

    /** One-shot load for conversation restore (used by restoreConversation in ViewModel). */
    suspend fun getMessageHistory(conversationId: String): List<ChatMessage> {
        return messageDao.getMessagesForConversationOnce(conversationId).map { it.toChatMessage() }
    }

    suspend fun saveMessage(message: ChatMessage) {
        messageDao.insertMessage(message.toEntity())
    }

    suspend fun deleteMessagesFromTimestamp(conversationId: String, timestamp: Long) {
        messageDao.deleteMessagesFromTimestamp(conversationId, timestamp)
    }

    fun streamChat(conversationId: String, text: String, memories: List<String>? = null): Flow<SseEvent> {
        val token = authRepository.getAccessToken()
        return sseChatClient.streamChat(baseUrl, token, conversationId, text, memories)
    }

    // ---- Private helpers ----

    private fun MessageEntity.toChatMessage(): ChatMessage {
        val proposal = actionProposalJson?.let {
            try { gson.fromJson(it, ActionProposal::class.java) } catch (_: Exception) { null }
        }
        return ChatMessage(
            id = id,
            conversationId = conversationId,
            role = MessageRole.valueOf(role),
            content = content,
            status = MessageStatus.valueOf(status),
            actionProposal = proposal,
            timestamp = timestamp
        )
    }

    private fun ChatMessage.toEntity(): MessageEntity = MessageEntity(
        id = id,
        conversationId = conversationId,
        role = role.name,
        content = content,
        status = status.name,
        actionProposalJson = actionProposal?.let { gson.toJson(it) },
        timestamp = timestamp
    )
}
