package com.personal.assistant.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.personal.assistant.data.local.entities.ActionAuditEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ActionAuditDao {
    @Query("SELECT * FROM action_audits ORDER BY createdAt DESC")
    fun getAllActionAudits(): Flow<List<ActionAuditEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActionAudit(audit: ActionAuditEntity)

    @Query("SELECT * FROM action_audits WHERE idempotencyKey = :idempotencyKey AND status IN ('EXECUTED', 'SUCCESS') LIMIT 1")
    suspend fun getExecutedAuditByIdempotencyKey(idempotencyKey: String): ActionAuditEntity?

    @Query("SELECT * FROM action_audits WHERE id = :id LIMIT 1")
    suspend fun getAuditById(id: String): ActionAuditEntity?
}
