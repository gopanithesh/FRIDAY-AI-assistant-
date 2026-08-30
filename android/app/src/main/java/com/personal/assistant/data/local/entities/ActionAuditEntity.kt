package com.personal.assistant.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "action_audits")
data class ActionAuditEntity(
    @PrimaryKey val id: String,
    val actionType: String,
    val payloadJson: String,
    val status: String,
    val idempotencyKey: String?,
    val resultSummary: String?,
    val createdAt: Long,
    val executedAt: Long?
)
