package com.dhs0319.bills.core.playback

import androidx.media3.common.Player
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import android.os.SystemClock
import com.dhs0319.bills.core.auth.AuthRepository
import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.common.network.isNetworkConnectionFailure
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.settings.SponsorBlockSettings
import com.dhs0319.bills.core.video.VideoDetailRepository
import com.dhs0319.bills.core.danmaku.VodDanmakuRepository
import com.dhs0319.bills.core.history.PlaybackHistoryRepository
import com.dhs0319.bills.core.history.WatchLaterRepository
import com.dhs0319.bills.core.live.LiveRepository
import com.dhs0319.bills.core.playback.LivePlaybackController
import com.dhs0319.bills.core.playback.StreamPlaybackSession
import com.dhs0319.bills.core.playback.VideoPlaybackController
import com.dhs0319.bills.core.playback.VideoPlayerRepository
import com.dhs0319.bills.core.model.DanmakuSessionState
import com.dhs0319.bills.core.model.LivePlaybackError
import com.dhs0319.bills.core.model.LivePlaybackViewState
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlayReportParams
import com.dhs0319.bills.core.model.PlaybackAudio
import com.dhs0319.bills.core.model.PlaybackError
import com.dhs0319.bills.core.model.PlaybackHistoryKey
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.PlaybackRequest
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.PlayerSessionState
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.StreamPlaybackSessionState
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoDetailResult
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoSleepTimerState
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import com.dhs0319.bills.core.model.isSameEntry
import com.dhs0319.bills.core.model.VideoCdnMode
import com.dhs0319.bills.core.model.selectPlaybackCdn
import com.dhs0319.bills.core.model.toReportParams
import com.dhs0319.bills.core.model.toPlayableParams
import com.dhs0319.bills.core.model.previewDetail
import com.dhs0319.bills.infra.player.EngineSource
import com.dhs0319.bills.infra.player.PlayerPlaybackState
import com.dhs0319.bills.infra.player.PlayerEngine
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class StreamPlaybackSessionImpl @Inject constructor(
    private val videoRepository: VideoPlayerRepository,
    private val detailRepository: VideoDetailRepository,
    danmakuRepository: VodDanmakuRepository,
    private val playerSettings: AppSettings,
    sponsorSettings: SponsorBlockSettings,
    sponsorRepository: SponsorBlockRepository,
    private val reporter: PlaybackReporter,
    private val authProvider: AuthProvider,
    private val playbackHistoryRepo: PlaybackHistoryRepository,
    watchLaterRepository: WatchLaterRepository,
    authRepository: AuthRepository,
    private val liveRepository: LiveRepository,
    private val playerEngine: PlayerEngine
) : StreamPlaybackSession, VideoPlaybackController, LivePlaybackController {

    //  engine
    override val player: StateFlow<Player?> = playerEngine.player
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = WatchLaterQueue(runtimeScope, watchLaterRepository::fetchPage)
    override val watchLaterQueue = queue.state

    // danmaku
    private val danmakuSession = VodDanmakuSession(scope = runtimeScope, repository = danmakuRepository)
    override val danmakuState: StateFlow<DanmakuSessionState> = danmakuSession.state

    // vod state
    private val vodSession = MutableStateFlow(PlayerSessionState(biz = PlayBiz.UGC))
    private val _videoState = MutableStateFlow(VideoPlaybackState(biz = PlayBiz.UGC))
    override val videoState: StateFlow<VideoPlaybackState> = _videoState.asStateFlow()
    override val playbackProgress: StateFlow<PlaybackProgress> = playerEngine.playbackProgress
    private val sponsorBlock = SponsorBlockSession(
        sponsorSettings.playbackConfig, sponsorRepository::segments, ::currentPlaybackPositionMs, ::seekTo
    )
    override val segmentMarkers = sponsorBlock.markers
    override val skipPrompt = sponsorBlock.prompt
    override val downloadSpeedBytesPerSecond: StateFlow<Long> = playerEngine.downloadSpeedBytesPerSecond
    private val sleepTimer = VideoSleepTimer(runtimeScope, SystemClock::elapsedRealtime) {
        if (_currentTarget.value is StreamPlaybackTarget.Video || hasAudioOnlySource()) pause()
    }
    override val sleepTimerState: StateFlow<VideoSleepTimerState> = sleepTimer.state
    private val prepMu = Mutex()
    private val openId = AtomicLong(0L)
    private var videoLoadScope: CoroutineScope? = null
    private var lastDiscontinuitySeq = 0L
    private var nextPlayWhenReady = true
    private var currentVideoCdnMode = VideoCdnMode.Backup2
    private var selectionJob: Job? = null
    private var pendingVideoSource: EngineSource? = null
    private var pendingVideoSeekToMs: Long? = null
    private var selectionGeneration = 0L
    private var videoAudioHandoff: VideoAudioHandoff? = null
    private var liveOpenGeneration = 0L
    private var liveLoadJob: Job? = null
    private var livePlayWhenReady = true

    // live state
    private val _liveState = MutableStateFlow(LivePlaybackViewState())
    override val liveState: StateFlow<LivePlaybackViewState> = _liveState.asStateFlow()

    // session state
    private val _currentTarget = MutableStateFlow<StreamPlaybackTarget?>(null)
    override val currentTarget: StateFlow<StreamPlaybackTarget?> = _currentTarget.asStateFlow()
    private val _sessionState = MutableStateFlow(StreamPlaybackSessionState())
    override val sessionState: StateFlow<StreamPlaybackSessionState> = _sessionState.asStateFlow()

    init {
        runtimeScope.launch {
            authRepository.currentMidFlow.drop(1).collect { queue.clear() }
        }
        runtimeScope.launch {
            val endedVideo = videoState.map { state ->
                state.takeIf { it.playbackState == PlaybackState.Ended }
            }.distinctUntilChanged()
            combine(
                endedVideo,
                playerSettings.autoPlayNextPart,
                watchLaterQueue
            ) { state, autoParts, playlist ->
                if (state == null || (!autoParts && playlist == null)) null else Triple(state, autoParts, playlist)
            }.filterNotNull().collect { (state, autoParts, playlist) ->
                if (!nextPlayWhenReady || state !== videoState.value || playlist !== watchLaterQueue.value) return@collect
                val target = (_currentTarget.value as? StreamPlaybackTarget.Video)?.target ?: return@collect
                val next = nextVideoTarget(target, state, autoParts, playlist) ?: return@collect
                if (playlist != null) queue.select(playlist.nextIndex)
                openVideoInternal(
                    target = next,
                    seekToMs = if (playlist == null) 0L else null,
                    autoPlay = true,
                    audioOnly = state.isAudioOnly
                )
            }
        }
        runtimeScope.launch {
            playerEngine.playbackState.collect { state ->
                when (_currentTarget.value) {
                    is StreamPlaybackTarget.Video -> {
                        onVideoPlayerState(state)
                    }
                    is StreamPlaybackTarget.Live -> onLivePlayerState(state)
                    null -> {}
                }
            }
        }
        runtimeScope.launch {
            playerEngine.playbackState.map { state ->
                if (_currentTarget.value is StreamPlaybackTarget.Video) {
                    Triple(vodSession.value, state, currentPlaybackProgress())
                } else null
            }.filterNotNull().buffer().collect { (session, state, progress) ->
                reporter.onPlaybackState(session, state, progress)
            }
        }
        runtimeScope.launch {
            playerEngine.playbackProgress.collect { progress ->
                if (_currentTarget.value is StreamPlaybackTarget.Video) {
                    danmakuSession.onProgress(progress.positionMs)
                }
            }
        }
        runtimeScope.launch {
            combine(
                playerSettings.state,
                videoState.map { it.isAudioOnly }.distinctUntilChanged()
            ) { settings, audioOnly ->
                val config = settings.danmaku
                (config.enabled && !audioOnly) to config.weightFilterLevel
            }.distinctUntilChanged().collect { (enabled, weightFilterLevel) ->
                danmakuSession.configure(enabled, weightFilterLevel, currentPlaybackPositionMs())
            }
        }
        runtimeScope.launch {
            playerSettings.videoCdnMode.collect { mode ->
                if (currentVideoCdnMode == mode) return@collect
                currentVideoCdnMode = mode
                if (_currentTarget.value !is StreamPlaybackTarget.Video) return@collect
                val state = vodSession.value
                val source = state.playbackSource ?: return@collect
                val stream = state.currentStream ?: return@collect
                // Changing the video CDN from settings must not switch an audio mini player back to video.
                if (videoAudioHandoff != null || state.openingAudioOnly) return@collect
                applyVideoSelection(stream, state.currentAudio, source.durationMs)
            }
        }
    }

    // StreamPlaybackSession: lifecycle
    override suspend fun prepare() {
        prepMu.withLock {
            val baseConfig = playerSettings.state.first().toPlayerConfig()
            val config = if (_currentTarget.value is StreamPlaybackTarget.Live) baseConfig.forLive() else baseConfig
            withContext(Dispatchers.Main.immediate) { playerEngine.updateConfig(config) }
        }
    }

    override fun openVideo(target: VideoTarget, audioOnly: Boolean) {
        launchVideo(target, audioOnly = audioOnly)
    }

    override fun restoreVideo(restore: VideoPlaybackRestore, autoPlay: Boolean?) {
        launchVideo(restore.target, autoPlay, restore.audioOnly, restore)
    }

    override fun playWatchLater(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoTarget? =
        queue.start(tab, asc, page)?.also { launchVideo(it, autoPlay = true) }

    override fun playSpacePlaylist(playlist: SpacePlaylist): VideoTarget? =
        queue.start(playlist)?.also { launchVideo(it, autoPlay = true) }

    override fun selectWatchLater(index: Int) {
        val target = queue.select(index) ?: return
        launchVideo(target, autoPlay = true, audioOnly = videoState.value.isAudioOnly)
    }

    override suspend fun toggleQueueOrder(): Boolean {
        val target = queue.toggleOrder() ?: return false
        launchVideo(target, autoPlay = true, audioOnly = videoState.value.isAudioOnly)
        return true
    }

    override fun loadMoreWatchLater(previous: Boolean) = queue.loadMore(previous)

    private fun launchVideo(
        target: VideoTarget,
        autoPlay: Boolean? = null,
        audioOnly: Boolean = false,
        restore: VideoPlaybackRestore? = null,
    ) {
        val playlist = watchLaterQueue.value
        if (playlist != null && !target.isSameEntry(playlist.current.target)) queue.clear()
        liveOpenGeneration++
        liveLoadJob?.cancel()
        liveLoadJob = null
        runtimeScope.launch {
            if (_currentTarget.value is StreamPlaybackTarget.Live) {
                finishLivePlayback(releasePlayer = false)
            }
            if (
                sleepTimerState.value.hasExpired &&
                (_currentTarget.value as? StreamPlaybackTarget.Video)?.target != target
            ) {
                setSleepTimer(0)
            }
            openVideoInternal(target, autoPlay = autoPlay, audioOnly = audioOnly, restore = restore)
        }
    }

    override suspend fun openLive(
        route: LiveRoute,
        preferredQuality: Int,
        reportEntry: Boolean
    ) {
        queue.clear()
        val live = _currentTarget.value as? StreamPlaybackTarget.Live
        if (
            live?.route?.roomId == route.roomId &&
            (preferredQuality <= 0 || _liveState.value.playbackSource?.currentQn == preferredQuality) &&
            _liveState.value.error == null &&
            (_liveState.value.playbackSource != null || _liveState.value.isPreparing)
        ) {
            _currentTarget.value = StreamPlaybackTarget.Live(route)
            syncSessionState()
            return
        }

        val generation = ++liveOpenGeneration
        if (_currentTarget.value is StreamPlaybackTarget.Video) {
            finishVideoPlayback(invalidateOpen = true, releasePlayer = false)
        }
        if (generation != liveOpenGeneration) return
        if (live?.route?.roomId != route.roomId) livePlayWhenReady = true
        _currentTarget.value = StreamPlaybackTarget.Live(route)
        _liveState.value = LivePlaybackViewState(isPreparing = true, playWhenReady = livePlayWhenReady)
        syncSessionState()

        val requestStartedAtMs = SystemClock.elapsedRealtime()
        coroutineScope {
            val job = async { loadLive(route, preferredQuality, reportEntry, generation, requestStartedAtMs) }
            liveLoadJob?.cancel()
            liveLoadJob = job
            try { job.await() } finally { if (liveLoadJob === job) liveLoadJob = null }
        }
    }

    private suspend fun loadLive(
        route: LiveRoute,
        preferredQuality: Int,
        reportEntry: Boolean,
        generation: Long,
        requestStartedAtMs: Long
    ) {
        try {
            val source = coroutineScope {
                val prepared = async { prepare() }
                val fetched = async { liveRepository.fetchPlaybackSource(route.roomId, preferredQuality) }
                prepared.await()
                fetched.await()
            }
            if (generation != liveOpenGeneration) return
            playerEngine.setSpeed(1f)
            playerEngine.setSource(
                source = EngineSource.LiveFlv(source.primaryUrl, source.backupUrls),
                playWhenReady = livePlayWhenReady,
                metadata = MediaMetadata.Builder()
                    .setTitle(route.title?.takeIf(String::isNotBlank))
                    .setArtist(source.currentDescription.takeIf(String::isNotBlank))
                    .setArtworkUri(route.cover?.takeIf(String::isNotBlank)?.let(android.net.Uri::parse))
                    .build(),
                requestStartedAtMs = requestStartedAtMs
            )
            if (generation != liveOpenGeneration) return
            _liveState.value = _liveState.value.copy(
                isPreparing = false,
                playbackSource = source,
                error = null
            )
            syncSessionState()
            if (reportEntry) {
                reportRoomEntryAction(roomId = route.roomId, jumpFrom = route.jumpFrom)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (generation != liveOpenGeneration) return
            Logger.e(TAG, t) {
                "load live source failed roomId=${route.roomId} qn=$preferredQuality msg=${t.message}"
            }
            _liveState.value = _liveState.value.copy(
                isPreparing = false,
                error = t.toLiveError(),
                playbackSource = _liveState.value.playbackSource.takeIf { it?.roomId == route.roomId }
            )
            syncSessionState()
        }
    }

    override fun close() {
        queue.clear()
        runtimeScope.launch {
            when (_currentTarget.value) {
                is StreamPlaybackTarget.Video -> finishVideoPlayback(invalidateOpen = true, releasePlayer = true)
                is StreamPlaybackTarget.Live -> finishLivePlayback(releasePlayer = true)
                null -> {}
            }
        }
    }

    // StreamPlaybackSession: playback control
    override fun play() {
        if (_currentTarget.value is StreamPlaybackTarget.Video) {
            if (sleepTimerState.value.hasExpired) setSleepTimer(0)
            nextPlayWhenReady = true
            val state = vodSession.value
            if (state.waitingForPlay) {
                val request = state.request ?: return
                val loadScope = videoLoadScope ?: return
                val token = openId.get()
                vodSession.value = state.copy(waitingForPlay = false, isPreparing = true, error = null)
                refreshVideoState()
                loadScope.launch { loadVideoPlayback(request, token) }
                return
            }
            if (state.playbackSource == null) {
                refreshVideoState()
                return
            }
        } else if (_currentTarget.value is StreamPlaybackTarget.Live) {
            livePlayWhenReady = true
        }
        playerEngine.play()
        if (_currentTarget.value is StreamPlaybackTarget.Live) onLivePlayerState(playerEngine.playbackState.value)
    }

    override fun pause() {
        if (_currentTarget.value is StreamPlaybackTarget.Video) {
            nextPlayWhenReady = false
        } else if (_currentTarget.value is StreamPlaybackTarget.Live) {
            livePlayWhenReady = false
        }
        playerEngine.pause()
        when (_currentTarget.value) {
            is StreamPlaybackTarget.Video -> refreshVideoState()
            is StreamPlaybackTarget.Live -> onLivePlayerState(playerEngine.playbackState.value)
            null -> Unit
        }
    }

    override fun setSleepTimer(minutes: Int, isCustom: Boolean) {
        sleepTimer.set(
            minutes = if (_currentTarget.value is StreamPlaybackTarget.Video || hasAudioOnlySource()) minutes else 0,
            isCustom = isCustom
        )
    }

    private fun hasAudioOnlySource(): Boolean =
        (playerEngine.currentSource.value as? EngineSource.Progressive)?.isAudioOnly == true

    override fun activateSegmentPrompt(prompt: SegmentPrompt) = sponsorBlock.activate(prompt)
    override fun dismissSegmentPrompt(prompt: SegmentPrompt) = sponsorBlock.dismiss(prompt)

    override fun seekTo(positionMs: Long) {
        if (_currentTarget.value !is StreamPlaybackTarget.Video) return
        val targetPositionMs = positionMs.coerceAtLeast(0L)
        val state = vodSession.value
        if (state.waitingForPlay || state.isPreparing || state.playbackSource == null) {
            pendingVideoSeekToMs = targetPositionMs
            return
        }
        playerEngine.seekTo(targetPositionMs)
        danmakuSession.seekTo(currentPlaybackPositionMs())
    }

    override fun setSpeed(speed: Float) {
        if (_currentTarget.value !is StreamPlaybackTarget.Video) return
        playerEngine.setSpeed(speed)
    }

    // StreamPlaybackSession
    override fun switchVideoQuality(quality: Int) {
        if (_currentTarget.value !is StreamPlaybackTarget.Video) return
        val state = vodSession.value
        if (videoAudioHandoff != null || state.openingAudioOnly) return
        // 切换途中重新选择原画质，仍需取消未完成的请求。
        if (state.currentStream?.quality == quality && pendingVideoSource == null &&
            playerEngine.currentSource.value != null && playerEngine.playbackState.value.errorMessage == null
        ) return
        val source = state.playbackSource ?: return
        val stream = source.streams.firstOrNull { it.quality == quality } ?: return
        val audio = selectVideoAudio(stream, source.audios, state.preferredAudioId)
        applyVideoSelection(stream, audio, source.durationMs)
    }

    override suspend fun switchVideoToAudioOnly(): Boolean {
        val target = _currentTarget.value as? StreamPlaybackTarget.Video ?: return false
        val state = vodSession.value
        val playbackSource = state.playbackSource ?: return false
        val videoSource = playerEngine.currentSource.value ?: return false
        if (videoSource.isAudioOnly || state.isPreparing || state.waitingForPlay) return false

        val audioSource = videoSource.audioOnlySource(state.currentAudio, playbackSource.durationMs) ?: return false
        val positionMs = currentPlaybackPositionMs()
        val playWhenReady = currentPlayWhenReady()
        val speed = playerEngine.playbackState.value.speed
        val videoMetadata = player.value?.currentMediaItem?.mediaMetadata
            ?: state.toMediaMetadata()
        val handoff = VideoAudioHandoff(
            target = target,
            openId = openId.get(),
            videoSource = videoSource,
            audioSource = audioSource,
            videoMetadata = videoMetadata
        )

        selectionGeneration++
        selectionJob?.cancel()
        selectionJob = null
        pendingVideoSource = null
        videoAudioHandoff = handoff
        try {
            playerEngine.setSource(
                source = audioSource,
                startPositionMs = positionMs,
                playWhenReady = playWhenReady,
                metadata = videoMetadata?.asAudio()
            )
            playerEngine.setSpeed(speed)
            if (videoAudioHandoff !== handoff || openId.get() != handoff.openId ||
                _currentTarget.value != handoff.target || playerEngine.currentSource.value !== audioSource
            ) {
                if (videoAudioHandoff === handoff) videoAudioHandoff = null
                return false
            }
            nextPlayWhenReady = playWhenReady
            refreshVideoState()
            return true
        } catch (e: CancellationException) {
            if (videoAudioHandoff === handoff) videoAudioHandoff = null
            throw e
        } catch (e: Exception) {
            if (videoAudioHandoff === handoff) videoAudioHandoff = null
            Logger.e(TAG, e) { "switch video to audio-only failed msg=${e.message}" }
            try {
                playerEngine.setSource(videoSource, positionMs, playWhenReady, videoMetadata)
                playerEngine.setSpeed(speed)
            } catch (restoreError: Exception) {
                Logger.e(TAG, restoreError) { "restore video after audio-only failure failed msg=${restoreError.message}" }
            }
            return false
        }
    }

    override suspend fun restoreVideoFromAudioOnly(): Boolean {
        val state = vodSession.value
        if (state.openingAudioOnly && state.waitingForPlay) {
            vodSession.value = state.copy(openingAudioOnly = false)
            play()
            return true
        }
        val handoff = videoAudioHandoff ?: return false
        if (openId.get() != handoff.openId || _currentTarget.value != handoff.target ||
            playerEngine.currentSource.value !== handoff.audioSource
        ) {
            if (videoAudioHandoff === handoff) videoAudioHandoff = null
            return false
        }

        val positionMs = currentPlaybackPositionMs()
        val playWhenReady = currentPlayWhenReady()
        val speed = playerEngine.playbackState.value.speed
        try {
            playerEngine.setSource(
                source = handoff.videoSource,
                startPositionMs = positionMs,
                playWhenReady = playWhenReady,
                metadata = vodSession.value.toMediaMetadata() ?: handoff.videoMetadata
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(TAG, e) { "restore video from audio-only failed msg=${e.message}" }
            refreshVideoState()
            return false
        }
        playerEngine.setSpeed(speed)
        if (videoAudioHandoff === handoff) videoAudioHandoff = null
        nextPlayWhenReady = playWhenReady
        refreshVideoState()
        return true
    }

    override fun switchLiveQuality(quality: Int) {
        val route = (_currentTarget.value as? StreamPlaybackTarget.Live)?.route ?: return
        if (_liveState.value.playbackSource?.currentQn == quality) return
        runtimeScope.launch {
            openLive(route = route, preferredQuality = quality, reportEntry = false)
        }
    }

    // vod: open & state
    private suspend fun openVideoInternal(
        target: VideoTarget,
        seekToMs: Long? = null,
        autoPlay: Boolean? = null,
        audioOnly: Boolean = false,
        restore: VideoPlaybackRestore? = null,
    ) {
        val currentVideoTarget = (_currentTarget.value as? StreamPlaybackTarget.Video)?.target
        val currentState = vodSession.value
        if (
            restore == null && autoPlay == null && currentVideoTarget == target &&
            currentState.error == null &&
            (currentState.playbackSource != null || currentState.isPreparing || currentState.waitingForPlay)
        ) {
            return
        }
        val request = target.toPlayableParams().getResolveParams(seekToMs = restore?.positionMs ?: seekToMs)
        val reuseDetail = currentState.takeIf {
            restore == null && request.ids.aid > 0L && request.ids.cid > 0L &&
                !it.detailLoading && it.detailError == null && it.detail != null &&
                (currentVideoTarget == target ||
                    currentVideoTarget is VideoTarget.Ugc &&
                    target is VideoTarget.Ugc &&
                    it.ids.aid == request.ids.aid)
        }
        val token = openId.incrementAndGet()
        val shouldAutoPlay = autoPlay ?: (audioOnly || playerSettings.autoPlay.first())
        if (openId.get() != token) return
        val retainedDetail = restore?.detail
        val season = currentState.detail?.season?.takeIf { season ->
            reuseDetail == null && retainedDetail == null && season.containsEntry(target)
        }
        val detail = reuseDetail?.detail ?: retainedDetail?.detail ?: target.previewDetail(season)
        val detailPlaceholder = when {
            season == null || currentState.detailError != null -> null
            currentState.detailLoading -> currentState.detailPlaceholder
            else -> currentState.detail
        }

        reporter.bindOwner(token)
        val initState = PlayerSessionState(
            request = request,
            biz = reuseDetail?.biz ?: retainedDetail?.biz ?: request.playable.biz.biz,
            ids = retainedDetail?.ids ?: ResolvedVideoIds(
                aid = request.ids.aid,
                cid = request.ids.cid,
                epId = request.ids.epId,
                seasonId = request.ids.seasonId,
                bvid = request.ids.bvid
            ),
            detail = detail,
            detailLoading = reuseDetail == null && retainedDetail == null,
            waitingForPlay = !shouldAutoPlay,
            isPreparing = shouldAutoPlay,
            openingAudioOnly = audioOnly,
            detailPlaceholder = detailPlaceholder
        )
        finishVideoPlayback(
            invalidateOpen = false,
            releasePlayer = false,
            nextTarget = target,
            nextState = initState,
            finalizeReportAsync = true
        )
        if (openId.get() != token) return
        nextPlayWhenReady = shouldAutoPlay && !sleepTimerState.value.hasExpired

        val loadScope = videoLoadScope ?: return
        sponsorBlock.start(loadScope, videoState)
        if (initState.detailLoading) {
            loadScope.launch { loadVideoDetail(request, token) }
        }
        if (shouldAutoPlay) {
            loadScope.launch { loadVideoPlayback(request, token) }.join()
        }
    }

    private suspend fun loadVideoDetail(request: PlaybackRequest, token: Long) {
        try {
            val detailResult = detailRepository.fetchPlaybackDetail(
                ids = request.ids,
                src = request.playable.src,
                biz = request.playable.biz.biz
            ) { preview ->
                if (openId.get() == token) {
                    val state = vodSession.value
                    vodSession.value = state.copy(
                        ids = preview.ids,
                        detail = preview.detail.withPlaybackFallbacks(state.detail)
                    )
                    refreshVideoState()
                }
            }
            if (openId.get() != token) return
            applyDetailResult(detailResult)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (openId.get() != token) return
            vodSession.value = vodSession.value.copy(
                detailLoading = false,
                detailError = t.message ?: "加载视频详情失败",
                detailConnectionFailed = t.isNetworkConnectionFailure(),
                detailPlaceholder = null
            )
            refreshVideoState()
        }
    }

    private suspend fun loadVideoPlayback(request: PlaybackRequest, token: Long) {
        if (openId.get() != token) return
        val requestStartedAtMs = SystemClock.elapsedRealtime()
        try {
            coroutineScope {
                val playbackRequest = resolveVideoPlaybackRequest(request, token) ?: return@coroutineScope
                vodSession.value = vodSession.value.copy(request = playbackRequest)
                val prepareJob = async { prepare() }
                val sourceJob = async { videoRepository.fetchPlaybackSource(playbackRequest) }
                val historyKey = if (playbackRequest.seekToMs == null) {
                    playbackRequest.toInitialReportParams()?.let(PlaybackHistoryKey::video)
                } else null
                val historyViewer = if (historyKey != null) authProvider.mid else 0L
                val localResumeJob = historyKey?.let { key ->
                    async { playbackHistoryRepo.getVideo(historyViewer, key) }
                }
                val qualityJob = async { playerSettings.defaultStreamQualities.first() }

                prepareJob.await()
                val source = sourceJob.await()
                val (defaultQuality, preferredAudioId) = qualityJob.await()
                val preferredQualityValue = playbackRequest.preferredQuality ?: defaultQuality
                val localResume = localResumeJob?.await()
                if (openId.get() != token) return@coroutineScope

                val stream = source.streams.firstOrNull { it.quality == preferredQualityValue }
                    ?: source.streams.firstOrNull()
                    ?: throw NoPlayableStreamException("暂无可用播放流")
                val audio = selectVideoAudio(stream, source.audios, preferredAudioId)
                val cdnMode = playerSettings.videoCdnMode.first()
                currentVideoCdnMode = cdnMode
                val engineSource = buildVideoEngineSource(
                    stream = stream,
                    audio = audio,
                    cdnMode = cdnMode,
                    durationMs = source.durationMs
                )
                    ?: throw NoPlayableStreamException("暂无可用播放流")
                val startMs = pendingVideoSeekToMs ?: run {
                    // A missing history row is also a completed lookup. Only a viewer change needs a retry.
                    val local = historyKey?.let { key ->
                        val viewer = authProvider.mid
                        if (viewer == historyViewer) localResume else playbackHistoryRepo.getVideo(viewer, key)
                    }
                    resolveVideoStartPosition(playbackRequest, source, local)
                }
                if (openId.get() != token) return@coroutineScope

                val playbackState = vodSession.value.copy(
                    playbackSource = source,
                    currentStream = stream,
                    currentAudio = audio,
                    preferredAudioId = preferredAudioId,
                    error = null
                )
                val videoMetadata = playbackState.toMediaMetadata()
                val handoff = if (playbackState.openingAudioOnly) {
                    val audioSource = engineSource.audioOnlySource(audio, source.durationMs)
                        ?: throw NoPlayableStreamException("此视频暂无独立音轨，可切换到视频播放")
                    val target = _currentTarget.value as? StreamPlaybackTarget.Video ?: return@coroutineScope
                    VideoAudioHandoff(target, token, engineSource, audioSource, videoMetadata)
                } else null
                videoAudioHandoff = handoff
                vodSession.value = playbackState.copy(isPreparing = true)
                playerEngine.setSource(
                    source = handoff?.audioSource ?: engineSource,
                    startPositionMs = pendingVideoSeekToMs ?: startMs,
                    playWhenReady = nextPlayWhenReady,
                    metadata = if (handoff != null) videoMetadata?.asAudio() else videoMetadata,
                    requestStartedAtMs = requestStartedAtMs
                )
                if (openId.get() != token) return@coroutineScope

                vodSession.value = vodSession.value.copy(isPreparing = false, openingAudioOnly = false)
                pendingVideoSeekToMs?.let { positionMs ->
                    pendingVideoSeekToMs = null
                    seekTo(positionMs)
                }
                refreshVideoState()
                runtimeScope.launch {
                    if (openId.get() != token) return@launch
                    onVideoReady(vodSession.value)
                }
            }
        } catch (t: Throwable) {
            if (t is CancellationException) {
                if (openId.get() == token && vodSession.value.playbackSource == null) {
                    openId.incrementAndGet()
                    videoLoadScope?.cancel()
                    videoLoadScope = null
                    nextPlayWhenReady = true
                    _currentTarget.value = null
                    queue.clear()
                    setSleepTimer(0)
                    vodSession.value = PlayerSessionState(biz = PlayBiz.UGC)
                    _videoState.value = VideoPlaybackState(biz = PlayBiz.UGC)
                    danmakuSession.clear()
                    syncSessionState()
                }
                throw t
            }
            if (openId.get() != token) return

            nextPlayWhenReady = true
            Logger.e(TAG, t) {
                "load playback source failed biz=${request.playable.biz.biz} " +
                    "aid=${request.ids.aid} cid=${request.ids.cid} " +
                    "epId=${request.ids.epId} seasonId=${request.ids.seasonId} " +
                    "q=${request.preferredQuality} msg=${t.message}"
            }
            videoAudioHandoff = null
            vodSession.value = vodSession.value.copy(
                isPreparing = false,
                waitingForPlay = true,
                error = when (t) {
                    is NoPlayableStreamException -> PlaybackError.NoPlayableStream(
                        t.message ?: "暂无可用播放流"
                    )
                    else -> PlaybackError.RequestFailed(
                        t.message ?: "Failed to load playback source",
                        t
                    )
                }
            )
            refreshVideoState()
        }
    }

    private suspend fun finishVideoPlayback(
        invalidateOpen: Boolean,
        releasePlayer: Boolean,
        nextTarget: VideoTarget? = null,
        nextState: PlayerSessionState? = null,
        finalizeReportAsync: Boolean = false
    ) {
        videoAudioHandoff = null
        if (nextTarget == null) setSleepTimer(0)
        val playbackState = playerEngine.playbackState.value
        val progress = currentPlaybackProgress()
        val hadVideo = vodSession.value.playbackSource != null
        val hasEngineMedia = playerEngine.currentSource.value != null ||
            player.value?.currentMediaItem != null
        if (invalidateOpen) openId.incrementAndGet()
        videoLoadScope?.cancel()
        sponsorBlock.clear()
        selectionGeneration++
        selectionJob = null
        pendingVideoSource = null
        pendingVideoSeekToMs = null
        videoLoadScope = nextState?.let {
            CoroutineScope(runtimeScope.coroutineContext + SupervisorJob(runtimeScope.coroutineContext[Job]))
        }
        _currentTarget.value = nextTarget?.let { StreamPlaybackTarget.Video(it) }
        nextPlayWhenReady = true
        vodSession.value = nextState ?: PlayerSessionState(biz = PlayBiz.UGC)
        _videoState.value = nextState?.toVideoPlaybackState(
            state = PlayerPlaybackState(),
            prev = _videoState.value,
            isNewSeekEvent = false
        ) ?: VideoPlaybackState(biz = PlayBiz.UGC)
        danmakuSession.clear()
        syncSessionState()
        if (hasEngineMedia || player.value != null) {
            when {
                releasePlayer -> playerEngine.release()
                else -> playerEngine.stopForReuse()
            }
        }

        val detached = if (hadVideo) {
            reporter.detachSession(
                playbackState = playbackState.playbackState,
                positionMs = progress.positionMs
            )
        } else {
            null
        }
        detached ?: return
        if (!finalizeReportAsync) {
            reporter.finalizeSession(detached)
            return
        }
        runtimeScope.launch(Dispatchers.IO) {
            reporter.finalizeSession(detached)
        }
    }

    private fun currentPlaybackProgress(): PlaybackProgress {
        val currentPlayer = player.value
        val progress = playerEngine.playbackProgress.value
        return PlaybackProgress(
            positionMs = currentPlayer?.currentPosition?.coerceAtLeast(0L)
                ?: progress.positionMs,
            bufferedPositionMs = currentPlayer?.bufferedPosition?.coerceAtLeast(0L)
                ?: progress.bufferedPositionMs,
            durationMs = currentPlayer?.duration?.takeIf { it > 0L } ?: progress.durationMs
        )
    }

    private fun currentPlayWhenReady(): Boolean {
        return player.value?.playWhenReady ?: playerEngine.playbackState.value.playWhenReady
    }

    private fun currentPlaybackPositionMs(): Long {
        return player.value?.currentPosition?.coerceAtLeast(0L) ?: playbackProgress.value.positionMs
    }

    private fun applyDetailResult(detailResult: VideoDetailResult) {
        val state = vodSession.value
        vodSession.value = state.copy(
            biz = detailResult.biz,
            ids = detailResult.ids,
            detail = detailResult.detail.withPlaybackFallbacks(state.detail),
            detailLoading = false,
            detailError = null,
            detailConnectionFailed = false,
            detailPlaceholder = null
        )
        vodSession.value.toMediaMetadata()?.let { metadata ->
            playerEngine.setMediaMetadata(if (videoAudioHandoff != null) metadata.asAudio() else metadata)
        }
        refreshVideoState()
        runtimeScope.launch {
            onVideoReady(vodSession.value)
        }
    }

    private fun MediaMetadata.asAudio() = buildUpon().setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).build()

    private fun PlayerSessionState.toMediaMetadata(): MediaMetadata? {
        val videoDetail = detail ?: return null
        return MediaMetadata.Builder()
            .setTitle(videoDetail.title.takeIf(String::isNotBlank))
            .setArtist(videoDetail.owner?.name?.takeIf(String::isNotBlank))
            .setArtworkUri(videoDetail.cover?.takeIf(String::isNotBlank)?.let(android.net.Uri::parse))
            .build()
    }

    private data class VideoAudioHandoff(
        val target: StreamPlaybackTarget.Video,
        val openId: Long,
        val videoSource: EngineSource,
        val audioSource: EngineSource.Progressive,
        val videoMetadata: MediaMetadata?
    )

    private fun applyVideoSelection(
        stream: PlaybackStream,
        audio: PlaybackAudio?,
        durationMs: Long
    ) {
        val loadScope = videoLoadScope ?: return
        val source = buildVideoEngineSource(stream, audio, currentVideoCdnMode, durationMs) ?: return
        if (source == pendingVideoSource && selectionJob?.isActive == true) return
        selectionJob?.cancel()
        val generation = ++selectionGeneration
        pendingVideoSource = source
        selectionJob = loadScope.launch {
            try {
                if (source != playerEngine.currentSource.value) {
                    playerEngine.setSource(source, currentPlaybackPositionMs(), currentPlayWhenReady())
                }
                if (generation != selectionGeneration) return@launch
                val current = vodSession.value
                if (current.currentStream !== stream || current.currentAudio !== audio) {
                    vodSession.value = current.copy(currentStream = stream, currentAudio = audio)
                    refreshVideoState()
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Logger.e(TAG, t) { "apply video selection failed msg=${t.message}" }
                refreshVideoState()
            } finally {
                if (generation == selectionGeneration) pendingVideoSource = null
            }
        }
    }

    // vod: stream selection helpers
    private fun buildVideoEngineSource(
        stream: PlaybackStream,
        audio: PlaybackAudio?,
        cdnMode: VideoCdnMode,
        durationMs: Long
    ): EngineSource? {
        return when (stream) {
            is PlaybackStream.Dash -> {
                val cdn = selectPlaybackCdn(stream, audio, cdnMode) ?: return null
                EngineSource.SingleFileDash(
                    videoUrl = cdn.videoUrl,
                    audioUrl = cdn.audioUrl,
                    videoSampleMimeType = resolveVideoSampleMimeType(stream.codecId),
                    audioSampleMimeType = audio?.let { resolveAudioSampleMimeType(it.id) },
                    durationMs = durationMs,
                    videoBackupUrls = cdn.videoCandidates,
                    audioBackupUrls = cdn.audioCandidates
                )
            }

            is PlaybackStream.Progressive -> {
                EngineSource.Progressive(
                    segments = stream.segments.map {
                        EngineSource.ProgressiveSegment(it.url, it.durationMs, it.backupUrls)
                    }
                )
            }
        }
    }

    // B站 codec/audio id 映射为 Media3 sampleMimeType
    // TODO: 未来需要为 eac3 提供软解 ?
    private fun resolveVideoSampleMimeType(codecId: Int): String = when (codecId) {
        12 -> MimeTypes.VIDEO_H265
        13 -> MimeTypes.VIDEO_AV1
        else -> MimeTypes.VIDEO_H264
    }

    private fun resolveAudioSampleMimeType(audioId: Int): String = when (audioId) {
        AUDIO_DOLBY -> MimeTypes.AUDIO_E_AC3
        AUDIO_HI_RES -> MimeTypes.AUDIO_FLAC
        else -> MimeTypes.AUDIO_AAC
    }

    // vod: config & history
    private suspend fun resolveVideoPlaybackRequest(request: PlaybackRequest, token: Long): PlaybackRequest? {
        val state = if (request.ids.aid <= 0L || request.ids.cid <= 0L) {
            // 先等待详情补全 ID，确保取流和本地历史使用的是实际播放的分 P/剧集。
            vodSession.first {
                !it.detailLoading || (it.ids.aid > 0 && it.ids.cid > 0) || openId.get() != token
            }
        } else {
            vodSession.value
        }
        if (openId.get() != token) return null
        return request.withResolvedVideoIds(state.ids)
    }

    private fun PlaybackRequest.toInitialReportParams(): PlayReportParams? {
        val reqIds = ids
        val resolved = ResolvedVideoIds(
            aid = reqIds.aid,
            cid = reqIds.cid,
            epId = reqIds.epId,
            seasonId = reqIds.seasonId,
            bvid = reqIds.bvid
        )
        if (!resolved.danmakuReady) return null
        return resolved.toReportParams(
            biz = playable.biz.biz,
            subType = playable.biz.subType
        )
    }

    private suspend fun onVideoReady(state: PlayerSessionState) {
        if (state.isPreparing || state.detailLoading) return
        if (state.detail == null) return
        val request = state.request ?: return
        val ids = state.ids.takeIf { it.danmakuReady } ?: return
        val source = state.playbackSource ?: return
        danmakuSession.setSource(ids, source.durationMs)
        reporter.startSession(
            request = request,
            state = state,
            report = ids.toReportParams(
                biz = state.biz,
                subType = request.playable.biz.subType
            ),
            startPositionMs = currentPlaybackPositionMs()
        )
        reporter.onPlaybackState(
            state = vodSession.value,
            playbackState = playerEngine.playbackState.value,
            progress = currentPlaybackProgress()
        )
    }

    // vod: state mapping
    private fun refreshVideoState(isNewSeekEvent: Boolean = false) {
        _videoState.value = vodSession.value.toVideoPlaybackState(
            state = playerEngine.playbackState.value,
            prev = _videoState.value,
            isNewSeekEvent = isNewSeekEvent
        )
        syncSessionState()
    }

    private fun PlayerSessionState.toVideoPlaybackState(
        state: PlayerPlaybackState,
        prev: VideoPlaybackState,
        isNewSeekEvent: Boolean
    ): VideoPlaybackState {
        return VideoPlaybackState(
            target = (_currentTarget.value as? StreamPlaybackTarget.Video)?.target,
            biz = biz,
            isAudioOnly = openingAudioOnly ||
                videoAudioHandoff?.let { it.audioSource === playerEngine.currentSource.value } == true,
            ids = ids,
            detail = detail,
            detailLoading = detailLoading,
            detailError = detailError,
            detailConnectionFailed = detailConnectionFailed,
            isPreparing = isPreparing,
            playbackSource = playbackSource,
            currentStream = currentStream,
            currentAudio = currentAudio,
            waitingForPlay = waitingForPlay,
            error = error,
            isPlaying = state.isPlaying,
            playWhenReady = if (isPreparing && !waitingForPlay) nextPlayWhenReady else state.playWhenReady,
            playbackState = state.playbackState,
            speed = state.speed,
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            videoDecoderName = state.videoDecoderName,
            audioDecoderName = state.audioDecoderName,
            renderedFrameCount = if (playbackSource == null) 0L else state.firstFrameSeq,
            seekEventId = if (isNewSeekEvent) prev.seekEventId + 1L else prev.seekEventId,
            playerError = state.errorMessage,
            detailPlaceholder = detailPlaceholder
        )
    }

    private fun onVideoPlayerState(state: PlayerPlaybackState) {
        // 系统媒体控件也可以主动恢复播放，恢复后清除已到时标记。
        if (state.playWhenReady && sleepTimerState.value.hasExpired) setSleepTimer(0)
        if (playerEngine.currentSource.value != null) nextPlayWhenReady = state.playWhenReady
        val isNewSeekEvent = state.seekEventSeq != lastDiscontinuitySeq
        lastDiscontinuitySeq = state.seekEventSeq
        refreshVideoState(isNewSeekEvent = isNewSeekEvent)
    }

    // live: internals 
    private fun onLivePlayerState(state: PlayerPlaybackState) {
        if (playerEngine.currentSource.value != null) livePlayWhenReady = state.playWhenReady
        _liveState.value = _liveState.value.copy(
            isPlaying = state.isPlaying,
            playWhenReady = if (_liveState.value.isPreparing) livePlayWhenReady else state.playWhenReady,
            playbackState = state.playbackState,
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            hasRenderedFirstFrame = state.firstFrameSeq > 0L,
            playerError = state.errorMessage
        )
        syncSessionState()
    }

    private fun finishLivePlayback(releasePlayer: Boolean) {
        liveOpenGeneration++
        liveLoadJob?.cancel()
        liveLoadJob = null
        val hadLive = _liveState.value.playbackSource != null || player.value != null
        _currentTarget.value = null
        _liveState.value = LivePlaybackViewState()
        if (hadLive) {
            if (releasePlayer) playerEngine.release()
            else playerEngine.stopForReuse()
        }
        syncSessionState()
    }

    // session state
    private fun syncSessionState() {
        val mediaMetadata = player.value?.currentMediaItem?.mediaMetadata
        _sessionState.value = when (val target = _currentTarget.value) {
            is StreamPlaybackTarget.Video -> {
                val state = _videoState.value
                StreamPlaybackSessionState(
                    target = target,
                    isAudioOnly = state.isAudioOnly,
                    waitingForPlay = state.waitingForPlay,
                    isPreparing = state.isPreparing,
                    isPlaying = state.isPlaying,
                    playWhenReady = state.playWhenReady,
                    playbackState = state.playbackState,
                    title = state.detail?.title?.takeIf(String::isNotBlank)
                        ?: mediaMetadata?.title?.toString().orEmpty(),
                    subtitle = state.detail?.owner?.name?.takeIf(String::isNotBlank)
                        ?: mediaMetadata?.artist?.toString()?.takeIf(String::isNotBlank),
                    cover = state.detail?.cover?.takeIf(String::isNotBlank)
                        ?: mediaMetadata?.artworkUri?.toString()?.takeIf(String::isNotBlank),
                    videoWidth = state.videoWidth,
                    videoHeight = state.videoHeight,
                    hasRenderedFirstFrame = state.hasRenderedFirstFrame,
                    playerError = state.playerError
                )
            }

            is StreamPlaybackTarget.Live -> {
                val state = _liveState.value
                StreamPlaybackSessionState(
                    target = target,
                    isPreparing = state.isPreparing,
                    isPlaying = state.isPlaying,
                    playWhenReady = state.playWhenReady,
                    playbackState = state.playbackState,
                    title = target.route.title?.takeIf(String::isNotBlank)
                        ?: mediaMetadata?.title?.toString().orEmpty(),
                    subtitle = target.route.ownerName?.takeIf(String::isNotBlank)
                        ?: mediaMetadata?.artist?.toString()?.takeIf(String::isNotBlank),
                    cover = target.route.cover?.takeIf(String::isNotBlank)
                        ?: mediaMetadata?.artworkUri?.toString()?.takeIf(String::isNotBlank),
                    videoWidth = state.videoWidth,
                    videoHeight = state.videoHeight,
                    hasRenderedFirstFrame = state.hasRenderedFirstFrame,
                    playerError = state.playerError
                )
            }

            null -> StreamPlaybackSessionState()
        }
    }

    private suspend fun reportRoomEntryAction(roomId: Long, jumpFrom: Int) {
        runCatching {
            liveRepository.reportRoomEntryAction(roomId = roomId, jumpFrom = jumpFrom)
        }.onFailure { error ->
            Logger.w(TAG) {
                "report room entry failed roomId=$roomId jumpFrom=$jumpFrom msg=${error.message}"
            }
        }
    }

    private fun Throwable.toLiveError(): LivePlaybackError {
        val msg = message ?: "直播取流失败"
        return when (this) {
            is IllegalStateException -> LivePlaybackError.NoPlayableStream(msg)
            else -> LivePlaybackError.RequestFailed(msg, this)
        }
    }

    private companion object {
        const val TAG = "StreamPlayback"
    }
}

// The current session starts with the entry preview. Never replace a resolved cover with that hint.
internal fun VideoDetail.withPlaybackFallbacks(previous: VideoDetail?): VideoDetail {
    val ownCover = cover?.takeIf(String::isNotBlank)
    val resolvedCover = ownCover ?: previous?.cover?.takeIf(String::isNotBlank)
    val resolvedSeason = season?.takeIf { it.episodeCount > 0 } ?: previous?.season
    if (resolvedCover == cover && resolvedSeason === season) return this
    return copy(
        cover = resolvedCover,
        coverFromHint = if (ownCover == null) previous?.coverFromHint == true else coverFromHint,
        season = resolvedSeason
    )
}

private class NoPlayableStreamException(
    message: String
) : IllegalStateException(message)
