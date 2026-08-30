package com.personal.assistant.domain.model

import java.util.UUID

enum class MemoryType {
    PREFERENCE, FACT, CONTEXT, RELATIONSHIP, ROUTINE
}

data class MemoryItem(
    val id: String = UUID.randomUUID().toString(),
    val type: MemoryType,
    val value: String,
    val source: String = "USER_EXPLICIT",
    val isPaused: Boolean = false,
    val savedAt: Long = System.currentTimeMillis()
)
