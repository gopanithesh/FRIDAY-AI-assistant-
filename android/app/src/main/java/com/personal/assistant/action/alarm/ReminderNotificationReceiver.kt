package com.personal.assistant.action.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.personal.assistant.MainActivity
import com.personal.assistant.R
import com.personal.assistant.data.local.AppDatabase
import com.personal.assistant.domain.model.TaskStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * ReminderNotificationReceiver receives AlarmManager trigger broadcasts and posts
 * heads-up reminder notifications on the friday_reminders channel.
 *
 * It also handles quick actions ("Mark as Done", "Snooze 10m").
 */
class ReminderNotificationReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun getDatabase(): AppDatabase
        fun getAlarmManager(): ReminderAlarmManager
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val taskId = intent.getStringExtra(EXTRA_TASK_ID) ?: return
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Reminder"

        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ReceiverEntryPoint::class.java
        )

        when (action) {
            ACTION_TRIGGER_REMINDER -> {
                showReminderNotification(context, taskId, title)
            }
            ACTION_MARK_DONE -> {
                dismissNotification(context, taskId)
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val taskDao = entryPoint.getDatabase().taskDao()
                        taskDao.updateTaskStatus(taskId, TaskStatus.COMPLETED.name)
                        Log.d(TAG, "Task '$taskId' marked as COMPLETED from notification action.")
                    } catch (e: Exception) {
                        Log.e(TAG, "Error updating task status to COMPLETED", e)
                    }
                }
            }
            ACTION_SNOOZE -> {
                dismissNotification(context, taskId)
                val snoozeMillis = System.currentTimeMillis() + SNOOZE_DURATION_MILLIS
                entryPoint.getAlarmManager().scheduleExactAlarm(taskId, title, snoozeMillis)
                Log.d(TAG, "Task '$taskId' snoozed for 10 minutes.")
            }
        }
    }

    private fun showReminderNotification(context: Context, taskId: String, title: String) {
        // Android 13+ (API 33+) notification permission check
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                Log.w(TAG, "Cannot show reminder notification: POST_NOTIFICATIONS permission not granted.")
                return
            }
        }

        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Tap content intent -> Opens app
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            taskId.hashCode(),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Mark as Done
        val doneIntent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ACTION_MARK_DONE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TITLE, title)
        }
        val donePendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.hashCode() + 1,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Action: Snooze 10m
        val snoozeIntent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_TASK_ID, taskId)
            putExtra(EXTRA_TITLE, title)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            taskId.hashCode() + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Reminder: $title")
            .setContentText("FRIDAY scheduled reminder alert.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Mark Done", donePendingIntent)
            .addAction(0, "Snooze 10m", snoozePendingIntent)
            .build()

        notificationManager.notify(taskId.hashCode(), notification)
        Log.d(TAG, "Reminder notification posted for task '$taskId'")
    }

    private fun dismissNotification(context: Context, taskId: String) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        notificationManager?.cancel(taskId.hashCode())
    }

    companion object {
        private const val TAG = "ReminderNotificationReceiver"
        const val CHANNEL_REMINDERS = "friday_reminders"
        const val CHANNEL_ACTIVITY = "friday_activity"

        const val ACTION_TRIGGER_REMINDER = "com.personal.assistant.action.TRIGGER_REMINDER"
        const val ACTION_MARK_DONE = "com.personal.assistant.action.MARK_DONE"
        const val ACTION_SNOOZE = "com.personal.assistant.action.SNOOZE"

        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DUE_AT = "extra_due_at"

        const val SNOOZE_DURATION_MILLIS = 10 * 60 * 1000L // 10 minutes
    }
}
