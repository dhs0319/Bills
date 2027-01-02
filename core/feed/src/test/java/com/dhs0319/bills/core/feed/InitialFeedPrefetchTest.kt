package com.dhs0319.bills.core.feed

import com.dhs0319.bills.core.settings.FeedRequestSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InitialFeedPrefetchTest {
    private val session = Any()
    private val settings = FeedRequestSettings(true, false, false, 14)
    private val feed = FeedResult(emptyList(), null, null, false)

    @Test fun pageFirstSkipsLateStartup() = runTest {
        val initial = InitialFeedPrefetch { testScheduler.currentTime }
        assertNull(initial.claim(session, settings))
        initial.start(this, session, settings) { throw AssertionError("重复请求") }
        runCurrent()
        assertTrue(initial.started)
    }

    @Test fun completedResultCanOnlyBeClaimedOnce() = runTest {
        val initial = InitialFeedPrefetch { testScheduler.currentTime }
        initial.start(this, session, settings) { feed }
        initial.start(this, session, settings) { throw AssertionError("重复预取") }
        runCurrent()
        assertSame(feed, initial.claim(session, settings))
        assertNull(initial.claim(session, settings))
    }

    @Test fun claimedRequestCanFinishAfterExpiry() = runTest {
        val initial = InitialFeedPrefetch { testScheduler.currentTime }
        val result = CompletableDeferred<FeedResult>()
        initial.start(this, session, settings) { result.await() }
        advanceTimeBy(29_999)
        val page = async { initial.claim(session, settings) }
        runCurrent()
        advanceTimeBy(10_000)
        result.complete(feed)
        assertSame(feed, page.await())
    }

    @Test fun unclaimedRequestIsCancelledEvenWithoutOpeningHome() = runTest {
        val initial = InitialFeedPrefetch { testScheduler.currentTime }
        var cancelled = false
        initial.start(this, session, settings) {
            try { awaitCancellation() } finally { cancelled = true }
        }
        advanceTimeBy(29_999)
        assertFalse(cancelled)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(cancelled)
        assertNull(initial.claim(session, settings))
    }

    @Test fun expiredResultIsRejectedBeforeTimerRuns() = runTest {
        var elapsed = 0L
        val initial = InitialFeedPrefetch { elapsed }
        initial.start(this, session, settings) { feed }
        runCurrent()
        elapsed = 30_000
        assertNull(initial.claim(session, settings))
    }

    @Test fun sessionSettingsAndExplicitInvalidationCancelOutstandingWork() = runTest {
        for (case in 0..2) {
            val initial = InitialFeedPrefetch { testScheduler.currentTime }
            var cancelled = false
            initial.start(this, session, settings) {
                try { awaitCancellation() } finally { cancelled = true }
            }
            runCurrent()
            when (case) {
                0 -> assertNull(initial.claim(Any(), settings))
                1 -> assertNull(initial.claim(session, settings.copy(lessonsMode = true)))
                else -> initial.discard()
            }
            runCurrent()
            assertTrue(cancelled)
            assertNull(initial.claim(session, settings))
        }
    }

    @Test fun callerCancellationStopsClaimedRequest() = runTest {
        val initial = InitialFeedPrefetch { testScheduler.currentTime }
        var cancelled = false
        initial.start(this, session, settings) {
            try { awaitCancellation() } finally { cancelled = true }
        }
        val page = async { initial.claim(session, settings) }
        runCurrent()
        page.cancelAndJoin()
        runCurrent()
        assertTrue(cancelled)
    }

    @Test fun failedRequestAllowsDirectFallback() = runTest {
        val initial = InitialFeedPrefetch { testScheduler.currentTime }
        initial.start(this, session, settings) { error("offline") }
        runCurrent()
        assertNull(initial.claim(session, settings))
    }
}
