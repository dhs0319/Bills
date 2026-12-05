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
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.StreamPlaybackSessionState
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
    val sessionState = playbackSession.sessionState
    val backgroundPlaybackEnabled = playerSettings.state
        .map { it.playback.backgroundPlayback }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = false
        )
    val miniPlayerAvailable = playerSettings.state
        .combine(sessionState) { settings, state ->
            settings.playback.inAppMiniPlayer && when (state.target) {
                is StreamPlaybackTarget.Video -> !state.waitingForPlay && !state.isFinishedVideo
                is StreamPlaybackTarget.Live -> true
                null -> false
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = false
        )

    private val _hostMode = mutableStateOf(PlaybackHostMode.Hidden)
    val hostMode: PlaybackHostMode
        get() = _hostMode.value
    private var shouldResumeAfterBackgroundPause = false

    init {
        viewModelScope.launch {
            // 结束状态只影响可见性，保留 Mini 模式供下一 P 继续使用。
            combine(currentTarget, playerSettings.state, sessionState) { target, settings, state ->
                val enabled = settings.playback.inAppMiniPlayer && when (state.target) {
                    is StreamPlaybackTarget.Video -> !state.waitingForPlay
                    is StreamPlaybackTarget.Live -> true
                    null -> false
                }
                target to enabled
            }.collect { (target, enabled) ->
                if (target == null) {
                    shouldResumeAfterBackgroundPause = false
                    _hostMode.value = PlaybackHostMode.Hidden
                    return@collect
                }
                if (_hostMode.value == PlaybackHostMode.Mini && !enabled) {
                    _hostMode.value = PlaybackHostMode.Hidden
                }
            }
        }
    }

    fun expand() {
        _hostMode.value = PlaybackHostMode.Expanded
    }

    fun minimize() {
        val state = sessionState.value
        if (
            currentTarget.value is StreamPlaybackTarget.Video &&
            (state.waitingForPlay || state.isFinishedVideo)
        ) {
            close()
            return
        }
        if (!miniPlayerAvailable.value) return
        if (currentTarget.value == null) return
        _hostMode.value = PlaybackHostMode.Mini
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
        if (state.playWhenReady && state.playbackState != PlaybackState.Ended && state.playerError == null) {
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

private val StreamPlaybackSessionState.isFinishedVideo: Boolean
    get() = target is StreamPlaybackTarget.Video &&
        playbackState == PlaybackState.Ended && !isPreparing
