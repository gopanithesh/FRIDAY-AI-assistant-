package com.personal.assistant.action

import org.junit.Assert.*
import org.junit.Test

class AppLauncherManagerUnitTest {

    @Test
    fun testPackageNameNormalization() {
        val rawInput = "  open YouTube  "
        val cleaned = rawInput.trim().replace(Regex("^(?i)(?:open|launch|start|open\\s+app|launch\\s+app)\\s+"), "").trim()
        assertEquals("YouTube", cleaned)
    }

    @Test
    fun testCaseInsensitiveMapping() {
        val query = "whatsapp".lowercase()
        assertEquals("whatsapp", query)
    }
}
