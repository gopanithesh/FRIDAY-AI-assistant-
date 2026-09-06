package com.personal.assistant.action

import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class MessageManagerEncodingTest {

    @Test
    fun testPhoneNumberSanitization() {
        val raw1 = "+91 (987) 654-3210"
        val clean1 = raw1.replace(Regex("[^0-9+]"), "").trim()
        assertEquals("+919876543210", clean1)

        val raw2 = " 98765 43210 "
        val clean2 = raw2.replace(Regex("[^0-9+]"), "").trim()
        assertEquals("9876543210", clean2)
    }

    @Test
    fun testUriEncodingSpecialCharacters() {
        val complexMessage = "Hello Rahul! I'll be 10 min late (₹500 & 100% fine?) #traffic \n See you soon! 🚗 👍"
        // In Android, Uri.encode or URLEncoder is used for query params
        val encoded = URLEncoder.encode(complexMessage, StandardCharsets.UTF_8.name())
            .replace("+", "%20")

        // 1. Must encode '&'
        assertTrue(encoded.contains("%26"))
        // 2. Must encode '%'
        assertTrue(encoded.contains("%25"))
        // 3. Must encode '?'
        assertTrue(encoded.contains("%3F"))
        // 4. Must encode '#'
        assertTrue(encoded.contains("%23"))
        // 5. Must encode newlines '\n'
        assertTrue(encoded.contains("%0A") || encoded.contains("%0a"))
        // 6. Must encode rupee symbol '₹'
        assertTrue(encoded.contains("%E2%82%B9") || encoded.contains("%e2%82%b9"))
        // 7. Must encode spaces as %20
        assertTrue(encoded.contains("%20"))
        assertFalse(encoded.contains(" "))
    }

    @Test
    fun testUnicodeAndNonEnglishEncoding() {
        val hindiMessage = "नमस्ते राहुल! मैं 10 मिनट में आ रहा हूँ।"
        val encoded = URLEncoder.encode(hindiMessage, StandardCharsets.UTF_8.name())
            .replace("+", "%20")

        assertNotNull(encoded)
        assertFalse(encoded.contains(" "))
        assertTrue(encoded.contains("%E0%A4%A8") || encoded.contains("%e0%a4%a8"))
    }
}
