package com.dhs0319.bills.feature.video

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.history.WatchLaterRepository
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.playback.VideoAudioTrack
import com.dhs0319.bills.core.playback.VideoPlaybackController
import com.dhs0319.bills.core.playback.subtitle.VideoSubtitleRepository
import com.dhs0319.bills.core.playback.subtitle.VideoSubtitleSession
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.PlayerBufferProfile
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoCdnMode
import com.dhs0319.bills.core.model.VideoDownloadKind
import com.dhs0319.bills.core.model.VideoDownloadMeta
import com.dhs0319.bills.core.model.VideoDownloadRequest
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import com.dhs0319.bills.core.model.isSameEntry
import com.dhs0319.bills.feature.video.action.VideoActionController
import com.dhs0319.bills.feature.video.action.VideoActionUiState
import com.dhs0319.bills.core.video.VideoActionRepository
import com.dhs0319.bills.core.video.VideoDetailRepository
import com.dhs0319.bills.core.video.VideoFavoriteFolder
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
class VideoViewModel @Inject constructor(
    private val playbackController: VideoPlaybackController,
    private val playerSettings: AppSettings,
    private val videoActionRepository: VideoActionRepository,
    private val watchLaterRepository: WatchLaterRepository,
    private val videoDetailRepository: VideoDetailRepository,
    subtitleRepository: VideoSubtitleRepository
) : ViewModel() {

    private val targetStack = ArrayDeque<VideoTarget>()
    private val _watchLaterMessage = MutableStateFlow<String?>(null)
    val watchLaterMessage = _watchLaterMessage.asStateFlow()
    internal val watchLaterQueue = playbackController.watchLaterQueue
    private val addingToWatchLater = mutableSetOf<Long>()
    private var commentSeekJob: Job? = null

    val player: StateFlow<Player?> = playbackController.player
    val videoState: StateFlow<VideoPlaybackState> = playbackController.videoState
    val playbackProgress: StateFlow<PlaybackProgress> = playbackController.playbackProgress
    internal val segmentMarkers = playbackController.segmentMarkers
    internal val skipPrompt = playbackController.skipPrompt
    internal val activateSegmentPrompt = playbackController::activateSegmentPrompt
    internal val dismissSegmentPrompt = playbackController::dismissSegmentPrompt
    val downloadSpeedBytesPerSecond: StateFlow<Long> = playbackController.downloadSpeedBytesPerSecond
    val sleepTimerState = playbackController.sleepTimerState
    val settingsState = playerSettings.state
    internal val subtitles = VideoSubtitleSession(viewModelScope, subtitleRepository)
    internal val danmakuState = playbackController.danmakuState

    internal val webDetails = videoDetailRepository.web
    private val videoActions = VideoActionController(videoActionRepository, viewModelScope, webDetails)
    internal val actionUiState: StateFlow<VideoActionUiState> = videoActions.state

    init {
        viewModelScope.launch {
            playbackController.currentTarget.collect { playbackTarget ->
                val target = (playbackTarget as? StreamPlaybackTarget.Video)?.target
                if (target == null) targetStack.clear()
                else if (target != currentTarget()) replaceCurrent(target)
            }
        }
        viewModelScope.launch {
            var lastIds: ResolvedVideoIds? = null
            videoState.collect { state ->
                if (lastIds != state.ids) {
                    lastIds = state.ids
                    subtitles.setSource(state.ids)
                }
                videoActions.sync(state.ids.aid, state.detail, state.detailLoading)
            }
        }
    }

    private fun replaceCurrent(target: VideoTarget) {
        targetStack.removeLastOrNull()
        targetStack.addLast(target)
    }

    private fun resetStack(target: VideoTarget) {
        targetStack.clear()
        targetStack.addLast(target)
    }

    fun openRoot(target: VideoTarget) {
        val playing = (playbackController.currentTarget.value as? StreamPlaybackTarget.Video)?.target
        val state = videoState.value
        val samePart = when (target) {
            is VideoTarget.Ugc -> target.cid <= 0L || target.cid == state.ids.cid
            is VideoTarget.Pgc -> target.epId <= 0L || target.epId == state.ids.epId
            is VideoTarget.Pugv -> target.epId <= 0L || target.epId == state.ids.epId
        }
        val changedResume = state.playbackSource == null && target.resumePosition != null &&
            target.resumePosition != playing?.resumePosition
        if (target.isSameEntry(playing) && samePart && !changedResume) {
            subtitles.onVideoOpened()
            return
        }
        resetStack(target)
        openVideo(target)
    }

    fun restoreRootIfNeeded(
        target: VideoTarget,
        replaceSession: Boolean,
        autoPlay: Boolean?,
        page: VideoPageViewModel,
    ): Boolean {
        // The stack is already populated while the first open is waiting for player settings.
        if (!replaceSession &&
            (currentTarget() != null || playbackController.currentTarget.value is StreamPlaybackTarget.Video)
        ) return false
        val restored = page.restore(target, detailViewer(), ::playbackDetailVersion)
        resetStack(restored.target)
        subtitles.onVideoOpened()
        playbackController.restoreVideo(restored, autoPlay)
        return true
    }

    internal fun playbackDetailVersion(aid: Long) = videoActionRepository.playbackDetailVersion(aid)

    internal fun detailViewer(): Long = videoActionRepository.currentMid()

    fun playWatchLater(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoTarget? =
        playbackController.playWatchLater(tab, asc, page)?.also(::resetStack)

    fun playSpacePlaylist(playlist: SpacePlaylist): VideoTarget? =
        playbackController.playSpacePlaylist(playlist)?.also(::resetStack)

    internal fun selectWatchLater(index: Int) {
        subtitles.onVideoOpened()
        playbackController.selectWatchLater(index)
    }

    internal fun toggleQueueOrder() {
        viewModelScope.launch {
            try {
                if (playbackController.toggleQueueOrder()) subtitles.onVideoOpened()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _watchLaterMessage.value = "切换播放顺序失败，请重试"
            }
        }
    }

    internal fun loadMoreWatchLater(previous: Boolean) = playbackController.loadMoreWatchLater(previous)

    fun openTarget(target: VideoTarget) {
        val current = currentTarget()
        if (current == target) return
        if (target.isSameEntry(current)) replaceCurrent(target) else targetStack.addLast(target)
        openVideo(target)
    }

    fun popPage(): Boolean {
        if (targetStack.size <= 1) return false
        targetStack.removeLast()
        openVideo(targetStack.last())
        return true
    }

    fun togglePlayPause() {
        val state = videoState.value
        if (state.playRequested) {
            playbackController.pause()
        } else {
            playbackController.play()
        }
    }

    fun replay() {
        playbackController.seekTo(0L)
        playbackController.play()
    }

    fun toggleLike() {
        videoActions.toggleLike()
    }

    fun toggleDislike() {
        videoActions.toggleDislike()
    }

    fun retryTeamFollowing() = videoActions.retryTeamFollowing()

    fun toggleFollow(mid: Long) {
        videoActions.toggleFollow(mid)
    }

    fun isLoggedIn(): Boolean = videoActionRepository.isLoggedIn()

    fun submitCoins(amount: Int, onSuccess: () -> Unit) {
        videoActions.submitCoins(amount, onSuccess)
    }

    fun loadFavoriteFolders(onLoaded: (List<VideoFavoriteFolder>) -> Unit) {
        videoActions.loadFavoriteFolders(onLoaded)
    }

    internal suspend fun loadSeasonPublishTimes(aid: Long, seasonId: Long): Map<Long, Long> {
        return try {
            videoDetailRepository.fetchSeasonPublishTimes(aid, seasonId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e("VideoViewModel", e) { "加载合集发布时间失败" }
            emptyMap()
        }
    }

    internal suspend fun loadPageCovers(aid: Long): Map<Long, String> {
        return try {
            videoDetailRepository.fetchPageCovers(aid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e("VideoViewModel", e) { "加载分P封面失败" }
            emptyMap()
        }
    }

    fun saveFavoriteFolders(
        aid: Long,
        viewer: Long,
        originalFolderIds: Set<Long>,
        selectedFolderIds: Set<Long>,
        onSuccess: () -> Unit
    ) {
        videoActions.saveFavoriteFolders(aid, viewer, originalFolderIds, selectedFolderIds, onSuccess)
    }

    fun consumeActionMessage() {
        videoActions.consumeMessage()
    }

    fun addToWatchLater(aid: Long) {
        if (!addingToWatchLater.add(aid)) return
        viewModelScope.launch {
            try {
                watchLaterRepository.addVideo(aid)
                _watchLaterMessage.value = "已加入稍后再看"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("VideoViewModel", e) { "加入稍后再看失败" }
                _watchLaterMessage.value = e.message?.takeIf(String::isNotBlank) ?: "加入稍后再看失败"
            } finally {
                addingToWatchLater.remove(aid)
            }
        }
    }

    fun consumeWatchLaterMessage() {
        _watchLaterMessage.value = null
    }

    fun consumeDislikeThanks() {
        videoActions.consumeDislikeThanks()
    }

    fun pause(page: VideoPageViewModel): Boolean {
        val state = videoState.value
        page.rememberDeparture(state, playbackProgress.value.positionMs, detailViewer())
        val wasPlaying = state.playWhenReady
        if (wasPlaying) {
            playbackController.pause()
        }
        return wasPlaying
    }

    fun resume() {
        playbackController.play()
    }

    fun switchQuality(quality: Int) {
        playbackController.switchVideoQuality(quality)
    }

    private var switchModeJob: Job? = null

    internal fun setAudioOnly(enabled: Boolean, onFailure: () -> Unit) {
        if (switchModeJob?.isActive == true || videoState.value.isAudioOnly == enabled) return
        switchModeJob = viewModelScope.launch {
            val switched = if (enabled) {
                playbackController.switchVideoToAudioOnly()
            } else {
                playbackController.restoreVideoFromAudioOnly()
            }
            if (!switched) onFailure()
        }
    }

    internal fun loadSubtitleTracks() {
        subtitles.setSource(videoState.value.ids)
        subtitles.loadTracks()
    }

    internal fun playAudioTrack(track: VideoAudioTrack) {
        if (!videoState.value.isAudioOnly || videoState.value.isPreparing || switchModeJob?.isActive == true) return
        when (track) {
            is VideoAudioTrack.WatchLater -> selectWatchLater(track.index)
            is VideoAudioTrack.Part -> switchPage(track.cid)
            is VideoAudioTrack.Episode -> switchEpisode(track.target)
        }
    }

    private fun openVideo(target: VideoTarget, audioOnly: Boolean = false) {
        subtitles.onVideoOpened()
        playbackController.openVideo(target, audioOnly = audioOnly)
    }

    fun updateVideoCdnMode(mode: VideoCdnMode) {
        viewModelScope.launch {
            playerSettings.setVideoCdnMode(mode)
        }
    }

    fun setSleepTimer(minutes: Int, isCustom: Boolean = false) {
        playbackController.setSleepTimer(minutes, isCustom)
    }

    fun seekTo(positionMs: Long) {
        playbackController.seekTo(positionMs)
    }

    fun seekToFromComment(positionMs: Long, onLocated: (Long) -> Unit) {
        commentSeekJob?.cancel()
        val target = playbackController.currentTarget.value as? StreamPlaybackTarget.Video ?: return
        val shouldStartPlayback = videoState.value.waitingForPlay
        playbackController.seekTo(positionMs)
        if (shouldStartPlayback) playbackController.play()
        commentSeekJob = viewModelScope.launch {
            val state = videoState.first { state ->
                playbackController.currentTarget.value != target ||
                    state.error != null ||
                    (!state.isPreparing && (state.playerError != null ||
                        (!state.waitingForPlay && state.playbackSource != null)))
            }
            if (playbackController.currentTarget.value != target || state.error != null || state.playerError != null) {
                return@launch
            }
            onLocated(playbackProgress.value.positionMs)
        }
    }

    fun setSpeed(speed: Float) {
        playbackController.setSpeed(speed)
    }

    fun updateBackgroundPlayback(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setBackgroundPlayback(enabled)
        }
    }

    fun updateInAppMiniPlayer(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setInAppMiniPlayer(enabled)
        }
    }

    fun updateReportPlayback(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setReportPlayback(enabled)
        }
    }

    fun updateBufferProfile(profile: PlayerBufferProfile) {
        viewModelScope.launch {
            playerSettings.setBufferProfile(profile)
        }
    }

    fun updatePreferSoftwareDecode(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setPreferSoftwareDecode(enabled)
        }
    }

    fun updateDecoderFallback(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setDecoderFallback(enabled)
        }
    }

    fun updateAutoRotateFullscreen(enabled: Boolean) {
        viewModelScope.launch {
            playerSettings.setAutoRotateFullscreen(enabled)
        }
    }

    fun updateGestureSpeed(speed: Float) {
        viewModelScope.launch {
            playerSettings.setGestureSpeed(speed)
        }
    }

    fun updateDanmaku(config: DanmakuConfig) {
        viewModelScope.launch {
            playerSettings.setDanmaku(config)
        }
    }

    fun switchPage(cid: Long) {
        val pageTarget = currentTarget() as? VideoTarget.Ugc ?: return
        val ids = videoState.value.ids
        if (ids.cid == cid) return
        if (ids.aid <= 0L || cid <= 0L) return
        val nextTarget = VideoTarget.Ugc(
            aid = ids.aid,
            cid = cid,
            bvid = ids.bvid,
            src = pageTarget.src
        )
        switchEpisode(nextTarget)
    }

    fun switchEpisode(target: VideoTarget) {
        val cur = currentTarget() ?: return
        if (cur == target) return
        replaceCurrent(target)
        openVideo(target, audioOnly = videoState.value.isAudioOnly)
    }

    fun currentDownloadRequest(
        kind: VideoDownloadKind,
        videoQuality: Int,
        audioQuality: Int
    ): VideoDownloadRequest? {
        val state = videoState.value
        state.detail ?: return null
        currentTarget() ?: return null
        val ids = state.ids
        if (!ids.hasAny) return null
        val meta = buildDownloadMeta()
        return VideoDownloadRequest(
            biz = state.biz,
            aid = ids.aid,
            cid = ids.cid,
            bvid = ids.bvid,
            epId = ids.epId,
            seasonId = ids.seasonId,
            kind = kind,
            videoQuality = videoQuality,
            audioQuality = audioQuality,
            meta = meta
        )
    }

    private fun buildDownloadMeta(): VideoDownloadMeta {
        val detail = videoState.value.detail
        val cid = videoState.value.ids.cid.takeIf { it > 0L }
        val part = detail?.pages?.firstOrNull { it.cid == cid }
        val title = detail?.let {
            listOfNotNull(
                it.title.takeIf(String::isNotBlank),
                part?.part?.takeIf(String::isNotBlank)
            ).joinToString(" - ").takeIf(String::isNotBlank)
        }
        return VideoDownloadMeta(
            title = title,
            cover = detail?.cover,
            ownerUid = detail?.owner?.mid?.takeIf { it > 0L },
            ownerName = detail?.owner?.name?.takeIf(String::isNotBlank)
        )
    }

    private fun currentTarget(): VideoTarget? {
        return targetStack.lastOrNull()
    }
}
