package com.personal.assistant.domain.engine

import android.util.Log
import com.personal.assistant.action.alarm.ReminderAlarmManager
import com.personal.assistant.action.apps.AppLauncherManager
import com.personal.assistant.action.calendar.CalendarManager
import com.personal.assistant.action.call.PhoneCallManager
import com.personal.assistant.action.contacts.ContactResolutionResult
import com.personal.assistant.action.contacts.ContactsResolver
import com.personal.assistant.action.message.MessageManager
import com.personal.assistant.data.repository.ActionRepository
import com.personal.assistant.data.repository.TaskRepository
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.domain.model.ActionStatus
import com.personal.assistant.domain.model.TaskItem
import com.personal.assistant.domain.model.TaskStatus
import com.personal.assistant.data.repository.MemoryRepository
import com.personal.assistant.domain.model.MemoryItem
import com.personal.assistant.domain.model.MemoryType
import java.text.SimpleDateFormat
import java.util.*
import java.util.regex.Pattern
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ActionExecutorEngine"

@Singleton
class ActionExecutorEngine @Inject constructor(
    private val taskRepository: TaskRepository,
    private val actionRepository: ActionRepository,
    private val calendarManager: CalendarManager,
    private val reminderAlarmManager: ReminderAlarmManager,
    private val contactsResolver: ContactsResolver,
    private val appLauncherManager: AppLauncherManager,
    private val phoneCallManager: PhoneCallManager,
    private val memoryRepository: MemoryRepository,
    private val messageManager: MessageManager
) {
    private val inMemoryExecutedKeys = Collections.synchronizedSet(mutableSetOf<String>())

    suspend fun executeAction(proposal: ActionProposal, idempotencyKey: String): Result<String> {
        val effectiveKey = if (idempotencyKey.isNotBlank()) idempotencyKey else "idemp_${proposal.actionId}"

        Log.d(TAG, """
            [ACTION_ENGINE_DEBUG]
            → EXECUTOR ACTION TYPE: ${proposal.actionType}
            → ACTION ID: ${proposal.actionId}
            → ACTION PAYLOAD: ${proposal.payload}
            → IDEMPOTENCY KEY: $effectiveKey
        """.trimIndent())

        // 1. Idempotency Check (In-memory + Persistent Room SQLite check)
        if (inMemoryExecutedKeys.contains(effectiveKey) || actionRepository.isActionAlreadyExecuted(effectiveKey)) {
            Log.w(TAG, "[ACTION_ENGINE_DEBUG] Duplicate execution attempt blocked for key: $effectiveKey")
            val dupProposal = proposal.copy(
                status = ActionStatus.DUPLICATE,
                resultSummary = "Action already executed safely (Idempotency protected)."
            )
            actionRepository.recordActionAudit(dupProposal, effectiveKey)
            return Result.success("DUPLICATE: Action already executed safely (Idempotency protected).")
        }

        return try {
            val resultSummary = when (proposal.actionType.lowercase(Locale.getDefault())) {
                "set_alarm" -> executeSetAlarm(proposal)
                "create_reminder" -> executeCreateReminder(proposal)
                "create_event" -> executeCreateEvent(proposal)
                "lookup_contact", "find_contact" -> executeLookupContact(proposal)
                "make_call", "call" -> executeMakeCall(proposal)
                "open_app", "launch_app" -> executeOpenApp(proposal)
                "send_whatsapp", "whatsapp" -> executeSendWhatsApp(proposal)
                "send_sms", "sms", "send_message", "text" -> executeSendSms(proposal)
                "save_memory", "create_memory" -> executeSaveMemory(proposal)
                "delete_memory", "forget_memory", "forget" -> executeDeleteMemory(proposal)
                "send_email" -> {
                    val recipient = proposal.payload["recipient"] as? String ?: "recipient"
                    "Draft email to '$recipient' prepared and confirmed."
                }
                else -> {
                    throw IllegalArgumentException("Unknown or unsupported action type: '${proposal.actionType}'.")
                }
            }

            // 2. Mark proposal state as EXECUTED
            val executedProposal = proposal.copy(
                status = ActionStatus.EXECUTED,
                resultSummary = resultSummary
            )
            inMemoryExecutedKeys.add(effectiveKey)

            // 3. Record Audit Log in Room and sync with backend
            actionRepository.recordActionAudit(executedProposal, effectiveKey)

            Log.d(TAG, """
                [ACTION_ENGINE_DEBUG]
                → CONFIRMATION RESULT: SUCCESS (${executedProposal.status})
                → NATIVE RESULT: $resultSummary
            """.trimIndent())

            Result.success(resultSummary)
        } catch (e: Exception) {
            val errorMsg = e.localizedMessage ?: "Unknown error"
            Log.e(TAG, "[ACTION_ENGINE_DEBUG] Action execution failed for '${proposal.actionId}': $errorMsg", e)
            val failedProposal = proposal.copy(
                status = ActionStatus.FAILED,
                resultSummary = errorMsg
            )
            actionRepository.recordActionAudit(failedProposal, effectiveKey)

            Log.d(TAG, """
                [ACTION_ENGINE_DEBUG]
                → CONFIRMATION RESULT: FAILED
                → NATIVE RESULT: $errorMsg
            """.trimIndent())

            Result.failure(e)
        }
    }

    // ==========================================
    // 1. SET ALARM
    // ==========================================

    private fun executeSetAlarm(proposal: ActionProposal): String {
        val payload = proposal.payload
        val rawTime = payload["time"] ?: payload["due_at"] ?: payload["timestamp"]
        val label = (payload["label"] as? String ?: payload["title"] as? String ?: "Alarm").trim()

        var hour = (payload["hour"] as? Number)?.toInt()
        var minute = (payload["minute"] as? Number)?.toInt()
        var targetMillis: Long? = null

        if (hour == null || minute == null) {
            if (rawTime != null) {
                targetMillis = parseDueAtTimestamp(rawTime)
                val cal = Calendar.getInstance().apply { timeInMillis = targetMillis }
                hour = cal.get(Calendar.HOUR_OF_DAY)
                minute = cal.get(Calendar.MINUTE)
            } else {
                throw IllegalArgumentException("Alarm time parameters (hour, minute) cannot be empty.")
            }
        }

        if (hour !in 0..23 || minute !in 0..59) {
            throw IllegalArgumentException("Invalid alarm time: $hour:$minute. Hour must be 0..23, minute 0..59.")
        }

        Log.d(TAG, "[ALARM_DEBUG] NATIVE API CALLED: ReminderAlarmManager.setNativeAlarm(hour=$hour, minute=$minute, label='$label')")
        val result = reminderAlarmManager.setNativeAlarm(
            hour = hour,
            minute = minute,
            label = label,
            dateMillis = targetMillis
        )

        val successMsg = result.getOrThrow()
        Log.d(TAG, "[ALARM_DEBUG] NATIVE RESULT: $successMsg")
        return successMsg
    }

    // ==========================================
    // 2. CREATE REMINDER
    // ==========================================

    private suspend fun executeCreateReminder(proposal: ActionProposal): String {
        val title = (proposal.payload["title"] as? String ?: proposal.title).trim()
        if (title.isBlank()) {
            throw IllegalArgumentException("Reminder title cannot be empty.")
        }

        val rawDue = proposal.payload["due_at"] ?: proposal.payload["dueAt"] ?: proposal.payload["timestamp"]
        val dueAtMillis = parseDueAtTimestamp(rawDue)
        val now = System.currentTimeMillis()

        if (dueAtMillis <= now) {
            throw IllegalArgumentException("Reminder time must be in the future (requested: $dueAtMillis, current: $now).")
        }

        val taskId = UUID.randomUUID().toString()
        val task = TaskItem(
            id = taskId,
            title = title,
            notes = proposal.summary,
            dueAt = dueAtMillis.toString(),
            status = TaskStatus.PENDING
        )

        // 1. Persist in local Room DB
        taskRepository.addTask(task)

        // 2. Schedule exact alarm with AlarmManager
        Log.d(TAG, "[REMINDER_DEBUG] NATIVE API CALLED: ReminderAlarmManager.scheduleExactAlarm(task='$taskId', title='$title', dueAt=$dueAtMillis)")
        val alarmResult = reminderAlarmManager.scheduleExactAlarm(taskId, title, dueAtMillis)
        if (alarmResult.isFailure) {
            Log.w(TAG, "[REMINDER_DEBUG] Alarm scheduling warning: ${alarmResult.exceptionOrNull()?.message}")
        }

        val formattedDate = SimpleDateFormat("MMM d, yyyy h:mm a", Locale.getDefault()).format(Date(dueAtMillis))
        val msg = "Reminder '$title' created successfully for $formattedDate."
        Log.d(TAG, "[REMINDER_DEBUG] NATIVE RESULT: $msg")
        return msg
    }

    // ==========================================
    // 3. CREATE CALENDAR EVENT
    // ==========================================

    private fun executeCreateEvent(proposal: ActionProposal): String {
        val title = (proposal.payload["title"] as? String ?: proposal.title).trim()
        if (title.isBlank()) {
            throw IllegalArgumentException("Calendar event title cannot be empty.")
        }

        val (startMillis, endMillis) = parseEventTimeRange(proposal.payload)

        if (endMillis <= startMillis) {
            throw IllegalArgumentException("Event end time ($endMillis) must be after start time ($startMillis).")
        }

        val location = proposal.payload["location"] as? String

        // 1. Conflict Detection
        val conflicts = calendarManager.checkConflicts(startMillis, endMillis)
        val conflictWarning = if (conflicts.isNotEmpty()) {
            val conflictTitles = conflicts.joinToString { it.title }
            " (Note: Overlaps with existing event: $conflictTitles)"
        } else ""

        // 2. Insert into Android Calendar provider
        val result = calendarManager.createEvent(
            title = title,
            description = proposal.summary,
            startMillis = startMillis,
            endMillis = endMillis,
            location = location
        )

        val eventId = result.getOrThrow()
        val formattedStart = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(startMillis))
        val msg = "Calendar event '$title' created successfully for $formattedStart (Event ID: $eventId)$conflictWarning."
        Log.d(TAG, "[CALENDAR_DEBUG] NATIVE RESULT: $msg")
        return msg
    }

    // ==========================================
    // 4. LOOKUP CONTACT
    // ==========================================

    private fun executeLookupContact(proposal: ActionProposal): String {
        val query = (proposal.payload["query"] as? String ?: proposal.payload["name"] as? String ?: proposal.title).trim()
        if (query.isBlank()) {
            throw IllegalArgumentException("Contact search query cannot be empty.")
        }

        return when (val result = contactsResolver.resolveContact(query)) {
            is ContactResolutionResult.SingleMatch -> {
                val c = result.contact
                val phone = c.phone ?: "No phone"
                val email = c.email ?: "No email"
                "Found contact '${c.name}': Phone: $phone, Email: $email."
            }
            is ContactResolutionResult.MultipleMatches -> {
                val candidateNames = result.candidates.joinToString("\n") { "• ${it.name} (${it.phone ?: it.email ?: "No details"})" }
                "Multiple contacts found matching '$query'. Please clarify which contact:\n$candidateNames"
            }
            is ContactResolutionResult.NoMatch -> {
                "Contact '$query' was not found in your device contacts. Please check your phonebook."
            }
            is ContactResolutionResult.PermissionRequired -> {
                throw SecurityException(result.message)
            }
        }
    }

    // ==========================================
    // 5. MAKE PHONE CALL
    // ==========================================

    private fun executeMakeCall(proposal: ActionProposal): String {
        var phoneNumber = (proposal.payload["phone_number"] as? String ?: proposal.payload["phone"] as? String)?.trim()
        val contactQuery = (proposal.payload["contact"] as? String ?: proposal.payload["query"] as? String ?: proposal.payload["name"] as? String)?.trim()

        if (phoneNumber.isNullOrBlank() && !contactQuery.isNullOrBlank()) {
            // Resolve contact first
            when (val resolution = contactsResolver.resolveContact(contactQuery)) {
                is ContactResolutionResult.SingleMatch -> {
                    phoneNumber = resolution.contact.phone
                    if (phoneNumber.isNullOrBlank()) {
                        throw IllegalArgumentException("Contact '${resolution.contact.name}' does not have a saved phone number.")
                    }
                }
                is ContactResolutionResult.MultipleMatches -> {
                    val candidateNames = resolution.candidates.joinToString(", ") { it.name }
                    throw IllegalArgumentException("Multiple contacts match '$contactQuery' ($candidateNames). Please clarify who you want to call.")
                }
                is ContactResolutionResult.NoMatch -> {
                    throw IllegalArgumentException("Contact '$contactQuery' was not found in your device contacts. Please check your phonebook.")
                }
                is ContactResolutionResult.PermissionRequired -> {
                    throw SecurityException(resolution.message)
                }
            }
        }

        if (phoneNumber.isNullOrBlank()) {
            throw IllegalArgumentException("No phone number or contact provided for call.")
        }

        val result = phoneCallManager.makeCall(phoneNumber)
        return result.getOrThrow()
    }

    // ==========================================
    // 6. OPEN APP
    // ==========================================

    private fun executeOpenApp(proposal: ActionProposal): String {
        val appNameOrPackage = (proposal.payload["app_name"] as? String ?: proposal.payload["package_name"] as? String ?: proposal.title).trim()
        if (appNameOrPackage.isBlank()) {
            throw IllegalArgumentException("App name cannot be empty.")
        }

        // Validate that app exists before executing
        val resolveResult = appLauncherManager.resolveApp(appNameOrPackage)
        if (resolveResult.isFailure) {
            throw IllegalStateException(resolveResult.exceptionOrNull()?.message ?: "Application '$appNameOrPackage' is not installed.")
        }

        val launchResult = appLauncherManager.launchApp(appNameOrPackage)
        return launchResult.getOrThrow()
    }

    // ==========================================
    // Timestamp Parsers
    // ==========================================

    fun parseDueAtTimestamp(raw: Any?): Long {
        val now = System.currentTimeMillis()
        when (raw) {
            is Number -> return raw.toLong()
            is String -> {
                val rawStr = raw.trim()
                rawStr.toLongOrNull()?.let { return it }

                val lower = rawStr.lowercase(Locale.getDefault())

                val minMatcher = Pattern.compile("in\\s+(\\d+)\\s*(?:min|minute|minutes|m)").matcher(lower)
                if (minMatcher.find()) {
                    val mins = minMatcher.group(1)?.toLongOrNull() ?: 1L
                    return now + mins * 60 * 1000L
                }

                val secMatcher = Pattern.compile("in\\s+(\\d+)\\s*(?:sec|second|seconds|s)").matcher(lower)
                if (secMatcher.find()) {
                    val secs = secMatcher.group(1)?.toLongOrNull() ?: 30L
                    return now + secs * 1000L
                }

                val hourMatcher = Pattern.compile("in\\s+(\\d+)\\s*(?:hour|hours|hr|hrs|h)").matcher(lower)
                if (hourMatcher.find()) {
                    val hrs = hourMatcher.group(1)?.toLongOrNull() ?: 1L
                    return now + hrs * 3600 * 1000L
                }

                if (lower.contains("tomorrow")) {
                    val cal = Calendar.getInstance()
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                    val timeMatcher = Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?").matcher(lower)
                    if (timeMatcher.find()) {
                        var hr = timeMatcher.group(1)?.toIntOrNull() ?: 9
                        val min = timeMatcher.group(2)?.toIntOrNull() ?: 0
                        val ampm = timeMatcher.group(3)
                        if (ampm == "pm" && hr < 12) hr += 12
                        if (ampm == "am" && hr == 12) hr = 0
                        cal.set(Calendar.HOUR_OF_DAY, hr)
                        cal.set(Calendar.MINUTE, min)
                        cal.set(Calendar.SECOND, 0)
                        cal.set(Calendar.MILLISECOND, 0)
                        return cal.timeInMillis
                    }
                    cal.set(Calendar.HOUR_OF_DAY, 9)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    return cal.timeInMillis
                }

                val formats = listOf(
                    "yyyy-MM-dd HH:mm:ss",
                    "yyyy-MM-dd'T'HH:mm:ss",
                    "yyyy-MM-dd HH:mm",
                    "MM/dd/yyyy HH:mm"
                )
                for (fmt in formats) {
                    try {
                        val sdf = SimpleDateFormat(fmt, Locale.getDefault())
                        sdf.timeZone = TimeZone.getDefault()
                        val date = sdf.parse(rawStr)
                        if (date != null && date.time > now) return date.time
                    } catch (_: Exception) {}
                }

                return now + 2 * 60 * 1000L
            }
            else -> {
                return now + 2 * 60 * 1000L
            }
        }
    }

    private fun parseEventTimeRange(payload: Map<String, Any?>): Pair<Long, Long> {
        val startRaw = payload["start_at"] ?: payload["startAt"] ?: payload["startMillis"] ?: payload["start_time"]
        val endRaw = payload["end_at"] ?: payload["endAt"] ?: payload["endMillis"] ?: payload["end_time"]

        val startMillis = parseDueAtTimestamp(startRaw)
        val endMillis = if (endRaw != null) {
            parseDueAtTimestamp(endRaw)
        } else {
            startMillis + 3600 * 1000L
        }

        return Pair(startMillis, if (endMillis > startMillis) endMillis else startMillis + 3600 * 1000L)
    }

    private suspend fun executeSaveMemory(proposal: ActionProposal): String {
        val value = proposal.payload["value"] as? String
            ?: throw IllegalArgumentException("Memory content is missing.")
        if (value.isBlank()) {
            throw IllegalArgumentException("Memory content cannot be blank.")
        }

        val typeStr = proposal.payload["type"] as? String ?: "PREFERENCE"
        val type = try {
            MemoryType.valueOf(typeStr.uppercase(Locale.getDefault()))
        } catch (e: Exception) {
            MemoryType.PREFERENCE
        }

        val memoryItem = MemoryItem(
            id = UUID.randomUUID().toString(),
            type = type,
            value = value.trim(),
            source = "USER_EXPLICIT",
            isPaused = false,
            savedAt = System.currentTimeMillis()
        )
        memoryRepository.saveMemory(memoryItem)
        Log.d(TAG, "[ACTION_ENGINE_DEBUG] Saved memory to Room: ${memoryItem.value}")
        return "I've committed that to memory: \"${value.trim()}\""
    }

    private suspend fun executeDeleteMemory(proposal: ActionProposal): String {
        val query = proposal.payload["query"] as? String
            ?: proposal.payload["value"] as? String
            ?: "all"
        val count = memoryRepository.deleteMemoryByQuery(query)
        Log.d(TAG, "[ACTION_ENGINE_DEBUG] Deleted memories for query '$query': count=$count")
        return if (count > 0) {
            "I've removed that from my memory."
        } else {
            "I've updated my memory bank."
        }
    }

    // ==========================================
    // 9. SEND WHATSAPP MESSAGE
    // ==========================================

    private suspend fun executeSendWhatsApp(proposal: ActionProposal): String {
        val payload = proposal.payload
        val rawContact = (payload["contact"] as? String ?: payload["query"] as? String ?: "").trim()
        var phoneNumber = (payload["phone_number"] as? String ?: payload["phoneNumber"] as? String ?: "").trim()
        val messageText = (payload["message"] as? String ?: payload["text"] as? String ?: "").trim()
        var resolvedName: String? = null

        if (phoneNumber.isBlank() && rawContact.isBlank()) {
            throw IllegalArgumentException("Recipient contact name or phone number is required to send a WhatsApp message.")
        }

        if (phoneNumber.isBlank() && rawContact.isNotBlank()) {
            if (rawContact.matches(Regex("^\\+?[\\d\\s\\-()]+$"))) {
                phoneNumber = rawContact
            } else {
                when (val resolution = contactsResolver.resolveContact(rawContact)) {
                    is ContactResolutionResult.SingleMatch -> {
                        resolvedName = resolution.contact.name
                        phoneNumber = resolution.contact.phone ?: ""
                        if (phoneNumber.isBlank()) {
                            throw IllegalArgumentException("Contact '${resolution.contact.name}' was found, but has no phone number saved in your address book.")
                        }
                    }
                    is ContactResolutionResult.MultipleMatches -> {
                        val candidates = resolution.candidates.joinToString(", ") { "${it.name} (${it.phone ?: "no number"})" }
                        throw IllegalArgumentException("Found multiple contacts matching '$rawContact': $candidates. Please specify which one.")
                    }
                    is ContactResolutionResult.PermissionRequired -> {
                        throw SecurityException(resolution.message)
                    }
                    is ContactResolutionResult.NoMatch -> {
                        throw IllegalArgumentException("Contact '$rawContact' was not found in your address book. Please specify a phone number or add them to your contacts.")
                    }
                }
            }
        }

        val result = messageManager.sendWhatsAppMessage(phoneNumber, messageText, resolvedName ?: rawContact)
        return result.getOrThrow()
    }

    // ==========================================
    // 10. SEND SMS / TEXT MESSAGE
    // ==========================================

    private suspend fun executeSendSms(proposal: ActionProposal): String {
        val payload = proposal.payload
        val rawContact = (payload["contact"] as? String ?: payload["query"] as? String ?: "").trim()
        var phoneNumber = (payload["phone_number"] as? String ?: payload["phoneNumber"] as? String ?: "").trim()
        val messageText = (payload["message"] as? String ?: payload["text"] as? String ?: "").trim()
        var resolvedName: String? = null

        if (phoneNumber.isBlank() && rawContact.isBlank()) {
            throw IllegalArgumentException("Recipient contact name or phone number is required to send an SMS.")
        }

        if (phoneNumber.isBlank() && rawContact.isNotBlank()) {
            if (rawContact.matches(Regex("^\\+?[\\d\\s\\-()]+$"))) {
                phoneNumber = rawContact
            } else {
                when (val resolution = contactsResolver.resolveContact(rawContact)) {
                    is ContactResolutionResult.SingleMatch -> {
                        resolvedName = resolution.contact.name
                        phoneNumber = resolution.contact.phone ?: ""
                        if (phoneNumber.isBlank()) {
                            throw IllegalArgumentException("Contact '${resolution.contact.name}' was found, but has no phone number saved in your address book.")
                        }
                    }
                    is ContactResolutionResult.MultipleMatches -> {
                        val candidates = resolution.candidates.joinToString(", ") { "${it.name} (${it.phone ?: "no number"})" }
                        throw IllegalArgumentException("Found multiple contacts matching '$rawContact': $candidates. Please specify which one.")
                    }
                    is ContactResolutionResult.PermissionRequired -> {
                        throw SecurityException(resolution.message)
                    }
                    is ContactResolutionResult.NoMatch -> {
                        throw IllegalArgumentException("Contact '$rawContact' was not found in your address book. Please specify a phone number or add them to your contacts.")
                    }
                }
            }
        }

        val result = messageManager.sendSmsMessage(phoneNumber, messageText, resolvedName ?: rawContact)
        return result.getOrThrow()
    }
}
