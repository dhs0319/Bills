package com.dhs0319.bills.navigation

import com.dhs0319.bills.core.im.UNREAD_REFRESH_INTERVAL_MILLIS
import com.dhs0319.bills.core.im.collectUnreadRefreshes
import com.dhs0319.bills.core.model.ImUnreadBadge
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TopLevelUnreadViewModelTest {
    @Test
    fun dismissalSurvivesPendingResponseAndLowerCountsUntilAnotherIncrease() {
        val state = TopLevelBadge()
        state.update(ImUnreadBadge.Count(10), state.dismissalVersion)
        val pending = state.dismissalVersion
        state.dismiss()
        state.update(ImUnreadBadge.Count(11), pending)
        assertEquals(ImUnreadBadge.None, state.badge.value)
        for (count in listOf(11L, 9L)) {
            state.update(ImUnreadBadge.Count(count), state.dismissalVersion)
            assertEquals(ImUnreadBadge.None, state.badge.value)
        }
        state.update(ImUnreadBadge.Count(10), state.dismissalVersion)
        assertEquals(ImUnreadBadge.Count(10), state.badge.value)
    }

    @Test
    fun dismissalBeforeInitialResponseAndAccountReset() {
        val state = TopLevelBadge()
        state.dismiss()
        state.update(ImUnreadBadge.Count(10), state.dismissalVersion)
        assertEquals(ImUnreadBadge.None, state.badge.value)
        state.reset()
        state.update(ImUnreadBadge.Count(10), state.dismissalVersion)
        assertEquals(ImUnreadBadge.Count(10), state.badge.value)
        state.reset()
        assertEquals(ImUnreadBadge.None, state.badge.value)
    }

    @Test
    fun dotStaysDismissedUntilClearedOrChangedToCount() {
        val state = TopLevelBadge()
        state.update(ImUnreadBadge.Dot, state.dismissalVersion)
        state.dismiss()
        state.update(ImUnreadBadge.Dot, state.dismissalVersion)
        assertEquals(ImUnreadBadge.None, state.badge.value)
        state.update(ImUnreadBadge.None, state.dismissalVersion)
        state.update(ImUnreadBadge.Dot, state.dismissalVersion)
        assertEquals(ImUnreadBadge.Dot, state.badge.value)
        state.dismiss()
        state.update(ImUnreadBadge.Count(1), state.dismissalVersion)
        assertEquals(ImUnreadBadge.Count(1), state.badge.value)
    }

    @Test
    fun refreshesImmediatelyCoalescesChangesAndRestartsTimerAfterCompletion() = runTest {
        val version = MutableStateFlow(0L)
        var calls = 0
        val job = launch {
            version.collectUnreadRefreshes {
                calls++
                delay(100L)
            }
        }
        runCurrent()
        assertEquals(1, calls)
        version.value++
        version.value++
        advanceTimeBy(200L)
        runCurrent()
        assertEquals(2, calls)
        advanceTimeBy(UNREAD_REFRESH_INTERVAL_MILLIS - 1)
        version.value++
        runCurrent()
        assertEquals(3, calls)
        advanceTimeBy(100L + UNREAD_REFRESH_INTERVAL_MILLIS)
        runCurrent()
        assertEquals(4, calls)
        job.cancelAndJoin()
        version.value++
        advanceTimeBy(UNREAD_REFRESH_INTERVAL_MILLIS)
        assertEquals(4, calls)
    }
}
