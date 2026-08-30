package com.personal.assistant.action.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.AlarmClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ReminderAlarmManager"

interface ReminderAlarmManager {
    fun canScheduleExactAlarms(): Boolean
    fun scheduleExactAlarm(taskId: String, title: String, dueAtMillis: Long): Result<Unit>
    fun setNativeAlarm(hour: Int, minute: Int, label: String, dateMillis: Long? = null): Result<String>
    fun cancelAlarm(taskId: String)
}

/**
 * ReminderAlarmManagerImpl manages exact device alarms for reminders and system alarms.
 *
 * Rules:
 * 1. Uses AlarmManager.setAlarmClock() / AlarmClock.ACTION_SET_ALARM for maximum reliability across Doze mode.
 * 2. Checks canScheduleExactAlarms on Android 12+ (API 31+).
 * 3. Never schedules an alarm in the past.
 * 4. Generates deterministic request codes from task ID to prevent duplicate alarms.
 */
@Singleton
class ReminderAlarmManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : ReminderAlarmManager {

    private val alarmManager: AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    override fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager?.canScheduleExactAlarms() == true
        } else {
            true
        }
    }

    override fun scheduleExactAlarm(taskId: String, title: String, dueAtMillis: Long): Result<Unit> {
        val now = System.currentTimeMillis()
        if (dueAtMillis <= now) {
            return Result.failure(IllegalArgumentException("Cannot schedule a reminder in the past ($dueAtMillis <= $now)."))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExactAlarms()) {
            return Result.failure(SecurityException("Exact alarm permission is required on Android 12+. Please enable 'Alarms & reminders' for FRIDAY in Android Settings (Settings -> Apps -> Special app access -> Alarms & reminders)."))
        }

        if (alarmManager == null) {
            return Result.failure(IllegalStateException("AlarmManager system service is unavailable."))
        }

        val intent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ReminderNotificationReceiver.ACTION_TRIGGER_REMINDER
            putExtra(ReminderNotificationReceiver.EXTRA_TASK_ID, taskId)
            putExtra(ReminderNotificationReceiver.EXTRA_TITLE, title)
            putExtra(ReminderNotificationReceiver.EXTRA_DUE_AT, dueAtMillis)
        }

        val requestCode = taskId.hashCode()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent, flags)

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                val alarmClockInfo = AlarmManager.AlarmClockInfo(dueAtMillis, pendingIntent)
                alarmManager.setAlarmClock(alarmClockInfo, pendingIntent)
                Log.d(TAG, "Exact AlarmClock scheduled for task '$taskId' ('$title') at $dueAtMillis")
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    dueAtMillis,
                    pendingIntent
                )
                Log.d(TAG, "Exact alarm scheduled for task '$taskId' ('$title') at $dueAtMillis")
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    dueAtMillis,
                    pendingIntent
                )
                Log.d(TAG, "Exact alarm scheduled for task '$taskId' at $dueAtMillis")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule alarm for task '$taskId'", e)
            Result.failure(e)
        }
    }

    override fun setNativeAlarm(hour: Int, minute: Int, label: String, dateMillis: Long?): Result<String> {
        if (hour !in 0..23 || minute !in 0..59) {
            return Result.failure(IllegalArgumentException("Invalid alarm time: $hour:$minute"))
        }

        // Calculate target alarm timestamp
        val cal = Calendar.getInstance()
        if (dateMillis != null && dateMillis > System.currentTimeMillis()) {
            cal.timeInMillis = dateMillis
        }
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)

        if (cal.timeInMillis <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val targetMillis = cal.timeInMillis
        val alarmId = UUID.randomUUID().toString()

        // 1. Schedule exact alarm with FRIDAY notification receiver for guaranteed sound & notification
        val scheduleResult = scheduleExactAlarm(
            taskId = alarmId,
            title = if (label.isNotBlank()) label else "Alarm",
            dueAtMillis = targetMillis
        )

        // 2. Also register with Android native Clock app via AlarmClock Intent if possible
        try {
            val clockIntent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, if (label.isNotBlank()) label else "FRIDAY Alarm")
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(clockIntent)
        } catch (_: Exception) {
            // Safe fallback: scheduleExactAlarm already guarantees firing via AlarmManager
        }

        val ampm = if (hour >= 12) "PM" else "AM"
        val displayHour = if (hour % 12 == 0) 12 else hour % 12
        val displayMin = String.format("%02d", minute)
        val timeString = "$displayHour:$displayMin $ampm"

        return if (scheduleResult.isSuccess) {
            Result.success("Alarm set for $timeString ($label).")
        } else {
            scheduleResult.exceptionOrNull()?.let { Result.failure(it) } ?: Result.success("Alarm set for $timeString.")
        }
    }

    override fun cancelAlarm(taskId: String) {
        if (alarmManager == null) return

        val intent = Intent(context, ReminderNotificationReceiver::class.java).apply {
            action = ReminderNotificationReceiver.ACTION_TRIGGER_REMINDER
        }
        val requestCode = taskId.hashCode()
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getBroadcast(context, requestCode, intent, flags)

        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.d(TAG, "Alarm cancelled for task '$taskId'")
        }
    }
}
