package com.dhs0319.bills.core.auth

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QrLoginTest {
    private fun response(nested: Boolean = false): JSONObject {
        val token = JSONObject()
            .put("mid", 42)
            .put("access_token", "test-only")
            .put("refresh_token", "test-only")
            .put("expires_in", 7200)
        val data = if (nested) JSONObject().put("token_info", token) else token
        val cookies = JSONArray()
            .put(JSONObject().put("name", "SESSDATA").put("value", "test-only")
                .put("http_only", 1).put("secure", true).put("expires", 123))
            .put(JSONObject().put("name", "DedeUserID").put("value", "42"))
        data.put("cookie_info", JSONObject().put("cookies", cookies))
        return JSONObject().put("code", 0).put("data", data)
    }

    @Test
    fun qrSessionUsesServerLifetimeAndRequiresBothFields() {
        val data = JSONObject().put("url", "test-only").put("auth_code", "test-only")
        assertEquals(180L, parseQrSession(data, "test").expiresInSeconds)
        assertEquals(45L, parseQrSession(data.put("expires_in", 45), "test").expiresInSeconds)
        data.remove("auth_code")
        assertThrows(IllegalArgumentException::class.java) { parseQrSession(data, "test") }
    }

    @Test
    fun confirmedScanAndSmsProduceTheSameAccount() {
        val scan = parseQrPoll(response(), "test") as QrPollResult.Confirmed
        val sms = parseLoginCredential(response(nested = true).getJSONObject("data"))
        assertTrue(scan.credential == sms)
        assertEquals(42L, scan.credential.mid)
        assertEquals(7200L, scan.credential.expiresIn)
        assertEquals(2, scan.credential.cookies.size)
        assertTrue(scan.credential.cookies.first().httpOnly)
        assertTrue(scan.credential.cookies.first().secure)
        assertEquals(123L, scan.credential.cookies.first().expires)
        assertEquals("test", scan.region)
    }

    @Test
    fun missingOrMismatchedAccountDataCannotCompleteLogin() {
        for (key in listOf("access_token", "refresh_token", "cookie_info", "mid")) {
            val json = response()
            json.getJSONObject("data").remove(key)
            assertThrows(IllegalArgumentException::class.java) { parseQrPoll(json, "") }
        }
        val mismatch = response()
        mismatch.getJSONObject("data").put("mid", 43)
        assertThrows(IllegalArgumentException::class.java) { parseQrPoll(mismatch, "") }
        val noSession = response()
        noSession.getJSONObject("data").getJSONObject("cookie_info").getJSONArray("cookies").remove(0)
        assertThrows(IllegalArgumentException::class.java) { parseQrPoll(noSession, "") }
    }

    @Test
    fun scanRequiresConfirmationAndPollingStopsAtSuccess() = runTest {
        var scanned = false
        var count = 0
        val result = awaitQrConfirmation(30_000, { scanned = true }) {
            when (++count) {
                1 -> parseQrPoll(JSONObject().put("code", 86039), "")
                2 -> parseQrPoll(JSONObject().put("code", 86090), "")
                else -> {
                    assertTrue(scanned)
                    parseQrPoll(response(), "")
                }
            }
        }
        assertTrue(result is QrPollResult.Confirmed)
        assertEquals(3, count)
    }

    @Test
    fun expiredOrRejectedCodesAreTerminal() = runTest {
        assertSame(QrPollResult.Expired, parseQrPoll(JSONObject().put("code", 86038), ""))
        assertSame(QrPollResult.Rejected, parseQrPoll(JSONObject().put("code", -1), ""))
        assertSame(QrPollResult.Rejected, parseQrPoll(JSONObject(), ""))
        val expired = awaitQrConfirmation(1_000, {}) { error("不应轮询过期二维码") }
        assertSame(QrPollResult.Expired, expired)
    }

    @Test
    fun leavingThePageCancelsThePendingPoll() = runTest {
        var requests = 0
        val job = launch {
            awaitQrConfirmation(30_000, {}) {
                requests++
                awaitCancellation()
            }
            fail("取消后不应处理登录结果")
        }
        advanceTimeBy(5_000)
        job.cancelAndJoin()
        assertEquals(1, requests)
        assertTrue(job.isCancelled)
    }
}
