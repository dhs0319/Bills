package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.common.AuthSession
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SmsCodeTest {
    private val account = AuthSession(42L, "test-only", false)
    private val attempt = SmsLoginSession("test", 86, "first", account.cacheKey)

    private val challengeData = JSONObject().put("gee_gt", "test").put("gee_challenge", "test")
    private val sentData = JSONObject().put("captcha_key", "test-only")

    private suspend fun SmsLoginSession.receive(code: Int, data: JSONObject?) =
        parseResponse(JSONObject().put("code", code).put("data", data)) { error("不应请求预校验") }

    @Test
    fun successfulSendKeepsItsOwnSession() = runTest {
        val challenge = attempt.receive(86214, challengeData) as SmsCodeResult.Challenge
        assertSame(attempt, challenge.session)
        val sent = challenge.session.receive(0, sentData) as SmsCodeResult.Sent
        SmsLoginSession("test", 86, "second", account.cacheKey).receive(0, sentData)
        assertSame(attempt, sent.session)
        assertEquals("first", sent.session.sessionId)
        assertEquals("test-only", sent.captchaKey)
        assertTrue(sent.matches("test", 86))
        assertFalse(sent.matches("different", 86))
        assertFalse(sent.matches("test", 1))
    }

    @Test
    fun repeatedChallengeHasIndependentStateEvenWithSameFields() = runTest {
        val first = attempt.receive(86214, challengeData) as SmsCodeResult.Challenge
        val next = attempt.receive(86214, challengeData) as SmsCodeResult.Challenge
        assertSame(first.session, next.session)
        assertNotEquals(first.state, next.state)
    }

    @Test
    fun preCaptureKeepsTheOriginalAttempt() = runTest {
        var calls = 0
        val challenge = attempt.parseResponse(JSONObject().put("code", 2400)) {
            calls++
            challengeData
        } as SmsCodeResult.Challenge
        assertEquals(1, calls)
        assertSame(attempt, challenge.session)
        assertEquals("test", challenge.state.gt)
    }

    @Test
    fun switchOrSameAccountReloginInvalidatesChallengeAndSentCode() = runTest {
        val challenge = attempt.receive(86214, challengeData)
        val sent = attempt.receive(0, sentData)
        for (result in listOf(challenge, sent)) {
            result.session.checkCurrent(account)
            for (mid in listOf(0L, 7L, account.mid)) {
                val changed = AuthSession(mid, "", false)
                assertThrows(LoginValidationException::class.java) { result.session.checkCurrent(changed) }
            }
        }
    }

    @Test
    fun incompleteSendNeverStartsCountdown() = runTest {
        for (data in listOf(null, JSONObject(), JSONObject().put("captcha_key", " "))) {
            for (code in listOf(0, 86214)) {
                val failure = runCatching { attempt.receive(code, data) }.exceptionOrNull()
                assertTrue(failure is IllegalStateException)
            }
        }
    }
}
