package com.dhs0319.bills.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.playback.LivePlaybackController
import com.dhs0319.bills.core.playback.StreamPlaybackSession
import com.dhs0319.bills.core.playback.VideoPlaybackController
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.PlayerPlaybackPrefs
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlaybackHostViewModel @Inject constructor(
    private val playbackSession: StreamPlaybackSession,
    private val videoPlaybackController: VideoPlaybackController,
    private val livePlaybackController: LivePlaybackController,
    playerSettings: AppSettings
) : ViewModel() {

    val player = playbackSession.player
    val currentTarget = playbackSession.currentTarget
    internal var videoSessionEntryId by mutableStateOf<String?>(null)
    val sessionState = playbackSession.sessionState
    val playbackProgress = videoPlaybackController.playbackProgress
    val playbackPrefs = playerSettings.state.map { it.playback }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerPlaybackPrefs())

    private val _hostMode = mutableStateOf(PlaybackHostMode.Hidden)
    val hostMode: PlaybackHostMode
        get() = _hostMode.value
    private var shouldResumeAfterBackgroundPause = false

    init {
        viewModelScope.launch {
            combine(sessionState, playbackPrefs) { state, prefs -> state to prefs }.collect { (state, prefs) ->
                if (state.target == null) {
                    shouldResumeAfterBackgroundPause = false
                    _hostMode.value = PlaybackHostMode.Hidden
                } else if (_hostMode.value == PlaybackHostMode.Mini && !state.canMinimize(prefs)) {
                    // Preserve Mini while the next part loads, but never leave audio playing without controls.
                    if (state.isAudioOnly) {
                        close()
                    } else if (!prefs.inAppMiniPlayer || state.waitingForPlay) {
                        hide()
                    }
                }
            }
        }
    }

    fun expand() {
        _hostMode.value = PlaybackHostMode.Expanded
    }

    fun minimize() {
        if (currentTarget.value == null) return
        if (sessionState.value.canMinimize(playbackPrefs.value)) {
            _hostMode.value = PlaybackHostMode.Mini
        } else {
            close()
        }
    }

    fun hide() {
        _hostMode.value = PlaybackHostMode.Hidden
    }

    fun openLive(route: LiveRoute) {
        viewModelScope.launch {
            livePlaybackController.openLive(route)
        }
    }

    fun togglePlayPause() {
        val state = sessionState.value
        if (state.playRequested) {
            shouldResumeAfterBackgroundPause = false
            playbackSession.pause()
        } else {
            playbackSession.play()
        }
    }

    fun onEnterBackground() {
        if (!sessionState.value.playWhenReady) {
            shouldResumeAfterBackgroundPause = false
            return
        }
        shouldResumeAfterBackgroundPause = true
        playbackSession.pause()
    }

    fun onReturnForeground() {
        if (!shouldResumeAfterBackgroundPause) return
        shouldResumeAfterBackgroundPause = false
        if (
            currentTarget.value is StreamPlaybackTarget.Video &&
            videoPlaybackController.sleepTimerState.value.hasExpired
        ) return
        if (currentTarget.value != null && !sessionState.value.playWhenReady) {
            playbackSession.play()
        }
    }

    fun close() {
        shouldResumeAfterBackgroundPause = false
        _hostMode.value = PlaybackHostMode.Hidden
        playbackSession.close()
    }
}
