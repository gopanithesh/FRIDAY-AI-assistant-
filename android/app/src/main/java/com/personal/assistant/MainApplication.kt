package com.personal.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import com.personal.assistant.action.alarm.ReminderNotificationReceiver
import com.personal.assistant.data.worker.TaskSyncWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MainApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        // 1. Initialise Notification Channels (API 26+)
        createNotificationChannels()

        // 2. Schedule background task sync — runs every 15 min when network is available.
        // Uses KEEP policy so this call is idempotent on restart.
        TaskSyncWorker.schedulePeriodicSync(WorkManager.getInstance(this))
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            // Channel 1: High Priority Reminders & Alarms
            val remindersChannel = NotificationChannel(
                ReminderNotificationReceiver.CHANNEL_REMINDERS,
                "FRIDAY Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for alarms, scheduled reminders, and task alerts."
                enableVibration(true)
                setShowBadge(true)
            }

            // Channel 2: Background Activity & Sync Status
            val activityChannel = NotificationChannel(
                ReminderNotificationReceiver.CHANNEL_ACTIVITY,
                "FRIDAY Activity",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications for background activities, action confirmations, and sync status."
                setShowBadge(false)
            }

            notificationManager.createNotificationChannel(remindersChannel)
            notificationManager.createNotificationChannel(activityChannel)
        }
    }
}
