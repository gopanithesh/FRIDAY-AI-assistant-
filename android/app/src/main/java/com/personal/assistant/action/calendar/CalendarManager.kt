package com.personal.assistant.action.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "CalendarManager"

data class CalendarAccountInfo(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val isPrimary: Boolean,
    val isWritable: Boolean
)

data class CalendarEventItem(
    val id: Long,
    val title: String,
    val description: String?,
    val startMillis: Long,
    val endMillis: Long,
    val location: String?
)

interface CalendarManager {
    fun hasCalendarPermissions(): Boolean
    fun getAvailableCalendars(): List<CalendarAccountInfo>
    fun getPrimaryCalendarId(): Long?
    fun getUpcomingEvents(startMillis: Long, endMillis: Long): List<CalendarEventItem>
    fun checkConflicts(startMillis: Long, endMillis: Long): List<CalendarEventItem>
    fun createEvent(
        title: String,
        description: String?,
        startMillis: Long,
        endMillis: Long,
        location: String?,
        calendarIdOverride: Long? = null
    ): Result<Long>
    fun deleteEvent(eventId: Long): Result<Unit>
}

/**
 * CalendarManagerImpl provides fast, deterministic, permission-guarded access to Android CalendarContract.
 */
@Singleton
class CalendarManagerImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : CalendarManager {

    @Volatile
    private var cachedPrimaryCalendarId: Long? = null

    override fun hasCalendarPermissions(): Boolean {
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    override fun getAvailableCalendars(): List<CalendarAccountInfo> {
        if (!hasCalendarPermissions()) {
            Log.w(TAG, "[CALENDAR_DEBUG] READ_CALENDAR permission missing.")
            return emptyList()
        }

        val calendars = mutableListOf<CalendarAccountInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars._ID} ASC"
            )

            if (cursor != null) {
                val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accNameIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val accTypeIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_TYPE)
                val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
                val accessIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else 0L
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "Default Calendar" else "Default Calendar"
                    val accName = if (accNameIdx >= 0) cursor.getString(accNameIdx) ?: "Local" else "Local"
                    val accType = if (accTypeIdx >= 0) cursor.getString(accTypeIdx) ?: "local" else "local"
                    val isPrimary = if (primaryIdx >= 0) cursor.getInt(primaryIdx) == 1 else false
                    val accessLevel = if (accessIdx >= 0) cursor.getInt(accessIdx) else 0
                    val isWritable = accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR

                    val calInfo = CalendarAccountInfo(
                        id = id,
                        displayName = name,
                        accountName = accName,
                        accountType = accType,
                        isPrimary = isPrimary,
                        isWritable = isWritable
                    )
                    calendars.add(calInfo)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "[CALENDAR_DEBUG] Error enumerating calendars", e)
        } finally {
            cursor?.close()
        }

        return calendars
    }

    override fun getPrimaryCalendarId(): Long? {
        cachedPrimaryCalendarId?.let { return it }

        val calendars = getAvailableCalendars()
        if (calendars.isEmpty()) return null

        // 1. Google Account calendar (excluding read-only holidays/birthdays)
        val googleCalendar = calendars.firstOrNull {
            it.isWritable &&
            it.accountType.contains("google", ignoreCase = true) &&
            !it.displayName.contains("holiday", ignoreCase = true) &&
            !it.displayName.contains("birthday", ignoreCase = true)
        }
        if (googleCalendar != null) {
            cachedPrimaryCalendarId = googleCalendar.id
            return googleCalendar.id
        }

        // 2. Primary calendar marked as writable
        val primaryCalendar = calendars.firstOrNull { it.isWritable && it.isPrimary }
        if (primaryCalendar != null) {
            cachedPrimaryCalendarId = primaryCalendar.id
            return primaryCalendar.id
        }

        // 3. First writable calendar
        val firstWritable = calendars.firstOrNull { it.isWritable }
        if (firstWritable != null) {
            cachedPrimaryCalendarId = firstWritable.id
            return firstWritable.id
        }

        return null
    }

    override fun getUpcomingEvents(startMillis: Long, endMillis: Long): List<CalendarEventItem> {
        if (!hasCalendarPermissions()) return emptyList()

        val events = mutableListOf<CalendarEventItem>()
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, startMillis)
        ContentUris.appendId(builder, endMillis)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END
        )

        var cursor: Cursor? = null
        try {
            cursor = context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                CalendarContract.Instances.BEGIN + " ASC"
            )

            if (cursor != null) {
                val idIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else 0L
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx) ?: "Event" else "Event"
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else startMillis
                    val end = if (endIdx >= 0) cursor.getLong(endIdx) else endMillis

                    events.add(CalendarEventItem(id, title, null, begin, end, null))
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "[CALENDAR_DEBUG] Conflict query warning: ${e.message}")
        } finally {
            cursor?.close()
        }

        return events
    }

    override fun checkConflicts(startMillis: Long, endMillis: Long): List<CalendarEventItem> {
        return getUpcomingEvents(startMillis, endMillis)
    }

    override fun createEvent(
        title: String,
        description: String?,
        startMillis: Long,
        endMillis: Long,
        location: String?,
        calendarIdOverride: Long?
    ): Result<Long> {
        Log.d(TAG, "[CALENDAR_DEBUG] NATIVE API CALLED: createEvent('$title', start=$startMillis, end=$endMillis)")

        if (title.isBlank()) {
            return Result.failure(IllegalArgumentException("Event title cannot be blank."))
        }
        if (endMillis <= startMillis) {
            return Result.failure(IllegalArgumentException("Event end time must be after start time."))
        }
        if (!hasCalendarPermissions()) {
            return Result.failure(SecurityException("Calendar permissions (READ_CALENDAR / WRITE_CALENDAR) not granted."))
        }

        val calendarId = calendarIdOverride ?: getPrimaryCalendarId()
            ?: return Result.failure(IllegalStateException("No writable calendar found on device. Please ensure a Google Calendar or local account is configured."))
        val timeZone = TimeZone.getDefault().id

        val values = ContentValues().apply {
            put(CalendarContract.Events.CALENDAR_ID, calendarId)
            put(CalendarContract.Events.TITLE, title.trim())
            put(CalendarContract.Events.DESCRIPTION, description?.trim())
            put(CalendarContract.Events.DTSTART, startMillis)
            put(CalendarContract.Events.DTEND, endMillis)
            put(CalendarContract.Events.EVENT_TIMEZONE, timeZone)
            if (!location.isNullOrBlank()) {
                put(CalendarContract.Events.EVENT_LOCATION, location.trim())
            }
            put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CONFIRMED)
        }

        return try {
            val uri: Uri? = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            if (uri != null) {
                val eventId = ContentUris.parseId(uri)
                Log.d(TAG, "[CALENDAR_DEBUG] NATIVE RESULT: Inserted event '$title' -> Event ID: $eventId (Calendar ID: $calendarId)")
                Result.success(eventId)
            } else {
                Result.failure(IllegalStateException("Failed to insert event into Calendar provider."))
            }
        } catch (e: Exception) {
            Log.e(TAG, "[CALENDAR_DEBUG] Exception inserting calendar event", e)
            Result.failure(e)
        }
    }

    override fun deleteEvent(eventId: Long): Result<Unit> {
        if (!hasCalendarPermissions()) {
            return Result.failure(SecurityException("Calendar permissions not granted."))
        }

        val deleteUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        return try {
            val rows = context.contentResolver.delete(deleteUri, null, null)
            if (rows > 0) Result.success(Unit)
            else Result.failure(IllegalStateException("Event with ID $eventId not found."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
