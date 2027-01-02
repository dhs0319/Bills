package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackMarker
import com.dhs0319.bills.core.model.PlaybackSource
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.settings.SegmentRule
import com.dhs0319.bills.core.settings.SponsorBlockConfig
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SponsorBlockSessionTest {
    private val video = MutableStateFlow(VideoPlaybackState(
        biz = PlayBiz.UGC,
        ids = ResolvedVideoIds(bvid = "BVtest", cid = 1),
        playbackSource = PlaybackSource(PlayBiz.UGC, 10_000L, emptyList(), emptyList(), emptyList(), null, false, false, null),
        isPlaying = true
    ))
    private val settings = MutableStateFlow(SponsorBlockConfig(enabled = true))
    private val sponsor = SponsorSegment(SegmentCategory.Sponsor, 1000, 3000)
    private val intro = SponsorSegment(SegmentCategory.Intro, 2000, 5000)
    private var position = 1000L
    private val seeks = mutableListOf<Long>()
    private val requests = mutableListOf<Long>()
    private var positionReads = 0

    private fun session(vararg data: SponsorSegment) = SponsorBlockSession(
        settings,
        fetch = { _, _, cid -> requests += cid; data.toList() },
        positionMs = { positionReads++; position },
        seekTo = { seeks += it; seek(it) }
    )

    private fun seek(positionMs: Long) {
        position = positionMs
        video.value = video.value.copy(seekEventId = video.value.seekEventId + 1)
    }

    private fun recolor(category: SegmentCategory, color: Int) {
        val config = settings.value
        settings.value = config.copy(rules = config.rules + (category to config.rule(category).copy(color = color)))
    }

    @Test
    fun disabledDoesNotQueryAndChangesReuseData() = runTest {
        settings.value = SponsorBlockConfig()
        val session = session(sponsor, intro)
        session.start(backgroundScope, video)
        runCurrent()
        assertTrue(requests.isEmpty())
        assertEquals(0, video.subscriptionCount.value)
        settings.value = SponsorBlockConfig(enabled = true)
        runCurrent()
        assertEquals(sponsor, session.prompt.value?.segment)
        settings.value = SponsorBlockConfig(true, mapOf(
            sponsor.category to SegmentRule(SkipMode.Mark, 123),
            intro.category to SegmentRule(SkipMode.Off, 456)
        ))
        runCurrent()
        assertNull(session.prompt.value)
        assertEquals(listOf(PlaybackMarker(1000, 3000, 123)), session.markers.value)
        assertEquals(listOf(1L), requests)
        settings.value = SponsorBlockConfig()
        runCurrent()
        assertEquals(0, video.subscriptionCount.value)
        assertTrue(session.markers.value.isEmpty())
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun browsingDetailsWaitsForPlayAndEarlySegmentsWaitForTheActualStartPosition() = runTest {
        val ready = video.value
        video.value = ready.copy(waitingForPlay = true, playbackSource = null, isPlaying = false)
        val session = session(intro)
        session.start(backgroundScope, video)
        runCurrent()
        assertTrue(requests.isEmpty())
        video.value = video.value.copy(waitingForPlay = false, isPreparing = true)
        runCurrent()
        assertEquals(listOf(1L), requests)
        video.value = video.value.copy(playbackSource = ready.playbackSource)
        runCurrent()
        assertEquals(0, positionReads)
        assertTrue(session.markers.value.isEmpty())
        assertNull(session.prompt.value)
        position = 2200L
        video.value = ready
        runCurrent()
        assertEquals(listOf(1L), requests)
        assertEquals(listOf(5000L), seeks)
        assertEquals(2200L, session.prompt.value?.resumePositionMs)
    }

    @Test
    fun preparingWaitsForValidIdsAndDropsEarlyResultOnPartChange() = runTest {
        val ready = video.value
        video.value = ready.copy(isPreparing = true, playbackSource = null, ids = ready.ids.copy(cid = 0))
        val session = SponsorBlockSession(settings, { _, _, cid ->
            requests += cid
            if (cid == 1L) listOf(sponsor) else listOf(intro)
        }, { position }, { seeks += it })
        session.start(backgroundScope, video)
        runCurrent()
        assertTrue(requests.isEmpty())
        video.value = video.value.copy(ids = ready.ids)
        runCurrent()
        assertEquals(listOf(1L), requests)
        video.value = ready.copy(ids = ready.ids.copy(cid = 2))
        runCurrent()
        assertEquals(listOf(1L, 2L), requests)
        assertEquals(intro.startMs, session.markers.value.single().startMs)
        assertNull(session.prompt.value)
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun failedPlaybackCancelsQueryAndRetryDoesNotRestartItWhenSourceBecomesReady() = runTest {
        val ready = video.value
        val preparing = ready.copy(isPreparing = true, playbackSource = null)
        video.value = preparing
        var cancelled = false
        val session = SponsorBlockSession(settings, { _, _, cid ->
            requests += cid
            try {
                delay(1000L)
            } finally {
                cancelled = true
            }
            listOf(sponsor)
        }, { position }, { seeks += it })
        session.start(backgroundScope, video)
        runCurrent()
        video.value = preparing.copy(isPreparing = false, waitingForPlay = true)
        runCurrent()
        assertTrue(cancelled)
        video.value = preparing
        runCurrent()
        video.value = ready
        runCurrent()
        assertNull(session.prompt.value)
        advanceTimeBy(1001L)
        assertEquals(listOf(1L, 1L), requests)
        assertEquals(sponsor, session.prompt.value?.segment)
    }

    @Test
    fun metadataUpdatesLeaveCurrentPartAndPromptAlone() = runTest {
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        val prompt = requireNotNull(session.prompt.value)
        val reads = positionReads
        video.value = video.value.copy(ids = video.value.ids.copy(aid = 42), videoWidth = 1920)
        runCurrent()
        assertEquals(listOf(1L), requests)
        assertEquals(reads, positionReads)
        assertEquals(prompt, session.prompt.value)
        video.value = video.value.copy(ids = video.value.ids.copy(bvid = "BVnext"))
        runCurrent()
        assertEquals(listOf(1L, 1L), requests)
    }

    @Test
    fun allRulesOffStopsObservingAndMarkOnlyRestartsForCurrentPart() = runTest {
        val off = SegmentCategory.entries.associateWith { SegmentRule(SkipMode.Off, it.defaultColor) }
        settings.value = SponsorBlockConfig(true, off)
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        assertEquals(0, video.subscriptionCount.value)
        assertTrue(requests.isEmpty())
        video.value = video.value.copy(ids = video.value.ids.copy(cid = 2))
        settings.value = SponsorBlockConfig(true, off + (sponsor.category to SegmentRule(SkipMode.Mark, 123)))
        runCurrent()
        assertEquals(listOf(2L), requests)
        assertEquals(listOf(PlaybackMarker(1000, 3000, 123)), session.markers.value)
        assertEquals(0, positionReads)
        settings.value = SponsorBlockConfig(true, off)
        runCurrent()
        assertTrue(session.markers.value.isEmpty())
        assertEquals(0, video.subscriptionCount.value)
        assertEquals(listOf(2L), requests)
    }

    @Test
    fun colorChangesUpdateVisiblePromptWithoutRestartingOrRevivingDismissedPrompt() = runTest {
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        val reads = positionReads
        recolor(sponsor.category, 123)
        runCurrent()
        assertEquals(123, session.markers.value.single().color)
        val prompt = requireNotNull(session.prompt.value)
        assertEquals(123, prompt.color)
        session.dismiss(prompt)
        recolor(intro.category, 456)
        runCurrent()
        assertNull(session.prompt.value)
        recolor(sponsor.category, 789)
        runCurrent()
        assertNull(session.prompt.value)
        assertEquals(reads, positionReads)
        assertEquals(listOf(1L), requests)
        seek(4000)
        runCurrent()
        seek(1500)
        runCurrent()
        assertEquals(789, session.prompt.value?.color)
    }

    @Test
    fun recoloringUndoKeepsDeadlineAndUpdatesPendingManualPrompt() = runTest {
        val manual = sponsor.copy(startMs = 5000, endMs = 9000)
        position = 2200
        val session = session(intro, manual)
        session.start(backgroundScope, video)
        runCurrent()
        advanceTimeBy(1000)
        recolor(intro.category, 123)
        recolor(manual.category, 456)
        runCurrent()
        assertEquals(123, session.prompt.value?.color)
        advanceTimeBy(1999)
        runCurrent()
        assertEquals(2200L, session.prompt.value?.resumePositionMs)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(manual, session.prompt.value?.segment)
        assertEquals(456, session.prompt.value?.color)
        assertEquals(listOf(5000L), seeks)
    }

    @Test
    fun changingColorsAfterUndoDoesNotJumpAgain() = runTest {
        settings.value = SponsorBlockConfig(true, mapOf(sponsor.category to SegmentRule(SkipMode.Always, 123)))
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        recolor(sponsor.category, 234)
        runCurrent()
        session.activate(requireNotNull(session.prompt.value))
        runCurrent()
        recolor(intro.category, 345)
        runCurrent()
        recolor(sponsor.category, 456)
        runCurrent()
        assertNull(session.prompt.value)
        assertEquals(listOf(3000L, 1000L), seeks)
        assertEquals(listOf(1L), requests)
    }

    @Test
    fun manualRequiresCurrentPromptAndPosition() = runTest {
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        val prompt = requireNotNull(session.prompt.value)
        assertEquals(sponsor, prompt.segment)
        assertEquals(sponsor.category.defaultColor, prompt.color)
        session.activate(SegmentPrompt(sponsor, prompt.color))
        position = 3000
        session.activate(prompt)
        assertTrue(seeks.isEmpty())
        seek(1500)
        runCurrent()
        val current = requireNotNull(session.prompt.value)
        session.activate(current)
        session.activate(current)
        assertEquals(listOf(3000L), seeks)
        assertNull(session.prompt.value)
    }

    @Test
    fun dismissHidesOnlyCurrentManualPromptWithoutSeeking() = runTest {
        val next = sponsor.copy(startMs = 3000, endMs = 5000)
        val session = session(sponsor, next)
        session.start(backgroundScope, video)
        runCurrent()
        val first = requireNotNull(session.prompt.value)
        session.dismiss(first)
        assertNull(session.prompt.value)
        session.activate(first)
        video.value = video.value.copy(isPlaying = false)
        runCurrent()
        assertNull(session.prompt.value)
        video.value = video.value.copy(isPlaying = true, speed = 2f)
        runCurrent()
        assertNull(session.prompt.value)
        position = 3000
        advanceTimeBy(1000)
        runCurrent()
        session.dismiss(first)
        assertEquals(next, session.prompt.value?.segment)
        seek(1500)
        runCurrent()
        assertEquals(sponsor, session.prompt.value?.segment)
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun speedChangeReschedulesManualPromptAndDisablingCancelsIt() = runTest {
        position = 0L
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        advanceTimeBy(200)
        position = 200
        video.value = video.value.copy(speed = 2f)
        runCurrent()
        advanceTimeBy(400)
        position = 1000
        runCurrent()
        assertEquals(sponsor, session.prompt.value?.segment)
        advanceTimeBy(1000)
        position = 3000
        runCurrent()
        assertNull(session.prompt.value)
        seek(1500)
        runCurrent()
        val prompt = requireNotNull(session.prompt.value)
        assertEquals(sponsor, prompt.segment)
        settings.value = SponsorBlockConfig()
        runCurrent()
        session.activate(prompt)
        assertNull(session.prompt.value)
        assertTrue(seeks.isEmpty())
        assertEquals(listOf(1L), requests)
    }

    @Test
    fun overlappingAutomaticSegmentsSkipOnceAndAllowReplay() = runTest {
        val session = session(intro, SponsorSegment(SegmentCategory.Outro, 4000, 11000))
        video.value = video.value.copy(speed = 2f)
        session.start(backgroundScope, video)
        runCurrent()
        advanceTimeBy(499)
        assertTrue(seeks.isEmpty())
        position = 2000
        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf(10_000L), seeks)
        seek(3000)
        runCurrent()
        assertEquals(1, seeks.size)
    }

    @Test
    fun undoExpiresAfterThreeSecondsEvenWhenPausedAndRevealsManualPrompt() = runTest {
        val manual = sponsor.copy(startMs = 5000, endMs = 9000)
        position = 2200
        val session = session(intro, manual)
        session.start(backgroundScope, video)
        runCurrent()
        val undo = requireNotNull(session.prompt.value)
        assertEquals(2200L, undo.resumePositionMs)
        session.dismiss(undo)
        assertEquals(undo, session.prompt.value)
        advanceTimeBy(1000)
        video.value = video.value.copy(isPlaying = false, speed = 2f)
        advanceTimeBy(1999)
        runCurrent()
        assertEquals(undo, session.prompt.value)
        advanceTimeBy(1)
        runCurrent()
        assertEquals(manual, session.prompt.value?.segment)
        session.activate(undo)
        assertEquals(listOf(5000L), seeks)
    }

    @Test
    fun undoReplaysMergedIntervalUntilExitThenAlwaysSkipsAgain() = runTest {
        settings.value = SponsorBlockConfig(true, mapOf(
            sponsor.category to SegmentRule(SkipMode.Always, 123),
            intro.category to SegmentRule(SkipMode.Always, 456)
        ))
        position = 1700
        val session = session(sponsor, intro)
        session.start(backgroundScope, video)
        runCurrent()
        val undo = requireNotNull(session.prompt.value)
        assertEquals(123, undo.color)
        session.activate(undo)
        session.activate(undo)
        runCurrent()
        assertNull(session.prompt.value)
        seek(3500)
        runCurrent()
        assertEquals(listOf(5000L, 1700L), seeks)
        position = 5000
        advanceTimeBy(1500)
        runCurrent()
        seek(1200)
        runCurrent()
        assertEquals(listOf(5000L, 1700L, 5000L), seeks)
    }

    @Test
    fun userSeekOrSourceChangeDismissesUndo() = runTest {
        position = 2200
        val session = session(intro)
        session.start(backgroundScope, video)
        runCurrent()
        val undo = requireNotNull(session.prompt.value)
        seek(6000)
        runCurrent()
        assertNull(session.prompt.value)
        session.activate(undo)
        position = 2500
        video.value = video.value.copy(ids = video.value.ids.copy(cid = 2))
        runCurrent()
        val second = requireNotNull(session.prompt.value)
        video.value = video.value.copy(playbackSource = null)
        runCurrent()
        session.activate(second)
        assertNull(session.prompt.value)
        assertEquals(listOf(5000L, 5000L), seeks)
    }

    @Test
    fun pausedSeekDoesNotAutoSkipUntilPlaybackResumes() = runTest {
        settings.value = SponsorBlockConfig(true, mapOf(sponsor.category to SegmentRule(SkipMode.Always, 1)))
        video.value = video.value.copy(isPlaying = false)
        val session = session(sponsor)
        session.start(backgroundScope, video)
        runCurrent()
        assertTrue(seeks.isEmpty())
        video.value = video.value.copy(isPlaying = true)
        runCurrent()
        seek(2000)
        runCurrent()
        assertEquals(listOf(3000L, 3000L), seeks)
    }

    @Test
    fun switchingServerClearsOldMarkersAndCancelsPendingQueryForSamePart() = runTest {
        val servers = mutableListOf<SponsorBlockServer>()
        val session = SponsorBlockSession(settings, { server, _, _ ->
            servers += server
            when (server) {
                SponsorBlockServer.Primary -> listOf(sponsor)
                SponsorBlockServer.Cloudflare -> { delay(1000); listOf(sponsor) }
                else -> listOf(intro)
            }
        }, { position }, { seeks += it })
        session.start(backgroundScope, video)
        runCurrent()
        assertEquals(sponsor, session.prompt.value?.segment)
        settings.value = settings.value.copy(server = SponsorBlockServer.Cloudflare)
        runCurrent()
        assertNull(session.prompt.value)
        assertTrue(session.markers.value.isEmpty())
        val mirror = requireNotNull(SponsorBlockServer.fromHost("mirror.example.org"))
        settings.value = settings.value.copy(server = mirror)
        runCurrent()
        advanceTimeBy(1500)
        assertEquals(listOf(SponsorBlockServer.Primary, SponsorBlockServer.Cloudflare, mirror), servers)
        assertEquals(2000L, session.markers.value.single().startMs)
        assertNull(session.prompt.value)
        assertTrue(seeks.isEmpty())
    }

    @Test
    fun switchingPartsCancelsOutstandingQueryAndClearsPrompt() = runTest {
        val session = SponsorBlockSession(settings, { _, _, cid ->
            if (cid == 1L) delay(1000)
            if (cid == 2L) listOf(sponsor) else listOf(intro)
        }, { position }, { seeks += it })
        session.start(backgroundScope, video)
        runCurrent()
        video.value = video.value.copy(ids = video.value.ids.copy(cid = 2))
        runCurrent()
        advanceTimeBy(1500)
        assertEquals(sponsor, session.prompt.value?.segment)
        video.value = video.value.copy(playbackSource = null)
        runCurrent()
        assertNull(session.prompt.value)
        assertTrue(session.markers.value.isEmpty())
        assertTrue(seeks.isEmpty())
    }
}
