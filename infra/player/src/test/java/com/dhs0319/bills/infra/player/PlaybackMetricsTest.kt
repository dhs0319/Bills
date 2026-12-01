package com.dhs0319.bills.infra.player

import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackMetricsTest {
    @Test
    fun startupAndSeekingAreExcludedFromRebuffering() {
        var now = 0L
        val metrics = PlaybackMetricsRecorder({ now })
        metrics.onState(false, true, false, true)
        now = 80
        metrics.onSourceBuilt(20)
        now = 100
        metrics.onState(true, false, true, true)
        now = 120
        metrics.onFirstFrame()
        now = 200
        metrics.onSeek(ready = false)
        metrics.onState(false, true, false, true)
        now = 260
        metrics.onState(true, false, true, true)
        val result = metrics.snapshot()
        assertEquals(60L, result.sourceBuildMs)
        assertEquals(100L, result.requestToReadyMs)
        assertEquals(120L, result.requestToFirstFrameMs)
        assertEquals(1, result.seekCount)
        assertEquals(60L, result.lastSeekToReadyMs)
        assertEquals(0, result.rebufferCount)
    }

    @Test
    fun pausedTimeIsExcludedAndOneBufferingEpisodeIsCountedOnce() {
        var now = 0L
        val metrics = PlaybackMetricsRecorder({ now })
        metrics.onState(true, false, true, true)
        metrics.onState(false, true, false, true)
        now = 40
        metrics.onState(false, true, false, false)
        now = 1_000
        metrics.onState(false, true, false, true)
        now = 1_050
        metrics.onState(true, false, true, true)
        assertEquals(1, metrics.snapshot().rebufferCount)
        assertEquals(90L, metrics.snapshot().rebufferDurationMs)
    }

    @Test
    fun sourcesKeepIndependentNetworkCountersAndFinishingStopsTheClock() {
        var now = 0L
        val old = PlaybackMetricsRecorder({ now })
        val next = PlaybackMetricsRecorder({ now })
        old.onNetworkRequest()
        old.onNetworkBytes(12)
        old.onState(true, false, true, true)
        old.onState(false, true, false, true)
        now = 20
        old.finish()
        now = 50
        old.onNetworkBytes(4) // An old canceled request cannot change the next source's counters.
        assertEquals(16L, old.snapshot().networkBytes)
        assertEquals(20L, old.snapshot().rebufferDurationMs)
        assertEquals(0L, next.snapshot().networkBytes)
    }

    @Test
    fun successfulBackupIsStickyAndFailedLocationsHaveACooldown() {
        var now = 0L
        val urls = PlaybackUrls("a", listOf("a", "b", "c", "d")) { now }
        assertEquals(listOf("a", "b", "c"), urls.candidates())
        urls.onFailure("a")
        urls.onSuccess("b")
        assertEquals(listOf("b", "c"), urls.candidates())
        now = 30_000
        assertEquals(listOf("b", "a", "c"), urls.candidates())
    }

    @Test
    fun cancellationAndPermanentHttpFailuresDoNotTriggerFallback() {
        assertFalse(InterruptedIOException("canceled").canFallback())
        assertFalse(PlaybackHttpException(401).canFallback())
        assertFalse(PlaybackHttpException(416).canFallback())
        assertTrue(SocketTimeoutException().canFallback())
        assertTrue(PlaybackHttpException(503).canFallback())
        assertTrue(PlaybackHttpException(403).canFallback())
    }
}
