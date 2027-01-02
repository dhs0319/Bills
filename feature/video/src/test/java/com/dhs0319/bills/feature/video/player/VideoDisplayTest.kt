package com.dhs0319.bills.feature.video.player

import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.feature.video.VideoFullscreenPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoDisplayTest {
    private val stream = PlaybackStream.Progressive(
        80, "mp4", "", 1920, 1080, "video/mp4", false, false, false, emptyList()
    )
    private val state = VideoPlaybackState(PlayBiz.UGC, currentStream = stream)

    @Test fun knownStreamDeterminesOrientationBeforeFirstFrame() {
        assertTrue(state.hasLandscapeVideo)
        assertFalse(state.copy(currentStream = stream.copy(width = 1080, height = 1920)).hasLandscapeVideo)
        assertTrue(state.copy(currentStream = stream.copy(width = 1080)).hasLandscapeVideo)
    }

    @Test fun unknownSizeDoesNotTriggerTemporaryRotation() {
        assertFalse(state.copy(currentStream = null).hasLandscapeVideo)
        assertFalse(state.copy(currentStream = stream.copy(height = null)).hasLandscapeVideo)
        assertFalse(state.copy(currentStream = stream.copy(height = 0)).hasLandscapeVideo)
        assertFalse(state.copy(currentStream = stream.copy(width = -1)).hasLandscapeVideo)
    }

    @Test fun decodedSizeOverridesIncorrectOrAbsentStreamMetadata() {
        assertFalse(state.copy(videoWidth = 720, videoHeight = 1280).hasLandscapeVideo)
        val portrait = stream.copy(width = 720, height = 1280)
        assertTrue(state.copy(currentStream = portrait, videoWidth = 1280, videoHeight = 720).hasLandscapeVideo)
        val unknown = stream.copy(width = null, height = null)
        assertTrue(state.copy(currentStream = unknown, videoWidth = 1280, videoHeight = 720).hasLandscapeVideo)
        assertFalse(state.copy(currentStream = unknown, videoWidth = 720, videoHeight = 1280).hasLandscapeVideo)
    }

    @Test fun landscapeRequiresBothConfigurationAndWindowAndCanBeCancelled() {
        val inline = VideoFullscreenPhase.Inline
        val entering = VideoFullscreenPhase.Entering
        assertEquals(entering, inline.next(true, landscape = true, wideWindow = false))
        assertEquals(entering, inline.next(true, landscape = false, wideWindow = true))
        assertEquals(inline, entering.next(false, landscape = false, wideWindow = true))
        assertEquals(inline, inline.next(false, landscape = true, wideWindow = true))
        assertEquals(VideoFullscreenPhase.Rotated, entering.next(true, true, true))
    }

    @Test fun reenterDuringExitIgnoresLatePortraitUntilRotationSettles() {
        val exiting = VideoFullscreenPhase.Rotated.next(false, true, true)
        assertEquals(VideoFullscreenPhase.Exiting, exiting)
        val reentered = exiting.next(true, true, true)
        assertEquals(VideoFullscreenPhase.Rotated, reentered)
        val waiting = reentered.next(true, false, false)
        assertEquals(VideoFullscreenPhase.Entering, waiting)
        assertEquals(VideoFullscreenPhase.Rotated, waiting.next(true, true, true))
        assertEquals(VideoFullscreenPhase.Inline, exiting.next(false, false, false))
    }

    @Test fun alreadyLandscapeDoesNotWaitForPortraitOnExit() {
        val fullscreen = VideoFullscreenPhase.Inline.next(true, true, true)
        assertEquals(VideoFullscreenPhase.AlreadyLandscape, fullscreen)
        assertEquals(VideoFullscreenPhase.Inline, fullscreen.next(false, true, true))
    }
}
