package com.personal.assistant.data.repository

import android.util.Log
import com.google.gson.Gson
import com.personal.assistant.data.local.dao.ActionAuditDao
import com.personal.assistant.data.local.entities.ActionAuditEntity
import com.personal.assistant.data.remote.ApiService
import com.personal.assistant.data.remote.dto.ActionConfirmRequestDto
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.domain.model.ActionStatus
import dagger.Lazy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ActionRepository"

@Singleton
open class ActionRepository @Inject constructor(
    private val actionAuditDao: ActionAuditDao,
    private val apiServiceLazy: Lazy<ApiService>,
    private val authRepositoryLazy: Lazy<AuthRepository>
) {
    private val gson = Gson()

    open fun getAllActionAudits(): Flow<List<ActionProposal>> {
        return actionAuditDao.getAllActionAudits().map { entities ->
            entities.map { entity ->
                val payloadMap = try {
                    @Suppress("UNCHECKED_CAST")
                    gson.fromJson(entity.payloadJson, Map::class.java) as? Map<String, Any?> ?: emptyMap()
                } catch (e: Exception) {
                    emptyMap()
                }
                ActionProposal(
                    actionId = entity.id,
                    actionType = entity.actionType,
                    title = entity.actionType.replace("_", " ").uppercase(),
                    summary = entity.resultSummary ?: "Action executed",
                    requiresConfirmation = true,
                    payload = payloadMap,
                    accountOrTarget = "Local System",
                    sideEffects = emptyList(),
                    status = try { ActionStatus.valueOf(entity.status) } catch (_: Exception) { ActionStatus.EXECUTED },
                    resultSummary = entity.resultSummary
                )
            }
        }
    }

    open suspend fun isActionAlreadyExecuted(idempotencyKey: String): Boolean {
        if (idempotencyKey.isBlank()) return false
        val existing = actionAuditDao.getExecutedAuditByIdempotencyKey(idempotencyKey)
        return existing != null
    }

    open suspend fun recordActionAudit(proposal: ActionProposal, idempotencyKey: String? = null) {
        val effectiveKey = idempotencyKey ?: "idemp_${proposal.actionId}"
        val entity = ActionAuditEntity(
            id = proposal.actionId,
            actionType = proposal.actionType,
            payloadJson = gson.toJson(proposal.payload),
            status = proposal.status.name,
            idempotencyKey = effectiveKey,
            resultSummary = proposal.resultSummary,
            createdAt = System.currentTimeMillis(),
            executedAt = if (proposal.status == ActionStatus.EXECUTED || proposal.status == ActionStatus.SUCCESS) {
                System.currentTimeMillis()
            } else null
        )
        actionAuditDao.insertActionAudit(entity)
        Log.d(TAG, "Recorded action audit: ${proposal.actionId}, status=${proposal.status.name}")

        // Synchronise confirmation to backend if user is authenticated
        if (proposal.status == ActionStatus.EXECUTED || proposal.status == ActionStatus.SUCCESS) {
            try {
                if (authRepositoryLazy.get().isAuthenticated()) {
                    @Suppress("UNCHECKED_CAST")
                    val editsMap = proposal.payload.filterValues { it != null } as Map<String, Any>
                    val response = apiServiceLazy.get().confirmAction(
                        actionId = proposal.actionId,
                        request = ActionConfirmRequestDto(
                            idempotencyKey = effectiveKey,
                            edits = editsMap
                        )
                    )
                    if (response.isSuccessful) {
                        Log.d(TAG, "Synced action audit confirmation to backend for '${proposal.actionId}'")
                    } else {
                        Log.w(TAG, "Backend confirmation responded with code ${response.code()}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not sync action confirmation to backend (offline or network error): ${e.message}")
            }
        }
    }
}
