package com.dhs0319.bills.feature.auth.login

import com.dhs0319.bills.core.model.SmsLoginState
import com.dhs0319.bills.feature.auth.sms.canSendSms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginCountdownTest {
    @Test
    fun countdownRoundsUpAndStopsAtThePollingDeadline() {
        val validity = LoginCountdown(startMillis = 10_000L, durationSeconds = 45L)
        assertEquals(45L, validity.remainingSeconds(10_050L))
        assertEquals(44L, validity.remainingSeconds(11_000L))
        assertEquals(1L, validity.remainingSeconds(54_999L))
        assertEquals(0L, validity.remainingMillis(55_000L))
        assertEquals(0L, validity.remainingSeconds(55_000L))
    }

    @Test
    fun smsResendUsesTheFullCooldownEvenAfterLeavingTheScreen() {
        val timer = LoginCountdown(startMillis = 123L, durationSeconds = 60L)
        fun canResend(now: Long) =
            canSendSms("0".repeat(11), 86, SmsLoginState.SmsSent, timer.remainingSeconds(now))

        assertEquals(42L, timer.remainingSeconds(18_123L))
        assertFalse(canResend(60_122L))
        assertTrue(canResend(60_123L))
        assertTrue(canResend(120_123L))
    }

    @Test
    fun resumingUsesElapsedTimeAndRefreshStartsANewDeadline() {
        val first = LoginCountdown(0L, 180L)
        assertEquals(50L, first.remainingSeconds(130_000L))
        val refreshed = LoginCountdown(130_000L, 90L)
        assertEquals(90L, refreshed.remainingSeconds(130_000L))
        assertEquals(0L, first.remainingSeconds(185_000L))
        assertEquals(35L, refreshed.remainingSeconds(185_000L))
    }
}
