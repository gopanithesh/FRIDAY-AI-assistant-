package com.personal.assistant.data.repository

import android.util.Log
import com.personal.assistant.data.local.dao.ConversationDao
import com.personal.assistant.data.local.dao.MessageDao
import com.personal.assistant.data.local.entities.ConversationEntity
import com.personal.assistant.data.remote.ApiService
import com.personal.assistant.data.remote.dto.ConversationCreateDto
import com.personal.assistant.data.remote.dto.ConversationTitleUpdateDto
import com.personal.assistant.domain.model.ConversationThread
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ConversationRepository"

@Singleton
class ConversationRepository @Inject constructor(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val apiService: ApiService,
    private val authRepository: AuthRepository
) {

    fun getAllConversations(): Flow<List<ConversationThread>> {
        return conversationDao.getAllConversations().map { list ->
            list.map { entity ->
                ConversationThread(
                    id = entity.id,
                    title = entity.title,
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt,
                    previewSnippet = entity.previewSnippet
                )
            }
        }
    }

    suspend fun getConversationById(id: String): ConversationThread? {
        val entity = conversationDao.getConversationById(id) ?: return null
        return ConversationThread(
            id = entity.id,
            title = entity.title,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
            previewSnippet = entity.previewSnippet
        )
    }

    suspend fun createConversation(id: String, title: String): ConversationThread {
        val now = System.currentTimeMillis()
        val entity = ConversationEntity(
            id = id,
            title = title,
            createdAt = now,
            updatedAt = now
        )
        conversationDao.insertConversation(entity)

        // Try syncing to server if authenticated
        if (authRepository.isAuthenticated()) {
            try {
                apiService.createConversation(ConversationCreateDto(title = title))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to create conversation on server: ${e.localizedMessage}")
            }
        }

        return ConversationThread(id = id, title = title, createdAt = now, updatedAt = now)
    }

    suspend fun updateConversationTitle(id: String, title: String) {
        val now = System.currentTimeMillis()
        conversationDao.updateTitle(id, title, now)

        if (authRepository.isAuthenticated()) {
            try {
                apiService.updateConversationTitle(id, ConversationTitleUpdateDto(title = title))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to update title on server: ${e.localizedMessage}")
            }
        }
    }

    suspend fun updateConversationSnippet(id: String, snippet: String) {
        val now = System.currentTimeMillis()
        conversationDao.updateSnippetAndTimestamp(id, snippet, now)
    }

    suspend fun deleteConversation(id: String) {
        conversationDao.deleteConversation(id)
        messageDao.clearConversation(id)

        if (authRepository.isAuthenticated()) {
            try {
                apiService.deleteConversation(id)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to delete conversation on server: ${e.localizedMessage}")
            }
        }
    }

    suspend fun syncConversationsFromServer() {
        if (!authRepository.isAuthenticated()) return
        try {
            val response = apiService.getConversations()
            if (response.isSuccessful) {
                val serverThreads = response.body() ?: emptyList()
                for (dto in serverThreads) {
                    val existing = conversationDao.getConversationById(dto.id)
                    if (existing == null) {
                        conversationDao.insertConversation(
                            ConversationEntity(
                                id = dto.id,
                                title = dto.title,
                                createdAt = System.currentTimeMillis(),
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to pull conversations from server: ${e.localizedMessage}")
        }
    }
}
