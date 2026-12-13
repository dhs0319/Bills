package com.dhs0319.bills.playback

import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.PlayerPlaybackPrefs
import com.dhs0319.bills.core.model.StreamPlaybackSessionState
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackHostModeTest {
    private val video = StreamPlaybackSessionState(
        target = StreamPlaybackTarget.Video(VideoTarget.Ugc(1L, 2L)),
        playbackState = PlaybackState.Ready,
        playWhenReady = true
    )
    private val audio = video.copy(isAudioOnly = true)
    private val live = StreamPlaybackSessionState(target = StreamPlaybackTarget.Live(LiveRoute(42L)))
    private val listen = StreamPlaybackSessionState()
    private val prefs = PlayerPlaybackPrefs(inAppMiniPlayer = true, backgroundAudioPlayback = true)

    @Test
    fun audioControlsFollowTheOriginAndBothSettings() {
        for (mini in listOf(false, true)) {
            for (background in listOf(false, true)) {
                val settings = prefs.copy(inAppMiniPlayer = mini, backgroundAudioPlayback = background)
                assertEquals(mini || background, audio.canMinimize(settings))
                assertEquals(
                    if (mini || background) MiniPlayerKind.VideoAudio else null,
                    audio.miniPlayerKind(PlaybackHostMode.Mini, settings, false)
                )
                assertEquals(
                    if (background) MiniPlayerKind.Listen else null,
                    listen.miniPlayerKind(PlaybackHostMode.Hidden, settings, false)
                )
                for (state in listOf(video, live)) {
                    assertEquals(mini, state.canMinimize(settings))
                    assertEquals(
                        if (mini) MiniPlayerKind.Video else null,
                        state.miniPlayerKind(PlaybackHostMode.Mini, settings, false)
                    )
                }
            }
        }
    }

    @Test
    fun detailPagesAndExpandedPlaybackNeverShowAnotherPlayer() {
        for (state in listOf(audio, video, live, listen)) {
            for (mode in PlaybackHostMode.entries) {
                assertNull(state.miniPlayerKind(mode, prefs, true))
            }
            assertNull(state.miniPlayerKind(PlaybackHostMode.Expanded, prefs, false))
        }
        assertNull(audio.miniPlayerKind(PlaybackHostMode.Hidden, prefs, false))
        assertNull(listen.miniPlayerKind(PlaybackHostMode.Mini, prefs, false))
    }

    @Test
    fun audioCanResumeOrRetryFromTheSameControl() {
        for (state in listOf(
            audio.copy(playWhenReady = false),
            audio.copy(playbackState = PlaybackState.Ended),
            audio.copy(playerError = "error"),
            audio.copy(waitingForPlay = true)
        )) {
            assertFalse(state.playRequested)
            assertEquals(MiniPlayerKind.VideoAudio, state.miniPlayerKind(PlaybackHostMode.Mini, prefs, false))
        }
    }

    @Test
    fun theNextPartKeepsTheAudioControlDuringPreparation() {
        val preparing = audio.copy(isPreparing = true, playbackState = PlaybackState.Buffering)
        assertTrue(preparing.playRequested)
        assertEquals(MiniPlayerKind.VideoAudio, preparing.miniPlayerKind(PlaybackHostMode.Mini, prefs, false))
        assertEquals(MiniPlayerKind.Video, video.miniPlayerKind(PlaybackHostMode.Mini, prefs, false))
    }

    @Test
    fun ordinaryVideoStillHidesAtTheEndOrBeforeTheFirstPlay() {
        assertFalse(video.copy(waitingForPlay = true).canMinimize(prefs))
        val ended = video.copy(playbackState = PlaybackState.Ended)
        assertFalse(ended.canMinimize(prefs))
        assertTrue(ended.copy(isPreparing = true).canMinimize(prefs))
    }
}
