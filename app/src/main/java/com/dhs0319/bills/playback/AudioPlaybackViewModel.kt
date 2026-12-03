package com.dhs0319.bills.playback

import androidx.lifecycle.ViewModel
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.infra.player.EngineSource
import com.dhs0319.bills.infra.player.PlayerEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AudioPlaybackViewModel @Inject constructor(
    private val playerEngine: PlayerEngine
) : ViewModel() {
    val player = playerEngine.player
    val currentSource = playerEngine.currentSource
    val playbackState = playerEngine.playbackState
    val playbackProgress = playerEngine.playbackProgress

    fun togglePlayPause(source: EngineSource) {
        if (!source.isAudioOnly || playerEngine.currentSource.value !== source) return
        val state = playbackState.value
        if (state.playWhenReady && state.playbackState != PlaybackState.Ended && state.errorMessage == null) {
            playerEngine.pause()
        } else {
            playerEngine.play()
        }
    }

    fun close(source: EngineSource) {
        if (source.isAudioOnly && playerEngine.currentSource.value === source) {
            playerEngine.stopForReuse()
        }
    }
}
