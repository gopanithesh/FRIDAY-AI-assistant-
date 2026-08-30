package com.personal.assistant.data.repository

import com.personal.assistant.data.local.dao.TaskDao
import com.personal.assistant.data.local.entities.TaskEntity
import com.personal.assistant.domain.model.TaskItem
import com.personal.assistant.domain.model.TaskStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class TaskRepository @Inject constructor(
    private val taskDao: TaskDao
) {
    open fun getAllTasks(): Flow<List<TaskItem>> {
        return taskDao.getAllTasks().map { entities ->
            entities.map { entity ->
                TaskItem(
                    id = entity.id,
                    title = entity.title,
                    notes = entity.notes,
                    dueAt = entity.dueAt,
                    repeatRule = entity.repeatRule,
                    status = TaskStatus.valueOf(entity.status),
                    isSynced = entity.isSynced,
                    createdAt = entity.createdAt
                )
            }
        }
    }

    open suspend fun addTask(task: TaskItem) {
        val entity = TaskEntity(
            id = task.id,
            title = task.title,
            notes = task.notes,
            dueAt = task.dueAt,
            repeatRule = task.repeatRule,
            status = task.status.name,
            isSynced = task.isSynced,
            createdAt = task.createdAt
        )
        taskDao.insertTask(entity)
    }

    open suspend fun updateTaskStatus(taskId: String, status: TaskStatus) {
        taskDao.updateTaskStatus(taskId, status.name)
    }

    open suspend fun deleteTask(taskId: String) {
        taskDao.deleteTask(taskId)
    }
}
