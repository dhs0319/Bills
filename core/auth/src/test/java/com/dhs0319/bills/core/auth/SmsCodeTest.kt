package com.dhs0319.bills.core.auth

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SmsCodeTest {
    @Test
    fun successfulSendKeepsItsOwnSession() {
        val data = JSONObject().put("captcha_key", "test-only")
        val sent = parseSentSms(data, "first")
        parseSentSms(data, "second")
        assertEquals("first", sent.loginSessionId)
        assertEquals("test-only", sent.captchaKey)
        assertFalse(sent.needGeetest)
    }

    @Test
    fun incompleteSendNeverStartsCountdown() {
        for (data in listOf(null, JSONObject(), JSONObject().put("captcha_key", " "))) {
            assertThrows(IllegalStateException::class.java) { parseSentSms(data, "test-only") }
        }
    }
}
