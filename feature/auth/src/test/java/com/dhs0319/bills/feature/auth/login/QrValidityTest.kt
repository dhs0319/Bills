package com.dhs0319.bills.feature.auth.login

import org.junit.Assert.assertEquals
import org.junit.Test

class QrValidityTest {
    @Test
    fun countdownRoundsUpAndStopsAtThePollingDeadline() {
        val validity = QrValidity(startMillis = 10_000L, durationSeconds = 45L)
        assertEquals(45L, validity.remainingSeconds(10_050L))
        assertEquals(44L, validity.remainingSeconds(11_000L))
        assertEquals(1L, validity.remainingSeconds(54_999L))
        assertEquals(0L, validity.remainingMillis(55_000L))
        assertEquals(0L, validity.remainingSeconds(55_000L))
    }

    @Test
    fun resumingUsesElapsedTimeAndRefreshStartsANewDeadline() {
        val first = QrValidity(0L, 180L)
        assertEquals(50L, first.remainingSeconds(130_000L))
        val refreshed = QrValidity(130_000L, 90L)
        assertEquals(90L, refreshed.remainingSeconds(130_000L))
        assertEquals(0L, first.remainingSeconds(185_000L))
        assertEquals(35L, refreshed.remainingSeconds(185_000L))
    }
}
