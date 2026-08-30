package com.personal.assistant.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.personal.assistant.data.local.dao.ActionAuditDao
import com.personal.assistant.data.local.dao.ConversationDao
import com.personal.assistant.data.local.dao.MemoryDao
import com.personal.assistant.data.local.dao.MessageDao
import com.personal.assistant.data.local.dao.TaskDao
import com.personal.assistant.data.local.entities.ActionAuditEntity
import com.personal.assistant.data.local.entities.ConversationEntity
import com.personal.assistant.data.local.entities.MemoryEntity
import com.personal.assistant.data.local.entities.MessageEntity
import com.personal.assistant.data.local.entities.TaskEntity

@Database(
    entities = [
        ConversationEntity::class,
        TaskEntity::class,
        MemoryEntity::class,
        MessageEntity::class,
        ActionAuditEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun taskDao(): TaskDao
    abstract fun memoryDao(): MemoryDao
    abstract fun messageDao(): MessageDao
    abstract fun actionAuditDao(): ActionAuditDao
}
