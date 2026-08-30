package com.personal.assistant.domain.model

data class ConversationThread(
    val id: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val previewSnippet: String? = null
)
