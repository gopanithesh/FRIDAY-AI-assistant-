package com.personal.assistant.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String?,
    val dueAt: String?,
    val repeatRule: String?,
    val status: String,
    val isSynced: Boolean,
    val createdAt: Long
)
