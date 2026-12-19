package com.dhs0319.bills.feature.video

import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackSource
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.previewDetail
import com.dhs0319.bills.core.video.PlaybackDetailVersion
import com.dhs0319.bills.feature.video.player.playerCover
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPageViewModelTest {
    private val route = VideoTarget.Ugc(aid = 1, cid = 0)
    private val part = route.copy(cid = 12)
    private val other = VideoTarget.Ugc(aid = 2, cid = 21)
    private val version = PlaybackDetailVersion(viewer = 3, relation = 0)

    @Test
    fun returningWaitsForTheSavedPartAndRejectsThePreviousOwner() {
        val page = VideoPageViewModel()
        assertFalse(page.canShowPlayback(route, video(other)))
        assertTrue(page.canShowPlayback(route, video(part)))
        page.bindPlayback()
        val state = video(part)
        page.rememberDetail(state) { version }
        page.rememberDeparture(state, positionMs = 43_000, viewer = version.viewer)

        val restored = page.restore(route, version.viewer) { aid ->
            assertEquals(part.aid, aid)
            version
        }
        assertEquals(part, restored.target)
        assertEquals(43_000L, restored.positionMs ?: -1L)
        assertSame(state.detail, restored.detail?.detail)
        assertFalse(page.canShowPlayback(route, video(other)))
        assertFalse(page.canShowPlayback(route, video(part.copy(cid = 11))))
        assertTrue(page.canShowPlayback(route, state))
        page.bindPlayback()
        assertTrue(page.canShowPlayback(route, video(other)))
    }

    @Test
    fun changingPartKeepsTheOriginalVersionUntilFreshDetailArrives() {
        val page = VideoPageViewModel()
        val state = video(part)
        page.rememberDetail(state) { version }
        val next = state.copy(target = part.copy(cid = 13), ids = state.ids.copy(cid = 13))
        page.rememberDetail(next) { error("Switching parts must not renew old data") }
        val changed = PlaybackDetailVersion(version.viewer, 0)
        val restored = page.restore(route, version.viewer) { changed }
        assertEquals(next.target, restored.target)
        assertNull(restored.detail)

        val fresh = next.copy(detail = VideoDetail(title = "Updated"))
        page.rememberDetail(fresh) { changed }
        assertSame(fresh.detail, page.restore(route, version.viewer) { changed }.detail?.detail)
    }

    @Test
    fun leavingBeforeNextVideoLoadsCannotRestoreThePreviousVideosDetail() {
        val page = VideoPageViewModel()
        page.rememberDetail(video(part)) { version }
        page.rememberDeparture(video(other).copy(playbackSource = null), 900, version.viewer)
        assertNull(page.presentationFor(version.viewer))
        val restored = page.restore(route, version.viewer) { error("Different target") }
        assertEquals(other, restored.target)
        assertNull(restored.detail)
        assertNull(restored.positionMs)
    }

    @Test
    fun existingSessionMayHaveResolvedThePartWithoutChangingItsTarget() {
        val page = VideoPageViewModel()
        val state = video(part).copy(target = route)
        assertTrue(page.canShowPlayback(part, state))
        assertFalse(page.canShowPlayback(part.copy(cid = 11), state))
    }

    @Test
    fun entryCoverIsOnlyUsedAfterResolutionOrFailure() {
        val target = route.copy(src = VideoSrc(coverHint = "entry.jpg"))
        val pending = video(target).copy(detail = target.previewDetail(), detailLoading = true)
        assertNull(pending.playerCover)
        assertEquals("entry.jpg", pending.copy(detailLoading = false).playerCover)
        assertEquals("entry.jpg", pending.copy(detailLoading = false, detailError = "failed").playerCover)
        assertEquals("detail.jpg", pending.copy(detail = VideoDetail("Video", "detail.jpg")).playerCover)
        assertEquals("entry.jpg", pending.copy(detail = VideoDetail("Video", "entry.jpg")).playerCover)
    }

    @Test
    fun coverDoesNotDismissForAnOldSurfaceFrame() {
        val state = video(part)
        assertFalse(state.canDismissReturnCover(previousFrameCount = 0))
        assertFalse(state.copy(renderedFrameCount = 1).canDismissReturnCover(previousFrameCount = 1))
        assertTrue(state.copy(renderedFrameCount = 2).canDismissReturnCover(previousFrameCount = 1))
        assertFalse(state.copy(waitingForPlay = true).canDismissReturnCover(previousFrameCount = 0))
        assertTrue(state.copy(isAudioOnly = true).canDismissReturnCover(previousFrameCount = 0))
    }

    @Test
    fun partialLoadingCannotReplaceTheRetainedDetail() {
        val page = VideoPageViewModel()
        val state = video(part)
        page.rememberDetail(state) { version }
        page.rememberDetail(video(other).copy(detailLoading = true)) { version }

        assertSame(state.detail, page.presentationFor(version.viewer)?.detail?.detail)
        assertNull(page.presentationFor(version.viewer + 1))
    }

    @Test
    fun changesRequireFreshDetailAndAccountChangeDropsThePreviousPosition() {
        val page = VideoPageViewModel()
        val state = video(part)
        page.rememberDetail(state) { version }
        page.rememberDeparture(state, positionMs = 43_000, viewer = version.viewer)

        assertNull(page.restore(route, version.viewer) { PlaybackDetailVersion(version.viewer, 1) }.detail)
        assertNull(page.restore(route, version.viewer) { PlaybackDetailVersion(version.viewer, 0) }.detail)
        val restored = page.restore(route, version.viewer + 1) { error("No retained detail for this account") }
        assertEquals(route, restored.target)
        assertNull(restored.detail)
        assertNull(restored.positionMs)
    }

    private fun video(target: VideoTarget.Ugc) = VideoPlaybackState(
        biz = PlayBiz.UGC,
        ids = ResolvedVideoIds(aid = target.aid, cid = target.cid),
        detail = VideoDetail(title = "Video ${target.aid}"),
        playbackSource = PlaybackSource(
            biz = PlayBiz.UGC,
            durationMs = 90_000,
            streams = emptyList(),
            audios = emptyList(),
            qualityOptions = emptyList(),
            resumePositionMs = null,
            isPreview = false,
            supportProject = false,
            supplementType = null,
        ),
        target = target,
    )
}
