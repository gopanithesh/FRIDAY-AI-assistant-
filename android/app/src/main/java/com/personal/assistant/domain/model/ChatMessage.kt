package com.personal.assistant.domain.model

import java.util.UUID

enum class MessageRole {
    USER, ASSISTANT, SYSTEM
}

enum class MessageStatus {
    SENT, GENERATING, COMPLETED, FAILED
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val status: MessageStatus = MessageStatus.COMPLETED,
    val actionProposal: ActionProposal? = null,
    val timestamp: Long = System.currentTimeMillis()
)
