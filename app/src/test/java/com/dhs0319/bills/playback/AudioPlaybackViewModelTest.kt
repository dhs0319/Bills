package com.dhs0319.bills.playback

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.infra.player.EngineSource
import com.dhs0319.bills.infra.player.PlayerConfig
import com.dhs0319.bills.infra.player.PlayerEngine
import com.dhs0319.bills.infra.player.PlayerPlaybackState
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class AudioPlaybackViewModelTest {
    @Test
    fun closingPlayingOrPausedAudioClearsTheSource() {
        for (playWhenReady in listOf(true, false)) {
            val source = audio()
            val engine = FakeEngine(source, PlayerPlaybackState(playWhenReady = playWhenReady))
            AudioPlaybackViewModel(engine).close(source)
            assertNull(engine.currentSource.value)
            assertEquals(1, engine.stopCount)
        }
    }

    @Test
    fun bufferingAudioCanBePausedAndResumedWithoutReplacingTheSource() {
        val source = audio()
        val engine = FakeEngine(source, PlayerPlaybackState(playWhenReady = true, playbackState = PlaybackState.Buffering))
        val viewModel = AudioPlaybackViewModel(engine)
        viewModel.togglePlayPause(source)
        assertEquals(1, engine.pauseCount)
        assertSame(source, engine.currentSource.value)
        viewModel.togglePlayPause(source)
        assertEquals(1, engine.playCount)
        assertEquals(0, engine.stopCount)
    }

    @Test
    fun staleControlsCannotAffectReplacedOrStoppedPlayback() {
        val original = audio()
        for (replacement in listOf(audio("other"), audio(), EngineSource.LiveFlv("live"), null)) {
            val engine = FakeEngine(replacement)
            val viewModel = AudioPlaybackViewModel(engine)
            viewModel.togglePlayPause(original)
            viewModel.close(original)
            assertSame(replacement, engine.currentSource.value)
            assertEquals(0, engine.playCount + engine.pauseCount + engine.stopCount)
        }
    }

    @Test
    fun audioControlsNeverOperateOnVideoSources() {
        val videos = listOf(
            EngineSource.Progressive(emptyList()),
            EngineSource.SingleFileDash("video"),
            EngineSource.LocalMerged("video"),
            EngineSource.LiveFlv("live")
        )
        for (source in videos) {
            val engine = FakeEngine(source)
            val viewModel = AudioPlaybackViewModel(engine)
            viewModel.togglePlayPause(source)
            viewModel.close(source)
            assertSame(source, engine.currentSource.value)
            assertEquals(0, engine.playCount + engine.pauseCount + engine.stopCount)
        }
    }

    @Test
    fun endedAndFailedAudioUseTheEngineReplayAndRecoveryPath() {
        for (state in listOf(
            PlayerPlaybackState(playWhenReady = true, playbackState = PlaybackState.Ended),
            PlayerPlaybackState(playWhenReady = true, errorMessage = "failed")
        )) {
            val source = audio()
            val engine = FakeEngine(source, state)
            AudioPlaybackViewModel(engine).togglePlayPause(source)
            assertEquals(1, engine.playCount)
            assertEquals(0, engine.pauseCount)
        }
    }

    private fun audio(url: String = "audio") = EngineSource.Progressive(
        listOf(EngineSource.ProgressiveSegment(url, 60_000L)),
        isAudioOnly = true
    )

    private class FakeEngine(source: EngineSource?, state: PlayerPlaybackState = PlayerPlaybackState()) : PlayerEngine {
        override val player = MutableStateFlow<Player?>(null)
        override val currentSource = MutableStateFlow(source)
        override val playbackState = MutableStateFlow(state)
        override val playbackProgress = MutableStateFlow(PlaybackProgress())
        override val downloadSpeedBytesPerSecond = MutableStateFlow(0L)
        var playCount = 0
        var pauseCount = 0
        var stopCount = 0

        override fun play() {
            playCount++
            playbackState.value = playbackState.value.copy(playWhenReady = true)
        }

        override fun pause() {
            pauseCount++
            playbackState.value = playbackState.value.copy(playWhenReady = false)
        }

        override fun stopForReuse() {
            stopCount++
            currentSource.value = null
            playbackState.value = PlayerPlaybackState()
        }

        override fun updateConfig(config: PlayerConfig) = Unit
        override suspend fun setSource(source: EngineSource, startPositionMs: Long?, playWhenReady: Boolean,
                                       metadata: MediaMetadata?, requestStartedAtMs: Long?) = Unit
        override fun setSpeed(speed: Float) = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setMediaMetadata(metadata: MediaMetadata) = Unit
        override fun release() = Unit
    }
}
