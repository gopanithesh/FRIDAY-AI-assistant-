package com.personal.assistant.domain.model

import java.util.UUID

enum class TaskStatus {
    PENDING, COMPLETED, SNOOZED, CANCELLED
}

data class TaskItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val notes: String? = null,
    val dueAt: String? = null,
    val repeatRule: String? = null,
    val status: TaskStatus = TaskStatus.PENDING,
    val isSynced: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)
