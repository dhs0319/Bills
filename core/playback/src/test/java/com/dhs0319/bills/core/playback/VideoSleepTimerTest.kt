package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.VideoSleepTimerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoSleepTimerTest {
    @Test
    fun countdownDoesNotPublishPerSecondAndExpiresOnce() = runTest {
        var expirations = 0
        val timer = VideoSleepTimer(backgroundScope, { testScheduler.currentTime }) { expirations++ }
        val states = mutableListOf<VideoSleepTimerState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            timer.state.collect { states += it }
        }

        timer.set(1)
        val active = timer.state.value
        advanceTimeBy(30_000L)
        runCurrent()
        assertSame(active, timer.state.value)
        assertEquals(30L, active.remainingSeconds(testScheduler.currentTime))
        assertEquals(2, states.size)
        assertEquals(0, expirations)

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(3, states.size)
        assertTrue(timer.state.value.hasExpired)
        assertEquals(1, expirations)
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(1, expirations)
    }

    @Test
    fun replacingTimerCancelsTheOldDeadline() = runTest {
        var expirations = 0
        val timer = VideoSleepTimer(backgroundScope, { testScheduler.currentTime }) { expirations++ }
        timer.set(1)
        advanceTimeBy(30_000L)
        timer.set(2, isCustom = true)
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(0, expirations)
        assertEquals(90L, timer.state.value.remainingSeconds(testScheduler.currentTime))
        assertTrue(timer.state.value.isCustom)

        advanceTimeBy(90_000L)
        runCurrent()
        assertEquals(1, expirations)
        assertTrue(timer.state.value.hasExpired)
    }

    @Test
    fun disablingTimerCancelsItsPauseAndClearsCustomSelection() = runTest {
        var expirations = 0
        val timer = VideoSleepTimer(backgroundScope, { testScheduler.currentTime }) { expirations++ }
        timer.set(1, isCustom = true)
        advanceTimeBy(15_000L)
        timer.set(0)
        advanceTimeBy(90_000L)
        runCurrent()
        assertEquals(VideoSleepTimerState(), timer.state.value)
        assertEquals(0, expirations)
    }

    @Test
    fun elapsedTimeJumpExpiresAtTheNextCheck() = runTest {
        var elapsedMs = 0L
        var expirations = 0
        val timer = VideoSleepTimer(backgroundScope, { elapsedMs }) { expirations++ }
        timer.set(1)
        runCurrent()
        elapsedMs = 90_000L
        advanceTimeBy(1_000L)
        runCurrent()
        assertTrue(timer.state.value.hasExpired)
        assertEquals(1, expirations)
    }

    @Test
    fun remainingSecondsRoundUpAndNeverBecomeNegative() {
        val state = VideoSleepTimerState(durationMinutes = 1, deadlineElapsedRealtimeMs = 65_000L)
        assertEquals(60L, state.remainingSeconds(5_000L))
        assertEquals(60L, state.remainingSeconds(5_001L))
        assertEquals(1L, state.remainingSeconds(64_999L))
        assertEquals(0L, state.remainingSeconds(65_000L))
        assertEquals(0L, state.remainingSeconds(90_000L))
        assertEquals(0L, VideoSleepTimerState().remainingSeconds(5_000L))
    }

    @Test
    fun longDurationsUseLongArithmetic() = runTest {
        val timer = VideoSleepTimer(backgroundScope, { 500L }) {}
        timer.set(Int.MAX_VALUE, isCustom = true)
        assertEquals(500L + Int.MAX_VALUE.toLong() * 60_000L, timer.state.value.deadlineElapsedRealtimeMs)
        assertFalse(timer.state.value.hasExpired)
        assertTrue(timer.state.value.isCustom)
        timer.set(-1)
        assertEquals(VideoSleepTimerState(), timer.state.value)
    }

    @Test
    fun expiredTimerCanBeStartedAgain() = runTest {
        var expirations = 0
        val timer = VideoSleepTimer(backgroundScope, { testScheduler.currentTime }) { expirations++ }
        timer.set(1)
        advanceTimeBy(60_000L)
        runCurrent()
        timer.set(1)
        assertFalse(timer.state.value.hasExpired)
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(2, expirations)
    }
}
