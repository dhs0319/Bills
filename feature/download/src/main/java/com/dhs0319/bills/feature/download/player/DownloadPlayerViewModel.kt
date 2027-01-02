package com.dhs0319.bills.feature.download.player

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.download.VideoDownloadRepository
import com.dhs0319.bills.core.playback.DownloadPlaybackController
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.DownloadPlaybackStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

@HiltViewModel
class DownloadPlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val playbackController: DownloadPlaybackController,
    private val playerSettings: AppSettings,
    downloadRepository: VideoDownloadRepository
) : ViewModel() {

    private val taskId = savedStateHandle.get<Long>("taskId") ?: 0L
    private val danmakuSession = OfflineDanmakuSession(
        scope = viewModelScope,
        repository = downloadRepository
    )

    val player = playbackController.player
    val state = playbackController.state
    val playbackProgress = playbackController.playbackProgress
    // 界面与弹幕过滤共用一次读取，首个值来自持久化设置，避免按临时默认值重复加载。
    val settingsState = playerSettings.state.shareIn(viewModelScope, SharingStarted.WhileSubscribed(), replay = 1)
    val danmakuState = danmakuSession.state
    private var closed = false

    init {
        viewModelScope.launch {
            settingsState.map { it.danmaku.weightFilterLevel }
                .distinctUntilChanged()
                .collect {
                    if (closed) return@collect
                    danmakuSession.bind(taskId, forceReload = true)
                    danmakuSession.onTick(playbackProgress.value.positionMs)
                }
        }
        viewModelScope.launch {
            playbackProgress.collect { progress ->
                danmakuSession.onTick(progress.positionMs)
            }
        }
        viewModelScope.launch {
            playbackController.open(taskId)
        }
    }

    fun togglePlayPause() {
        val state = state.value
        if (state.playWhenReady && state.playbackStatus != DownloadPlaybackStatus.ENDED && state.error == null) {
            playbackController.pause()
        } else {
            playbackController.play()
        }
    }

    fun seekTo(positionMs: Long) {
        playbackController.seekTo(positionMs)
    }

    fun pause() {
        playbackController.pause()
    }

    fun setSpeed(speed: Float) {
        playbackController.setSpeed(speed)
    }

    fun updateDanmaku(config: DanmakuConfig) {
        viewModelScope.launch {
            playerSettings.setDanmaku(config)
        }
    }

    fun updateBackgroundPlayback(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setBackgroundPlayback(enabled)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        danmakuSession.clear()
        playbackController.release()
    }

    override fun onCleared() {
        close()
        super.onCleared()
    }
}
