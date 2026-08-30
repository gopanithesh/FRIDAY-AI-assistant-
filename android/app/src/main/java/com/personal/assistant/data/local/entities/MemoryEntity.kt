package com.personal.assistant.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "memories")
data class MemoryEntity(
    @PrimaryKey val id: String,
    val type: String,
    val value: String,
    val source: String,
    val isPaused: Boolean,
    val savedAt: Long
)
