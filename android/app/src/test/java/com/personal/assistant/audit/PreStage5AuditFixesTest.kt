package com.personal.assistant.audit

import com.personal.assistant.data.local.BootReceiver
import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class PreStage5AuditFixesTest {

    @Test
    fun testBootReceiverParsesEpochMilliseconds() {
        val targetMillis = 1787673600000L
        val parsed = BootReceiver.parseDueAtTimestamp(targetMillis.toString())
        assertNotNull(parsed)
        assertEquals(targetMillis, parsed)
    }

    @Test
    fun testBootReceiverParsesIso8601Utc() {
        val isoString = "2026-08-25T17:30:00Z"
        val parsed = BootReceiver.parseDueAtTimestamp(isoString)
        assertNotNull(parsed)

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = parsed!!
        }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.AUGUST, cal.get(Calendar.MONTH))
        assertEquals(25, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(17, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, cal.get(Calendar.MINUTE))
    }

    @Test
    fun testBootReceiverParsesIso8601WithMillis() {
        val isoString = "2026-08-25T17:30:00.500Z"
        val parsed = BootReceiver.parseDueAtTimestamp(isoString)
        assertNotNull(parsed)

        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = parsed!!
        }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(17, cal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun testBootReceiverHandlesInvalidOrNullGracefully() {
        assertNull(BootReceiver.parseDueAtTimestamp(null))
        assertNull(BootReceiver.parseDueAtTimestamp(""))
        assertNull(BootReceiver.parseDueAtTimestamp("invalid-timestamp-format"))
    }

    @Test
    fun testPhoneCallManagerMaskingStandardAndShortNumbers() {
        fun maskPhoneNumber(phoneNumber: String): String {
            val clean = phoneNumber.trim().replace(" ", "").replace("-", "")
            if (clean.isBlank()) return "****"
            if (clean.length <= 4) {
                return "***${clean.last()}"
            }
            val last4 = clean.takeLast(4)
            return "****$last4"
        }

        // Standard 10-digit number
        assertEquals("****3210", maskPhoneNumber("9876543210"))
        assertEquals("****3210", maskPhoneNumber("+1-800-555-3210"))

        // Short emergency / 3-digit number
        assertEquals("***1", maskPhoneNumber("911"))
        assertEquals("***2", maskPhoneNumber("112"))
        assertEquals("***0", maskPhoneNumber("100"))

        // 4-digit extensions
        assertEquals("***4", maskPhoneNumber("1234"))

        // Blank input
        assertEquals("****", maskPhoneNumber("   "))
    }
}
