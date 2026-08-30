package com.personal.assistant.data.worker

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.personal.assistant.data.local.AppDatabase
import com.personal.assistant.data.remote.ApiService
import com.personal.assistant.data.remote.dto.TaskRequestDto
import com.personal.assistant.data.repository.AuthRepository
import com.personal.assistant.widget.TodayWidget
import com.personal.assistant.widget.TodayWidget.Companion.WIDGET_TASKS_KEY
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

private const val TAG = "TaskSyncWorker"

/**
 * WorkManager worker that synchronises locally-created tasks to the server.
 *
 * Behaviour:
 * 1. Query Room for all tasks with [isSynced] = false.
 * 2. POST each one to the backend.
 * 3. On HTTP 201 success, mark the local row as synced.
 * 4. On network error, the work is retried with exponential backoff.
 * 5. After sync, refresh Glance widget data.
 * 6. Fetch server tasks and upsert into local Room for offline read.
 *
 * Constraints: requires NETWORK_TYPE CONNECTED.
 * Backoff: EXPONENTIAL, starting at 15 s.
 */
@HiltWorker
class TaskSyncWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val database: AppDatabase,
    private val apiService: ApiService,
    private val authRepository: AuthRepository
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        Log.d(TAG, "TaskSyncWorker starting. Run attempt: $runAttemptCount")

        // If not authenticated, skip silently — no point retrying.
        if (!authRepository.isAuthenticated()) {
            Log.w(TAG, "Not authenticated — skipping sync")
            return Result.success()
        }

        val taskDao = database.taskDao()
        val unsynced = taskDao.getUnsyncedTasks()
        Log.d(TAG, "Found ${unsynced.size} unsynced tasks")

        var allSucceeded = true
        for (task in unsynced) {
            try {
                val response = apiService.createTask(
                    TaskRequestDto(title = task.title, notes = task.notes)
                )
                if (response.isSuccessful && response.body() != null) {
                    val serverTask = response.body()!!
                    // Reconcile: Delete temporary local-ID task and insert confirmed server-ID task
                    taskDao.deleteTask(task.id)
                    taskDao.insertTask(
                        com.personal.assistant.data.local.entities.TaskEntity(
                            id = serverTask.id,
                            title = serverTask.title,
                            notes = serverTask.notes,
                            dueAt = serverTask.dueAt ?: task.dueAt,
                            repeatRule = task.repeatRule,
                            status = serverTask.status,
                            isSynced = true,
                            createdAt = task.createdAt
                        )
                    )
                    Log.d(TAG, "Reconciled local task ${task.id} -> server task ${serverTask.id}")
                } else {
                    Log.w(TAG, "Server rejected task ${task.id}: ${response.code()} ${response.message()}")
                    allSucceeded = false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Network error syncing task ${task.id}", e)
                allSucceeded = false
            }
        }

        // Pull server tasks and upsert locally for offline read
        try {
            val response = apiService.getTasks()
            if (response.isSuccessful) {
                val serverTasks = response.body() ?: emptyList()
                val entities = serverTasks.map { dto ->
                    com.personal.assistant.data.local.entities.TaskEntity(
                        id = dto.id,
                        title = dto.title,
                        notes = dto.notes,
                        dueAt = dto.dueAt,
                        repeatRule = null,
                        status = dto.status,
                        isSynced = true,
                        createdAt = System.currentTimeMillis()
                    )
                }
                taskDao.insertTasks(entities)
                Log.d(TAG, "Pulled ${entities.size} tasks from server")

                // Refresh widget data
                refreshWidgetData(context, entities.map { it.title })
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to pull server tasks", e)
        }

        return if (allSucceeded) Result.success() else Result.retry()
    }

    private suspend fun refreshWidgetData(context: Context, taskTitles: List<String>) {
        try {
            val manager = GlanceAppWidgetManager(context)
            val glanceIds = manager.getGlanceIds(TodayWidget::class.java)
            for (glanceId in glanceIds) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs.toMutablePreferences().apply {
                        this[WIDGET_TASKS_KEY] = taskTitles.take(10).joinToString("|")
                    }
                }
                TodayWidget().update(context, glanceId)
            }
            Log.d(TAG, "Widget data refreshed with ${taskTitles.size} tasks")
        } catch (e: Exception) {
            Log.w(TAG, "Widget refresh failed", e)
        }
    }

    companion object {
        const val WORK_NAME = "task_sync_periodic"
        const val WORK_NAME_IMMEDIATE = "task_sync_immediate"

        /**
         * Schedules periodic sync every 15 minutes when network is available.
         * Uses [ExistingPeriodicWorkPolicy.KEEP] so re-scheduling does not reset
         * the timer if work is already enqueued.
         */
        fun schedulePeriodicSync(workManager: WorkManager) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<TaskSyncWorker>(
                repeatInterval = 15,
                repeatIntervalTimeUnit = TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
            Log.d(TAG, "Periodic sync scheduled")
        }

        /**
         * Triggers an immediate one-time sync (e.g., after a task is created
         * offline and the device comes back online).
         */
        fun triggerImmediateSync(workManager: WorkManager) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<TaskSyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()

            workManager.enqueueUniqueWork(
                WORK_NAME_IMMEDIATE,
                ExistingWorkPolicy.REPLACE,
                request
            )
            Log.d(TAG, "Immediate sync triggered")
        }
    }
}
