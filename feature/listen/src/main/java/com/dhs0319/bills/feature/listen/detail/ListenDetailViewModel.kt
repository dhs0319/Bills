package com.dhs0319.bills.feature.listen.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.listen.ListenRepository
import com.dhs0319.bills.core.playback.VideoPlaybackController
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.feature.listen.playback.ListenPlaybackTarget
import com.dhs0319.bills.infra.player.EngineSource
import com.dhs0319.bills.infra.player.PlayerEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ListenDetailViewModel @Inject constructor(
    private val listenRepo: ListenRepository,
    private val playerEngine: PlayerEngine,
    private val videoPlaybackController: VideoPlaybackController,
    private val appSettings: AppSettings
) : ViewModel() {

    companion object {
        private const val TAG = "ListenDetailVM"
    }

    private val _uiState = MutableStateFlow(ListenDetailUiState())
    val uiState = _uiState.asStateFlow()
    val sleepTimerState = videoPlaybackController.sleepTimerState

    private var currentOid = -1L
    private var currentItemType = -1
    private var currentSubId = -1L
    private var loadJob: Job? = null
    private var activeSource: EngineSource? = null
    private var backgroundAudioPlaybackEnabled = false
    val playbackProgress = playerEngine.playbackProgress.filter {
        val source = activeSource as? EngineSource.Progressive
        val audioUrl = _uiState.value.audioUrl
        source != null && playerEngine.currentSource.value === source &&
            source.segments.any { it.url == audioUrl }
    }

    init {
        viewModelScope.launch {
            appSettings.backgroundAudioPlayback.collect { backgroundAudioPlaybackEnabled = it }
        }
        viewModelScope.launch {
            combine(
                playerEngine.currentSource,
                playerEngine.playbackState
            ) { source, state -> source to state }.collect { (source, state) ->
                val audioUrl = _uiState.value.audioUrl
                val isListenSource = audioUrl != null &&
                    (source as? EngineSource.Progressive)?.segments?.any { it.url == audioUrl } == true
                if (!isListenSource) return@collect
                _uiState.update {
                    it.copy(
                        isPreparing = state.playbackState == PlaybackState.Buffering,
                        playWhenReady = state.playWhenReady && state.playbackState != PlaybackState.Ended && state.errorMessage == null,
                        errorMessage = state.errorMessage
                    )
                }
            }
        }
    }

    fun load(oid: Long, itemType: Int, subId: Long, title: String, author: String, cover: String) {
        if (oid <= 0L || itemType <= 0 || subId <= 0L) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "听视频参数无效") }
            return
        }
        if (currentOid == oid && currentItemType == itemType && currentSubId == subId &&
            _uiState.value.audioUrl != null && activeSource != null && playerEngine.currentSource.value === activeSource
        ) {
            return
        }
        currentOid = oid
        currentItemType = itemType
        currentSubId = subId
        loadJob?.cancel()
        val source = playerEngine.currentSource.value as? EngineSource.Progressive
        val target = ListenPlaybackTarget.from(playerEngine.player.value?.mediaMetadata)
        if (source?.isAudioOnly == true && target?.oid == oid && target.itemType == itemType && target.subId == subId) {
            activeSource = source
            val state = playerEngine.playbackState.value
            val progress = playerEngine.playbackProgress.value
            _uiState.value = ListenDetailUiState(
                audioUrl = source.segments.firstOrNull()?.url,
                isPreparing = state.playbackState == PlaybackState.Buffering,
                playWhenReady = state.playWhenReady && state.playbackState != PlaybackState.Ended && state.errorMessage == null,
                initialPositionMs = progress.positionMs,
                durationMs = progress.durationMs.takeIf { it > 0L } ?: source.segments.firstOrNull()?.durationMs ?: 0L,
                errorMessage = state.errorMessage
            )
            return
        }
        loadJob = viewModelScope.launch {
            try {
                _uiState.value = ListenDetailUiState(isLoading = true)
                val info = listenRepo.fetchPlayUrl(oid, itemType, subId)
                currentCoroutineContext().ensureActive()
                val audioUrl = info.audioUrl
                if (audioUrl.isNullOrEmpty()) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isPreparing = false,
                            errorMessage = "当前内容不可播放"
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isPreparing = true,
                        playWhenReady = true,
                        audioUrl = audioUrl,
                        durationMs = info.durationMs,
                        errorMessage = null
                    )
                }
                val source = EngineSource.Progressive(
                    segments = listOf(EngineSource.ProgressiveSegment(audioUrl, info.durationMs, info.audioBackupUrls)),
                    isAudioOnly = true
                )
                playerEngine.setSource(
                    source = source,
                    startPositionMs = 0L,
                    playWhenReady = true,
                    metadata = ListenPlaybackTarget(oid, itemType, subId, title, author, cover).toMediaMetadata()
                )
                activeSource = playerEngine.currentSource.value
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "获取播放地址失败" }
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isPreparing = false,
                        playWhenReady = false,
                        errorMessage = e.message ?: "加载失败"
                    )
                }
            }
        }
    }

    fun loadCurrentAudio() {
        loadJob?.cancel()
        loadJob = null
        val source = playerEngine.currentSource.value as? EngineSource.Progressive
        val segment = source?.takeIf { it.isAudioOnly }?.segments?.firstOrNull()
        if (source == null || segment == null) {
            activeSource = null
            _uiState.value = ListenDetailUiState(errorMessage = "当前没有可播放的音频")
            return
        }

        activeSource = source
        val state = playerEngine.playbackState.value
        val progress = playerEngine.playbackProgress.value
        _uiState.value = ListenDetailUiState(
            audioUrl = segment.url,
            isPreparing = state.playbackState == PlaybackState.Buffering,
            playWhenReady = state.playWhenReady && state.playbackState != PlaybackState.Ended && state.errorMessage == null,
            initialPositionMs = progress.positionMs,
            durationMs = progress.durationMs.takeIf { it > 0L } ?: segment.durationMs ?: 0L,
            errorMessage = state.errorMessage
        )
    }

    fun restoreVideoAudio(onRestored: () -> Unit) {
        viewModelScope.launch {
            try {
                videoPlaybackController.restoreVideoFromAudioOnly()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "restore video after audio playback failed msg=${e.message}" }
            } finally {
                onRestored()
            }
        }
    }

    fun togglePlayPause() {
        if (_uiState.value.playWhenReady) {
            playerEngine.pause()
        } else {
            playerEngine.play()
        }
    }

    fun seekTo(positionMs: Long) {
        playerEngine.seekTo(positionMs)
    }

    fun setSleepTimer(minutes: Int, isCustom: Boolean = false) {
        videoPlaybackController.setSleepTimer(minutes, isCustom)
    }

    override fun onCleared() {
        if (!backgroundAudioPlaybackEnabled && activeSource != null && playerEngine.currentSource.value === activeSource) {
            playerEngine.stopForReuse()
        }
        super.onCleared()
    }
}

data class ListenDetailUiState(
    val isLoading: Boolean = false,
    val isPreparing: Boolean = false,
    val audioUrl: String? = null,
    val durationMs: Long = 0L,
    val initialPositionMs: Long = 0L,
    val playWhenReady: Boolean = false,
    val errorMessage: String? = null
)
