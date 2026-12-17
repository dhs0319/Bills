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
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.PlayerBufferProfile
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
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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

    private val _targetStack = MutableStateFlow<List<VideoTarget>>(emptyList())
    private val _watchLaterMessage = MutableStateFlow<String?>(null)
    val watchLaterMessage = _watchLaterMessage.asStateFlow()
    internal val watchLaterQueue = playbackController.watchLaterQueue
    private val addingToWatchLater = mutableSetOf<Long>()
    private var commentSeekJob: Job? = null

    val player: StateFlow<Player?> = playbackController.player
    val videoState: StateFlow<VideoPlaybackState> = playbackController.videoState
    val playbackProgress: StateFlow<PlaybackProgress> = playbackController.playbackProgress
    val downloadSpeedBytesPerSecond: StateFlow<Long> = playbackController.downloadSpeedBytesPerSecond
    val sleepTimerState = playbackController.sleepTimerState
    val settingsState = playerSettings.state
    internal val subtitles = VideoSubtitleSession(viewModelScope, subtitleRepository)

    internal val webDetails = videoDetailRepository.web
    internal val videoActions = VideoActionController(videoActionRepository, viewModelScope)
    internal val actionUiState: StateFlow<VideoActionUiState> = videoActions.state

    init {
        viewModelScope.launch {
            videoState.map { it.ids }.distinctUntilChanged().collect(subtitles::setSource)
        }
        viewModelScope.launch {
            playbackController.currentTarget.collect { playbackTarget ->
                val target = (playbackTarget as? StreamPlaybackTarget.Video)?.target
                if (target == null) {
                    _targetStack.value = emptyList()
                    return@collect
                }
                val stack = _targetStack.value
                if (stack.lastOrNull() != target) {
                    _targetStack.value = stack.dropLast(1) + target
                }
            }
        }
        viewModelScope.launch {
            videoState.collect { state ->
                videoActions.sync(state.ids.aid, state.detail, state.detailLoading)
            }
        }
    }

    internal val commentSource get() = currentTarget()?.src

    internal val danmakuState = playbackController.danmakuState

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
        _targetStack.value = listOf(target)
        openVideo(target)
    }

    // The stack is already populated while the first open is waiting for player settings.
    fun restoreRootIfNeeded(target: VideoTarget) {
        if (currentTarget() == null && playbackController.currentTarget.value !is StreamPlaybackTarget.Video) {
            openRoot(target)
        }
    }

    fun playWatchLater(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoTarget? {
        val first = playbackController.playWatchLater(tab, asc, page) ?: return null
        _targetStack.value = listOf(first)
        return first
    }

    fun playSpacePlaylist(playlist: SpacePlaylist): VideoTarget? =
        playbackController.playSpacePlaylist(playlist)?.also { _targetStack.value = listOf(it) }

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
        _targetStack.value = when {
            current == null -> listOf(target)
            current.isSameEntry(target) -> _targetStack.value.dropLast(1) + target
            else -> _targetStack.value + target
        }
        openVideo(target)
    }

    fun popPage(): Boolean {
        val stack = _targetStack.value
        if (stack.size <= 1) return false
        val nextStack = stack.dropLast(1)
        val nextTarget = nextStack.last()
        _targetStack.value = nextStack
        openVideo(nextTarget)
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

    fun toggleFollow(mid: Long) {
        videoActions.toggleFollow(mid)
    }

    fun isLoggedIn(): Boolean = videoActionRepository.isLoggedIn()

    fun isSelf(mid: Long): Boolean = mid > 0L && videoActionRepository.currentMid() == mid

    fun submitCoins(amount: Int, onSuccess: () -> Unit) {
        videoActions.submitCoins(amount, onSuccess)
    }

    fun loadFavoriteFolders(onLoaded: (List<com.dhs0319.bills.core.video.VideoFavoriteFolder>) -> Unit) {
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
        originalFolderIds: Set<Long>,
        selectedFolderIds: Set<Long>,
        onSuccess: () -> Unit
    ) {
        videoActions.saveFavoriteFolders(originalFolderIds, selectedFolderIds, onSuccess)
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

    fun pause(): Boolean {
        val wasPlaying = videoState.value.playWhenReady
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

    fun switchAudio(audioId: Int) {
        playbackController.switchVideoAudio(audioId)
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
        _targetStack.value = _targetStack.value.dropLast(1) + target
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
        return _targetStack.value.lastOrNull()
    }
}
