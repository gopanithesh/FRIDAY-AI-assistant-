package com.personal.assistant.action

import com.personal.assistant.action.alarm.ReminderAlarmManager
import com.personal.assistant.action.apps.AppLauncherManager
import com.personal.assistant.action.calendar.CalendarEventItem
import com.personal.assistant.action.calendar.CalendarManager
import com.personal.assistant.action.call.PhoneCallManager
import com.personal.assistant.action.contacts.ContactCandidate
import com.personal.assistant.action.contacts.ContactResolutionResult
import com.personal.assistant.action.contacts.ContactsResolver
import com.personal.assistant.data.local.dao.ActionAuditDao
import com.personal.assistant.data.local.dao.TaskDao
import com.personal.assistant.data.local.entities.ActionAuditEntity
import com.personal.assistant.data.local.entities.TaskEntity
import com.personal.assistant.data.repository.ActionRepository
import com.personal.assistant.data.repository.MemoryRepository
import com.personal.assistant.data.repository.TaskRepository
import com.personal.assistant.domain.engine.ActionExecutorEngine
import com.personal.assistant.domain.model.ActionProposal
import com.personal.assistant.domain.model.ActionStatus
import com.personal.assistant.domain.model.TaskItem
import dagger.Lazy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ActionExecutorEngineTest {

    private val executedKeys = mutableSetOf<String>()
    private val recordedAudits = mutableListOf<ActionProposal>()
    private val scheduledAlarms = mutableListOf<Triple<String, String, Long>>()
    private val addedTasks = mutableListOf<TaskItem>()
    private val launchedApps = mutableListOf<String>()
    private val placedCalls = mutableListOf<String>()

    private val fakeTaskDao = object : TaskDao {
        override fun getAllTasks() = flowOf(emptyList<TaskEntity>())
        override suspend fun insertTask(task: TaskEntity) {}
        override suspend fun insertTasks(tasks: List<TaskEntity>) {}
        override suspend fun updateTaskStatus(taskId: String, status: String) {}
        override suspend fun deleteTask(taskId: String) {}
        override suspend fun getUnsyncedTasks() = emptyList<TaskEntity>()
        override suspend fun markAsSynced(taskId: String) {}
    }

    private val fakeTaskRepository = object : TaskRepository(fakeTaskDao) {
        override suspend fun addTask(task: TaskItem) {
            addedTasks.add(task)
        }
    }

    private val fakeActionAuditDao = object : ActionAuditDao {
        override fun getAllActionAudits() = flowOf(emptyList<ActionAuditEntity>())
        override suspend fun insertActionAudit(audit: ActionAuditEntity) {}
        override suspend fun getExecutedAuditByIdempotencyKey(idempotencyKey: String): ActionAuditEntity? = null
        override suspend fun getAuditById(id: String): ActionAuditEntity? = null
    }

    private val fakeActionRepo = object : ActionRepository(
        fakeActionAuditDao,
        Lazy { throw NotImplementedError() },
        Lazy { throw NotImplementedError() }
    ) {
        override suspend fun isActionAlreadyExecuted(idempotencyKey: String): Boolean {
            return executedKeys.contains(idempotencyKey)
        }

        override suspend fun recordActionAudit(proposal: ActionProposal, idempotencyKey: String?) {
            recordedAudits.add(proposal)
            if (proposal.status == ActionStatus.EXECUTED) {
                idempotencyKey?.let { executedKeys.add(it) }
            }
        }
    }

    private var calendarCreateResult: Result<Long> = Result.success(101L)
    private val fakeCalendarManager = object : CalendarManager {
        override fun hasCalendarPermissions() = true
        override fun getAvailableCalendars() = emptyList<com.personal.assistant.action.calendar.CalendarAccountInfo>()
        override fun getPrimaryCalendarId() = 1L
        override fun getUpcomingEvents(startMillis: Long, endMillis: Long) = emptyList<CalendarEventItem>()
        override fun checkConflicts(startMillis: Long, endMillis: Long) = emptyList<CalendarEventItem>()
        override fun createEvent(title: String, description: String?, startMillis: Long, endMillis: Long, location: String?, calendarIdOverride: Long?): Result<Long> {
            if (endMillis <= startMillis) return Result.failure(IllegalArgumentException("End must be after start"))
            return calendarCreateResult
        }
        override fun deleteEvent(eventId: Long) = Result.success(Unit)
    }

    private val fakeAlarmManager = object : ReminderAlarmManager {
        override fun canScheduleExactAlarms() = true
        override fun scheduleExactAlarm(taskId: String, title: String, dueAtMillis: Long): Result<Unit> {
            if (dueAtMillis <= System.currentTimeMillis()) {
                return Result.failure(IllegalArgumentException("Cannot schedule in the past"))
            }
            scheduledAlarms.add(Triple(taskId, title, dueAtMillis))
            return Result.success(Unit)
        }
        override fun setNativeAlarm(hour: Int, minute: Int, label: String, dateMillis: Long?): Result<String> {
            if (hour !in 0..23 || minute !in 0..59) {
                return Result.failure(IllegalArgumentException("Invalid alarm time"))
            }
            val ampm = if (hour >= 12) "PM" else "AM"
            val h = if (hour % 12 == 0) 12 else hour % 12
            val min = String.format("%02d", minute)
            return Result.success("Alarm set for $h:$min $ampm ($label).")
        }
        override fun cancelAlarm(taskId: String) {}
    }

    private var contactsQueryResult: ContactResolutionResult = ContactResolutionResult.NoMatch("")
    private val fakeContactsResolver = object : ContactsResolver {
        override fun hasContactsPermission() = true
        override fun resolveContact(query: String): ContactResolutionResult = contactsQueryResult
    }

    private val fakeAppLauncher = object : AppLauncherManager {
        override fun resolveApp(appNameOrPackage: String): Result<String> {
            val q = appNameOrPackage.lowercase()
            return if (q == "youtube" || q == "whatsapp" || q == "chrome" || q == "settings") {
                Result.success(appNameOrPackage.capitalize())
            } else {
                Result.failure(IllegalStateException("App '$appNameOrPackage' not installed."))
            }
        }

        override fun launchApp(appNameOrPackage: String): Result<String> {
            val res = resolveApp(appNameOrPackage)
            return if (res.isSuccess) {
                launchedApps.add(appNameOrPackage)
                Result.success("Opening ${res.getOrNull()}...")
            } else {
                Result.failure(res.exceptionOrNull() ?: IllegalStateException("Not found"))
            }
        }
    }

    private val fakePhoneCallManager = object : PhoneCallManager {
        override fun hasCallPermission() = true
        override fun makeCall(phoneNumber: String): Result<String> {
            placedCalls.add(phoneNumber)
            return Result.success("Calling ${maskPhoneNumber(phoneNumber)}...")
        }
        override fun maskPhoneNumber(phoneNumber: String): String {
            return if (phoneNumber.length > 4) "****" + phoneNumber.takeLast(4) else phoneNumber
        }
    }

    private val savedMemories = mutableListOf<com.personal.assistant.domain.model.MemoryItem>()
    private val fakeMemoryDao = object : com.personal.assistant.data.local.dao.MemoryDao {
        override fun getAllMemories() = flowOf(emptyList<com.personal.assistant.data.local.entities.MemoryEntity>())
        override suspend fun insertMemory(memory: com.personal.assistant.data.local.entities.MemoryEntity) {}
        override suspend fun getAllMemoriesDirect() = emptyList<com.personal.assistant.data.local.entities.MemoryEntity>()
        override suspend fun deleteMemory(memoryId: String) {}
        override suspend fun deleteMemoriesByKeyword(keyword: String): Int = 1
        override suspend fun deleteAllMemories(): Int = 1
    }
    private val fakeMemoryRepository = object : MemoryRepository(fakeMemoryDao) {
        override suspend fun saveMemory(memory: com.personal.assistant.domain.model.MemoryItem) {
            savedMemories.add(memory)
        }
        override suspend fun deleteMemoryByQuery(query: String): Int {
            val count = savedMemories.size
            savedMemories.clear()
            return count
        }
    }

    private val sentWhatsApp = mutableListOf<Triple<String, String, String?>>()
    private val sentSms = mutableListOf<Triple<String, String, String?>>()
    private var isWhatsAppInstalledMock = true
    private var isSmsAvailableMock = true

    private val fakeMessageManager = object : com.personal.assistant.action.message.MessageManager {
        override fun isWhatsAppInstalled() = isWhatsAppInstalledMock
        override fun isSmsAvailable() = isSmsAvailableMock

        override fun sendWhatsAppMessage(phoneNumber: String, messageText: String, recipientName: String?): Result<String> {
            if (!isWhatsAppInstalledMock) {
                return Result.failure(IllegalStateException("WhatsApp is not installed on this device."))
            }
            sentWhatsApp.add(Triple(phoneNumber, messageText, recipientName))
            return Result.success("Opened WhatsApp chat for '${recipientName ?: phoneNumber}' with your pre-filled message. (Tap Send in WhatsApp to deliver)")
        }

        override fun sendSmsMessage(phoneNumber: String, messageText: String, recipientName: String?): Result<String> {
            if (!isSmsAvailableMock) {
                return Result.failure(IllegalStateException("No SMS messaging application is available on this device."))
            }
            sentSms.add(Triple(phoneNumber, messageText, recipientName))
            return Result.success("Opened SMS composer for '${recipientName ?: phoneNumber}' with your pre-filled text. (Tap Send in SMS app to deliver)")
        }
    }

    private lateinit var executorEngine: ActionExecutorEngine

    @Before
    fun setUp() {
        executedKeys.clear()
        recordedAudits.clear()
        scheduledAlarms.clear()
        addedTasks.clear()
        launchedApps.clear()
        placedCalls.clear()
        savedMemories.clear()
        sentWhatsApp.clear()
        sentSms.clear()
        isWhatsAppInstalledMock = true
        isSmsAvailableMock = true
        contactsQueryResult = ContactResolutionResult.NoMatch("")

        executorEngine = ActionExecutorEngine(
            taskRepository = fakeTaskRepository,
            actionRepository = fakeActionRepo,
            calendarManager = fakeCalendarManager,
            reminderAlarmManager = fakeAlarmManager,
            contactsResolver = fakeContactsResolver,
            appLauncherManager = fakeAppLauncher,
            phoneCallManager = fakePhoneCallManager,
            memoryRepository = fakeMemoryRepository,
            messageManager = fakeMessageManager
        )
    }

    // 0.1 WHATSAPP & SMS TESTS
    @Test
    fun testSendWhatsAppSuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_wa_001",
            actionType = "send_whatsapp",
            title = "WhatsApp Alex",
            summary = "Send WhatsApp message to Alex",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Alex", "phone_number" to "+1234567890", "message" to "See you at 5"),
            accountOrTarget = "WhatsApp Messenger",
            sideEffects = listOf("Launch WhatsApp")
        )

        val result = executorEngine.executeAction(proposal, "idemp_wa_001")
        assertTrue(result.isSuccess)
        val summary = result.getOrNull() ?: ""
        assertTrue("Must say Opened, never 'Message sent'", summary.contains("Opened WhatsApp chat"))
        assertFalse("Must never claim message sent", summary.contains("Message sent"))
        assertEquals(1, sentWhatsApp.size)
        assertEquals("+1234567890", sentWhatsApp[0].first)
        assertEquals("See you at 5", sentWhatsApp[0].second)
    }

    @Test
    fun testSendWhatsAppWithContactLookup() = runBlocking {
        contactsQueryResult = ContactResolutionResult.SingleMatch(
            ContactCandidate("c1", "Rahul Sharma", "+919876543210", null)
        )

        val proposal = ActionProposal(
            actionId = "act_wa_002",
            actionType = "send_whatsapp",
            title = "WhatsApp Rahul",
            summary = "Send WhatsApp message to Rahul",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Rahul", "phone_number" to "", "message" to "I'll be 10 minutes late"),
            accountOrTarget = "WhatsApp Messenger",
            sideEffects = listOf("Launch WhatsApp")
        )

        val result = executorEngine.executeAction(proposal, "idemp_wa_002")
        assertTrue(result.isSuccess)
        assertEquals(1, sentWhatsApp.size)
        assertEquals("+919876543210", sentWhatsApp[0].first)
        assertEquals("I'll be 10 minutes late", sentWhatsApp[0].second)
        assertEquals("Rahul Sharma", sentWhatsApp[0].third)
    }

    @Test
    fun testSendWhatsAppAmbiguousContactFails() = runBlocking {
        contactsQueryResult = ContactResolutionResult.MultipleMatches(
            query = "Rahul",
            candidates = listOf(
                ContactCandidate("c1", "Rahul Sharma", "+919876543210", null),
                ContactCandidate("c2", "Rahul Verma", "+919876543211", null)
            )
        )

        val proposal = ActionProposal(
            actionId = "act_wa_ambig",
            actionType = "send_whatsapp",
            title = "WhatsApp Rahul",
            summary = "Send WhatsApp message to Rahul",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Rahul", "phone_number" to "", "message" to "Hey"),
            accountOrTarget = "WhatsApp Messenger",
            sideEffects = listOf("Launch WhatsApp")
        )

        val result = executorEngine.executeAction(proposal, "idemp_wa_ambig")
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()?.message ?: ""
        assertTrue(error.contains("multiple contacts matching 'Rahul'"))
        assertEquals(0, sentWhatsApp.size)
    }

    @Test
    fun testSendWhatsAppUnknownContactFails() = runBlocking {
        contactsQueryResult = ContactResolutionResult.NoMatch("Batman")

        val proposal = ActionProposal(
            actionId = "act_wa_unknown",
            actionType = "send_whatsapp",
            title = "WhatsApp Batman",
            summary = "Send WhatsApp message to Batman",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Batman", "phone_number" to "", "message" to "Hello"),
            accountOrTarget = "WhatsApp Messenger",
            sideEffects = listOf("Launch WhatsApp")
        )

        val result = executorEngine.executeAction(proposal, "idemp_wa_unknown")
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()?.message ?: ""
        assertTrue(error.contains("Contact 'Batman' was not found"))
        assertEquals(0, sentWhatsApp.size)
    }

    @Test
    fun testSendWhatsAppMissingRecipientFails() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_wa_missing_rec",
            actionType = "send_whatsapp",
            title = "WhatsApp",
            summary = "Send WhatsApp message",
            requiresConfirmation = true,
            payload = mapOf("contact" to "", "phone_number" to "", "message" to "Hello"),
            accountOrTarget = "WhatsApp Messenger",
            sideEffects = listOf("Launch WhatsApp")
        )

        val result = executorEngine.executeAction(proposal, "idemp_wa_missing_rec")
        assertTrue(result.isFailure)
        assertEquals(0, sentWhatsApp.size)
    }

    @Test
    fun testSendWhatsAppNotInstalledFails() = runBlocking {
        isWhatsAppInstalledMock = false

        val proposal = ActionProposal(
            actionId = "act_wa_not_inst",
            actionType = "send_whatsapp",
            title = "WhatsApp Alex",
            summary = "Send WhatsApp message to Alex",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Alex", "phone_number" to "+1234567890", "message" to "Hi"),
            accountOrTarget = "WhatsApp Messenger",
            sideEffects = listOf("Launch WhatsApp")
        )

        val result = executorEngine.executeAction(proposal, "idemp_wa_not_inst")
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()?.message ?: ""
        assertTrue(error.contains("WhatsApp is not installed"))
        assertEquals(0, sentWhatsApp.size)
    }

    @Test
    fun testSendSmsSuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_sms_001",
            actionType = "send_sms",
            title = "Text Mom",
            summary = "Send SMS to Mom",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Mom", "phone_number" to "+9876543210", "message" to "Arrived safely"),
            accountOrTarget = "SMS Telephony",
            sideEffects = listOf("Launch SMS")
        )

        val result = executorEngine.executeAction(proposal, "idemp_sms_001")
        assertTrue(result.isSuccess)
        val summary = result.getOrNull() ?: ""
        assertTrue(summary.contains("Opened SMS composer"))
        assertFalse(summary.contains("Message sent"))
        assertEquals(1, sentSms.size)
        assertEquals("+9876543210", sentSms[0].first)
        assertEquals("Arrived safely", sentSms[0].second)
    }

    @Test
    fun testSendSmsAppUnavailableFails() = runBlocking {
        isSmsAvailableMock = false

        val proposal = ActionProposal(
            actionId = "act_sms_unavail",
            actionType = "send_sms",
            title = "Text Mom",
            summary = "Send SMS to Mom",
            requiresConfirmation = true,
            payload = mapOf("contact" to "Mom", "phone_number" to "+9876543210", "message" to "Hi"),
            accountOrTarget = "SMS Telephony",
            sideEffects = listOf("Launch SMS")
        )

        val result = executorEngine.executeAction(proposal, "idemp_sms_unavail")
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()?.message ?: ""
        assertTrue(error.contains("No SMS messaging application is available"))
        assertEquals(0, sentSms.size)
    }

    // 0. MEMORY TESTS
    @Test
    fun testSaveMemorySuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_mem_001",
            actionType = "save_memory",
            title = "Save Memory: I prefer window seats",
            summary = "Store memory in long-term memory bank",
            payload = mapOf(
                "value" to "I prefer window seats",
                "type" to "PREFERENCE"
            ),
            accountOrTarget = "Local Encrypted Memory Bank",
            sideEffects = listOf("Persists preference"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_mem_001")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.contains("window seats") == true)
        assertEquals(1, savedMemories.size)
        assertEquals("I prefer window seats", savedMemories.first().value)
        assertTrue(recordedAudits.any { it.status == ActionStatus.EXECUTED })
    }

    @Test
    fun testDeleteMemorySuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_del_mem_001",
            actionType = "delete_memory",
            title = "Forget Memory",
            summary = "Remove matching item from memory",
            payload = mapOf("query" to "window seats"),
            accountOrTarget = "Local Encrypted Memory Bank",
            sideEffects = listOf("Removes memory"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_del_mem_001")
        assertTrue(result.isSuccess)
        assertTrue(recordedAudits.any { it.status == ActionStatus.EXECUTED })
    }

    // 1. SET ALARM TESTS
    @Test
    fun testSetAlarmValidationSuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_alarm_001",
            actionType = "set_alarm",
            title = "Set alarm for 7:00 AM",
            summary = "Set alarm at 7:00 AM",
            payload = mapOf(
                "hour" to 7,
                "minute" to 0,
                "label" to "Morning Wakeup"
            ),
            accountOrTarget = "Native Clock",
            sideEffects = listOf("Sets system alarm"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_alarm_001")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.contains("7:00 AM") == true)
        assertTrue(recordedAudits.any { it.status == ActionStatus.EXECUTED })
    }

    @Test
    fun testSetAlarmInvalidTimeFails() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_alarm_bad",
            actionType = "set_alarm",
            title = "Invalid Alarm",
            summary = "Invalid Alarm",
            payload = mapOf(
                "hour" to 25,
                "minute" to 70
            ),
            accountOrTarget = "Native Clock",
            sideEffects = emptyList(),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_alarm_bad")
        assertTrue(result.isFailure)
        assertTrue(recordedAudits.any { it.status == ActionStatus.FAILED })
    }

    // 2. CREATE REMINDER TESTS
    @Test
    fun testCreateReminderValidationSuccess() = runBlocking {
        val futureTime = System.currentTimeMillis() + 3600 * 1000L
        val proposal = ActionProposal(
            actionId = "act_rem_001",
            actionType = "create_reminder",
            title = "Workout Session",
            summary = "Reminder to workout",
            payload = mapOf(
                "title" to "Workout Session",
                "due_at" to futureTime
            ),
            accountOrTarget = "Local Device Notifications",
            sideEffects = listOf("Schedules exact alarm"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_act_rem_001")
        assertTrue("Execution must succeed", result.isSuccess)
        assertEquals(1, addedTasks.size)
        assertEquals(1, scheduledAlarms.size)
        assertTrue(recordedAudits.any { it.status == ActionStatus.EXECUTED })
    }

    @Test
    fun testCreateReminderRejectsPastTime() = runBlocking {
        val pastTime = System.currentTimeMillis() - 60 * 1000L
        val proposal = ActionProposal(
            actionId = "act_rem_past",
            actionType = "create_reminder",
            title = "Past Task",
            summary = "Past task",
            payload = mapOf(
                "title" to "Past Task",
                "due_at" to pastTime
            ),
            accountOrTarget = "Local Device Notifications",
            sideEffects = emptyList(),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_past")
        assertTrue("Execution must fail for past timestamp", result.isFailure)
        assertTrue(recordedAudits.any { it.status == ActionStatus.FAILED })
    }

    // 3. CREATE CALENDAR EVENT TESTS
    @Test
    fun testCreateCalendarEventValidationSuccess() = runBlocking {
        val start = System.currentTimeMillis() + 3600 * 1000L
        val end = start + 3600 * 1000L
        val proposal = ActionProposal(
            actionId = "act_cal_001",
            actionType = "create_event",
            title = "Team Standup",
            summary = "Daily team standup meeting",
            payload = mapOf(
                "title" to "Team Standup",
                "start_at" to start,
                "end_at" to end,
                "location" to "Conference Room B"
            ),
            accountOrTarget = "Primary Android Calendar Account",
            sideEffects = listOf("Creates external calendar event"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_cal_001")
        assertTrue("Calendar event execution must succeed", result.isSuccess)
        assertTrue("Summary should contain Event ID", result.getOrNull()?.contains("Event ID: 101") == true)
        assertTrue(recordedAudits.any { it.status == ActionStatus.EXECUTED })
    }

    // 4. LOOKUP CONTACT TESTS
    @Test
    fun testContactLookupSingleMatch() = runBlocking {
        contactsQueryResult = ContactResolutionResult.SingleMatch(
            ContactCandidate("c1", "Sarah Connor", "+1234567890", "sarah@example.com")
        )

        val proposal = ActionProposal(
            actionId = "act_cnt_single",
            actionType = "lookup_contact",
            title = "Find Sarah",
            summary = "Find Sarah",
            payload = mapOf("query" to "Sarah"),
            accountOrTarget = "Device Contacts",
            sideEffects = emptyList(),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_cnt_single")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.contains("Sarah Connor") == true)
    }

    @Test
    fun testContactLookupMultipleMatchesDoesNotGuess() = runBlocking {
        contactsQueryResult = ContactResolutionResult.MultipleMatches(
            "Alex",
            listOf(
                ContactCandidate("c1", "Alex Johnson", "+11111", null),
                ContactCandidate("c2", "Alex Smith", "+22222", null)
            )
        )

        val proposal = ActionProposal(
            actionId = "act_cnt_multi",
            actionType = "lookup_contact",
            title = "Find Alex",
            summary = "Find Alex",
            payload = mapOf("query" to "Alex"),
            accountOrTarget = "Device Contacts",
            sideEffects = emptyList(),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_cnt_multi")
        assertTrue(result.isSuccess)
        val text = result.getOrNull() ?: ""
        assertTrue("Must list Alex Johnson", text.contains("Alex Johnson"))
        assertTrue("Must list Alex Smith", text.contains("Alex Smith"))
        assertTrue("Must prompt clarification", text.contains("clarify"))
    }

    // 5. MAKE CALL TESTS
    @Test
    fun testMakeCallWithDirectNumberSuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_call_001",
            actionType = "make_call",
            title = "Call +1234567890",
            summary = "Call +1234567890",
            payload = mapOf("phone_number" to "+1234567890"),
            accountOrTarget = "Android Telephony",
            sideEffects = listOf("Initiates phone call"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_call_001")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.contains("****7890") == true)
        assertEquals(1, placedCalls.size)
    }

    @Test
    fun testMakeCallResolvesSingleContact() = runBlocking {
        contactsQueryResult = ContactResolutionResult.SingleMatch(
            ContactCandidate("c1", "Rahul", "+919876543210", null)
        )

        val proposal = ActionProposal(
            actionId = "act_call_rahul",
            actionType = "make_call",
            title = "Call Rahul",
            summary = "Call Rahul",
            payload = mapOf("contact" to "Rahul"),
            accountOrTarget = "Android Telephony",
            sideEffects = listOf("Initiates phone call"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_call_rahul")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.contains("****3210") == true)
        assertEquals(1, placedCalls.size)
    }

    // 6. OPEN APP TESTS
    @Test
    fun testOpenAppInstalledAppSuccess() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_app_yt",
            actionType = "open_app",
            title = "Open YouTube",
            summary = "Launch YouTube",
            payload = mapOf("app_name" to "YouTube"),
            accountOrTarget = "Android PackageManager",
            sideEffects = listOf("Opens application"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_app_yt")
        assertTrue(result.isSuccess)
        assertTrue(result.getOrNull()?.contains("YouTube") == true)
        assertEquals(1, launchedApps.size)
    }

    @Test
    fun testOpenAppUninstalledAppFails() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_app_unknown",
            actionType = "open_app",
            title = "Open FakeApp123",
            summary = "Launch FakeApp123",
            payload = mapOf("app_name" to "FakeApp123"),
            accountOrTarget = "Android PackageManager",
            sideEffects = listOf("Opens application"),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_app_unknown")
        assertTrue(result.isFailure)
        assertEquals(0, launchedApps.size)
        assertTrue(recordedAudits.any { it.status == ActionStatus.FAILED })
    }

    // 7. IDEMPOTENCY TEST
    @Test
    fun testIdempotencyPreventsDuplicateExecution() = runBlocking {
        val futureTime = System.currentTimeMillis() + 3600 * 1000L
        val proposal = ActionProposal(
            actionId = "act_idemp_test",
            actionType = "create_reminder",
            title = "Idempotency Test",
            summary = "Testing duplicate protection",
            payload = mapOf(
                "title" to "Idempotency Test",
                "due_at" to futureTime
            ),
            accountOrTarget = "Local Device Notifications",
            sideEffects = emptyList(),
            status = ActionStatus.PROPOSED
        )

        val key = "unique_idemp_key_123"

        // First execution -> SUCCESS
        val firstResult = executorEngine.executeAction(proposal, key)
        assertTrue("First execution must succeed", firstResult.isSuccess)
        assertEquals(1, addedTasks.size)

        // Second execution with same key -> Rejected as DUPLICATE
        val secondResult = executorEngine.executeAction(proposal, key)
        assertTrue("Second execution must succeed safely", secondResult.isSuccess)
        assertTrue("Must indicate duplicate", secondResult.getOrNull()?.contains("DUPLICATE") == true)

        // Native task insertion should STILL only have occurred ONCE
        assertEquals(1, addedTasks.size)
    }

    // 8. UNKNOWN ACTION REJECTION TEST
    @Test
    fun testUnknownActionRejected() = runBlocking {
        val proposal = ActionProposal(
            actionId = "act_unknown",
            actionType = "format_phone_memory",
            title = "Malicious Action",
            summary = "Unsupported command",
            payload = emptyMap(),
            accountOrTarget = "Device System",
            sideEffects = emptyList(),
            status = ActionStatus.PROPOSED
        )

        val result = executorEngine.executeAction(proposal, "idemp_unknown")
        assertTrue(result.isFailure)
        assertTrue(recordedAudits.any { it.status == ActionStatus.FAILED })
    }
}
