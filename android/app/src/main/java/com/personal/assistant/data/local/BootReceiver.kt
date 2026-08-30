package com.personal.assistant.data.local

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.personal.assistant.action.alarm.ReminderAlarmManager
import com.personal.assistant.domain.model.TaskStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

private const val TAG = "BootReceiver"

/**
 * BootReceiver handles device boot completion to restore and reschedule active alarms.
 *
 * Rules:
 * 1. Reschedules only tasks with status PENDING and future dueAt.
 * 2. Ignores completed, cancelled, or past tasks.
 * 3. Uses Hilt EntryPoint to safely access dependencies.
 */
class BootReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface BootEntryPoint {
        fun getDatabase(): AppDatabase
        fun getAlarmManager(): ReminderAlarmManager
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        Log.d(TAG, "Device boot completed. Restoring active reminder alarms...")

        val pendingResult = goAsync()
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            BootEntryPoint::class.java
        )

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val taskDao = entryPoint.getDatabase().taskDao()
                val alarmManager = entryPoint.getAlarmManager()
                val allTasks = taskDao.getAllTasks().firstOrNull() ?: emptyList()

                val now = System.currentTimeMillis()
                var rescheduledCount = 0

                for (task in allTasks) {
                    val dueAtMillis = parseDueAtTimestamp(task.dueAt)
                    if (task.status == TaskStatus.PENDING.name && dueAtMillis != null) {
                        if (dueAtMillis > now) {
                            val result = alarmManager.scheduleExactAlarm(
                                taskId = task.id,
                                title = task.title,
                                dueAtMillis = dueAtMillis
                            )
                            if (result.isSuccess) {
                                rescheduledCount++
                            } else {
                                Log.w(TAG, "Failed to reschedule alarm for task '${task.id}': ${result.exceptionOrNull()?.message}")
                            }
                        } else {
                            Log.d(TAG, "Skipping past reminder task '${task.id}' (dueAt=$dueAtMillis <= now=$now)")
                        }
                    }
                }
                Log.d(TAG, "Successfully restored $rescheduledCount active alarms after boot.")
            } catch (e: Exception) {
                Log.e(TAG, "Error restoring alarms on boot", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun parseDueAtTimestamp(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            // 1. Try epoch milliseconds directly
            raw.toLongOrNull()?.let { return it }

            // 2. Try ISO-8601 date formats
            val formats = listOf(
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") },
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") },
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US),
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            )
            for (sdf in formats) {
                try {
                    val date = sdf.parse(raw)
                    if (date != null) return date.time
                } catch (_: Exception) {}
            }
            return null
        }
    }
}
