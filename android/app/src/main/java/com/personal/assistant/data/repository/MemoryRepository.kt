package com.personal.assistant.data.repository

import com.personal.assistant.data.local.dao.MemoryDao
import com.personal.assistant.data.local.entities.MemoryEntity
import com.personal.assistant.domain.model.MemoryItem
import com.personal.assistant.domain.model.MemoryType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class MemoryRepository @Inject constructor(
    private val memoryDao: MemoryDao
) {
    open fun getAllMemories(): Flow<List<MemoryItem>> {
        return memoryDao.getAllMemories().map { entities ->
            entities.map { entity ->
                MemoryItem(
                    id = entity.id,
                    type = MemoryType.valueOf(entity.type),
                    value = entity.value,
                    source = entity.source,
                    isPaused = entity.isPaused,
                    savedAt = entity.savedAt
                )
            }
        }
    }

    open suspend fun saveMemory(memory: MemoryItem) {
        val entity = MemoryEntity(
            id = memory.id,
            type = memory.type.name,
            value = memory.value,
            source = memory.source,
            isPaused = memory.isPaused,
            savedAt = memory.savedAt
        )
        memoryDao.insertMemory(entity)
    }

    open suspend fun getActiveMemoriesList(): List<String> {
        return try {
            memoryDao.getAllMemoriesDirect()
                .filter { !it.isPaused }
                .map { "${it.type}: ${it.value}" }
        } catch (e: Exception) {
            emptyList()
        }
    }

    open suspend fun deleteMemoryByQuery(query: String): Int {
        val trimmed = query.trim()
        if (trimmed.equals("all", ignoreCase = true) || trimmed.equals("everything", ignoreCase = true)) {
            return memoryDao.deleteAllMemories()
        }
        return memoryDao.deleteMemoriesByKeyword(trimmed)
    }

    open suspend fun deleteMemory(memoryId: String) {
        memoryDao.deleteMemory(memoryId)
    }
}
