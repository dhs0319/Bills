package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.model.LoginPlatform
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okhttp3.Cookie as HeaderCookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QrLoginTest {
    private fun header(name: String, value: String = "test-only", attributes: String = ""): HeaderCookie =
        requireNotNull(HeaderCookie.parse(
            "https://passport.bilibili.com/login".toHttpUrl(),
            "$name=$value; Domain=.bilibili.com; Path=/; Secure; $attributes"
        ))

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
            .put(JSONObject().put("name", "bili_jct").put("value", "test-only"))
        data.put("cookie_info", JSONObject().put("cookies", cookies))
        return JSONObject().put("code", 0).put("data", data)
    }

    @Test
    fun qrSessionUsesServerLifetimeAndRequiresBothFields() {
        val data = JSONObject().put("url", "test-only").put("auth_code", "test-only")
        val key = Any()
        val session = parseQrSession(data, "test", key)
        assertSame(key, session.accountKey)
        assertEquals(180L, session.expiresInSeconds)
        assertEquals(45L, parseQrSession(data.put("expires_in", 45), "test", key).expiresInSeconds)
        data.remove("auth_code")
        assertThrows(LoginValidationException::class.java) { parseQrSession(data, "test", key) }
    }

    @Test
    fun scanAndSmsCreateSameHdSession() {
        val scan = parseQrPoll(response(), "test") as QrPollResult.Confirmed
        val sms = parseLoginCredential(response(nested = true).getJSONObject("data"))
        assertEquals(LoginPlatform.ANDROID_HD, scan.credential.platform)
        assertEquals(LoginPlatform.ANDROID_HD, sms.platform)
        assertTrue(scan.credential == sms)
        val nested = parseQrPoll(response(nested = true), "") as QrPollResult.Confirmed
        assertTrue(nested.credential.toAuthSession().isHd)
        assertTrue(sms.toAuthSession().isHd)
        for (platform in listOf(LoginPlatform.ANDROID, LoginPlatform.UNKNOWN)) {
            val old = sms.copy(platform = platform).toAuthSession()
            assertFalse(old.isHd)
            assertEquals(platform == LoginPlatform.UNKNOWN, old.legacyPlatform)
        }
        assertEquals(42L, scan.credential.mid)
        assertEquals(7200L, scan.credential.expiresIn)
        assertEquals(3, scan.credential.cookies.size)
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
            assertThrows(LoginValidationException::class.java) { parseQrPoll(json, "") }
        }
        val mismatch = response()
        mismatch.getJSONObject("data").put("mid", 43)
        assertThrows(LoginValidationException::class.java) { parseQrPoll(mismatch, "") }
        val noSession = response()
        noSession.getJSONObject("data").getJSONObject("cookie_info").getJSONArray("cookies").remove(0)
        assertThrows(LoginValidationException::class.java) { parseQrPoll(noSession, "") }
    }

    @Test
    fun incompleteSmsOrQrCookiesNeverReplaceAWorkingSession() {
        for (nested in listOf(true, false)) {
            for (index in listOf(0, 2)) {
                for (invalid in listOf(null, " ", "null")) {
                    val data = response(nested).getJSONObject("data")
                    val cookies = data.getJSONObject("cookie_info").getJSONArray("cookies")
                    if (invalid == null) cookies.remove(index) else cookies.getJSONObject(index).put("value", invalid)
                    assertThrows(LoginValidationException::class.java) { parseLoginCredential(data) }
                }
            }
        }
    }

    @Test
    fun smsAndQrFillMissingCookiesOnlyFromTheirOwnResponse() {
        val data = response(nested = true).getJSONObject("data")
        val entries = data.getJSONObject("cookie_info").getJSONArray("cookies")
        entries.remove(2)
        val headers = listOf(
            header("SESSDATA", "different-test"),
            header("bili_jct", attributes = "HttpOnly; Max-Age=3600"),
            header("unrelated")
        )
        val sms = parseLoginCredential(data, headers)
        assertEquals(3, sms.cookies.size)
        assertTrue(sms.cookies.single { it.name == "SESSDATA" }.value == "test-only")
        val csrf = sms.cookies.single { it.name == "bili_jct" }
        assertTrue(csrf.httpOnly && csrf.secure)
        assertEquals(headers[1].expiresAt / 1_000, csrf.expires)
        assertThrows(LoginValidationException::class.java) { parseLoginCredential(data) }

        val json = response()
        json.getJSONObject("data").remove("cookie_info")
        val qr = parseQrPoll(json, "region", headers) as QrPollResult.Confirmed
        assertEquals("region", qr.region)
        assertEquals(2, qr.credential.cookies.size)
        assertTrue(qr.credential.platform == LoginPlatform.ANDROID_HD)
        assertEquals(0L, qr.credential.cookies.single { it.name == "SESSDATA" }.expires)
    }

    @Test
    fun conflictingAccountInEitherSourceRejectsLoginEvenWhenCookiesAreComplete() {
        val data = response(nested = true).getJSONObject("data")
        assertThrows(LoginValidationException::class.java) {
            parseLoginCredential(data, listOf(header("DedeUserID", "7")))
        }
        data.getJSONObject("token_info").put("mid", 7)
        assertThrows(LoginValidationException::class.java) {
            parseLoginCredential(data, listOf(header("DedeUserID", "7")))
        }
    }

    @Test
    fun deletedOrOutOfScopeCookiesCannotFillGaps() {
        val data = response().getJSONObject("data")
        data.getJSONObject("cookie_info").getJSONArray("cookies").getJSONObject(0).put("value", "")
        val valid = header("SESSDATA")
        val removed = header("SESSDATA", attributes = "Max-Age=0")
        val hostOnly = HeaderCookie.Builder().name("SESSDATA").value("test-only")
            .hostOnlyDomain("passport.bilibili.com").build()
        for (headers in listOf(
            listOf(valid, removed), listOf(hostOnly), listOf(header("SESSDATA", attributes = "Path=/login")),
            listOf(header("SESSDATA", "null"))
        )) {
            assertThrows(LoginValidationException::class.java) { parseLoginCredential(data, headers) }
        }
        val restored = parseLoginCredential(data, listOf(removed, valid))
        assertEquals(1, restored.cookies.count { it.name == "SESSDATA" })
    }

    @Test
    fun scanRequiresConfirmationAndPollingStopsAtSuccess() = runTest {
        var scanned = 0
        var count = 0
        val result = awaitQrConfirmation(30_000, { scanned++ }) {
            when (++count) {
                1 -> parseQrPoll(JSONObject().put("code", 86039), "")
                2, 3 -> parseQrPoll(JSONObject().put("code", 86090), "")
                else -> {
                    assertEquals(1, scanned)
                    parseQrPoll(response(), "")
                }
            }
        }
        assertTrue(result is QrPollResult.Confirmed)
        assertEquals(4, count)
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
