package com.dhs0319.bills.infra.player

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.ConcatenatingMediaSource2
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.PlaybackState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.EventListener
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import java.util.concurrent.TimeUnit

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@Singleton
class Media3PlayerEngine @Inject constructor(
    @ApplicationContext context: Context,
    okHttpClient: OkHttpClient
) : PlayerEngine {

    private val appContext = context.applicationContext
    private val videoOkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        // Media3 owns retries and terminal errors; individual media calls must not show a global outage popup.
        .eventListener(EventListener.NONE)
        .build()

    private val _player = MutableStateFlow<Player?>(null)
    override val player: StateFlow<Player?> = _player.asStateFlow()
    private val _currentSource = MutableStateFlow<EngineSource?>(null)
    override val currentSource: StateFlow<EngineSource?> = _currentSource.asStateFlow()
    private val _playbackState = MutableStateFlow(PlayerPlaybackState())
    override val playbackState: StateFlow<PlayerPlaybackState> = _playbackState.asStateFlow()
    private val _playbackProgress = MutableStateFlow(PlaybackProgress())
    override val playbackProgress: StateFlow<PlaybackProgress> = _playbackProgress.asStateFlow()
    private val _downloadSpeedBytesPerSecond = MutableStateFlow(0L)
    override val downloadSpeedBytesPerSecond: StateFlow<Long> = _downloadSpeedBytesPerSecond.asStateFlow()
    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var playerConfig = PlayerConfig()
    private var videoDecoderName: String? = null
    private var audioDecoderName: String? = null
    private var firstFrameSeq = 0L
    private var samplingJob: Job? = null
    private val speedMeter = TransferSpeedMeter()
    private var sourceGeneration = 0L
    private var sourceBuildJob: Job? = null
    private var playbackCommandVersion = 0L
    private var activeMetrics: PlaybackMetricsRecorder? = null

    private val networkTransferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit

        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit

        override fun onBytesTransferred(
            source: DataSource,
            dataSpec: DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int
        ) {
            if (isNetwork) speedMeter.addBytes(bytesTransferred)
        }

        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
    }

    private val singleFileDashMediaSourceFactory = SingleFileDashMediaSourceFactory(
        DashIndexRepository(videoOkHttpClient, DashIndexCache(SystemClock::elapsedRealtime))
    )

    private val playerListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            playbackCommandVersion++
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            updatePlaybackProgress()
            if (reason.isSeekDiscontinuity()) {
                activeMetrics?.onSeek(exoPlayer?.playbackState == Player.STATE_READY)
                updatePlaybackState { it.copy(seekEventSeq = it.seekEventSeq + 1L) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Logger.e(TAG, error) {
                "player error code=${error.errorCodeName} msg=${error.message} " +
                        "videoDec=$videoDecoderName audioDec=$audioDecoderName"
            }
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            updatePlaybackState { it.copy(errorMessage = error?.let { it.message ?: it.errorCodeName }) }
        }

        override fun onRenderedFirstFrame() {
            activeMetrics?.onFirstFrame()
            firstFrameSeq += 1L
            updatePlaybackState()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (player !== exoPlayer) return
            activeMetrics?.onState(
                ready = player.playbackState == Player.STATE_READY,
                buffering = player.playbackState == Player.STATE_BUFFERING,
                isPlaying = player.isPlaying,
                playRequested = player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
            )
            if (events.containsAny(
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
                    Player.EVENT_VIDEO_SIZE_CHANGED,
                    Player.EVENT_IS_LOADING_CHANGED,
                    Player.EVENT_PLAYER_ERROR
                )) {
                updatePlaybackProgress()
                updatePlaybackState()
            }
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) updatePlaybackProgress()
            updateSampling()
        }
    }
    private val analyticsListener = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            videoDecoderName = decoderName
            updatePlaybackState()
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            audioDecoderName = decoderName
            updatePlaybackState()
        }

        override fun onVideoDecoderReleased(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String
        ) {
            if (videoDecoderName == decoderName) {
                videoDecoderName = null
                updatePlaybackState()
            }
        }

        override fun onAudioDecoderReleased(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String
        ) {
            if (audioDecoderName == decoderName) {
                audioDecoderName = null
                updatePlaybackState()
            }
        }
    }
    private var exoPlayer: ExoPlayer? = null

    init {
        runtimeScope.launch {
            _downloadSpeedBytesPerSecond.subscriptionCount.collect { updateSampling() }
        }
    }

    override fun updateConfig(config: PlayerConfig) {
        val next = config.normalized()
        if (next == playerConfig && exoPlayer != null) return

        val speed = exoPlayer?.playbackParameters?.speed ?: 1f
        release()
        playerConfig = next
        val nextPlayer = buildPlayer(appContext, next)
        nextPlayer.setPlaybackSpeed(speed)
        exoPlayer = nextPlayer
        _player.value = nextPlayer
        updatePlaybackState()
    }

    override suspend fun setSource(
        source: EngineSource,
        startPositionMs: Long?,
        playWhenReady: Boolean,
        metadata: MediaMetadata?,
        requestStartedAtMs: Long?
    ) {
        val player = ensurePlayer()
        val generation = ++sourceGeneration
        val commandVersion = playbackCommandVersion
        val buildStartedAtMs = SystemClock.elapsedRealtime()
        val metrics = if (Logger.isDebug) {
            PlaybackMetricsRecorder(SystemClock::elapsedRealtime, requestStartedAtMs ?: buildStartedAtMs)
        } else null
        try {
            val itemMetadata = metadata ?: player.currentMediaItem?.mediaMetadata ?: MediaMetadata.EMPTY
            val mediaSource = coroutineScope {
                val job = async(start = CoroutineStart.LAZY) { buildMediaSource(source, itemMetadata, metrics) }
                sourceBuildJob?.cancel()
                sourceBuildJob = job
                try { job.await() } finally { if (sourceBuildJob === job) sourceBuildJob = null }
            }
            currentCoroutineContext().ensureActive()
            if (generation != sourceGeneration || player !== exoPlayer) {
                throw CancellationException("Playback source superseded")
            }
            firstFrameSeq = 0L
            finishMetrics()
            metrics?.onSourceBuilt(buildStartedAtMs)
            activeMetrics = metrics
            _currentSource.value = source
            player.setWakeMode(if (source.isAudioOnly) C.WAKE_MODE_LOCAL else C.WAKE_MODE_NONE)
            resetDownloadSpeed()
            player.setMediaSource(mediaSource, startPositionMs?.coerceAtLeast(0L) ?: C.TIME_UNSET)
            // A pause/play command during index loading takes precedence over the request.
            if (commandVersion == playbackCommandVersion) player.playWhenReady = playWhenReady
            player.prepare()
            updatePlaybackProgress()
            updatePlaybackState { it.copy(errorMessage = null) }
            updateSampling()
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (generation != sourceGeneration || player !== exoPlayer) {
                throw CancellationException("Playback source superseded", t)
            }
            Logger.e(TAG, t) { "set source failed type=${source::class.simpleName} msg=${t.message}" }
            updatePlaybackState { it.copy(errorMessage = t.message ?: "加载媒体源失败") }
            updatePlaybackProgress()
            throw t
        }
    }

    override fun play() {
        playbackCommandVersion++
        val player = ensurePlayer()
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
        if (player.playerError != null) player.prepare()
        player.play()
        updatePlaybackProgress()
        updatePlaybackState()
        updateSampling()
    }

    override fun pause() {
        playbackCommandVersion++
        val player = exoPlayer ?: return
        player.pause()
        updatePlaybackProgress()
        updatePlaybackState()
        updateSampling()
    }

    override fun setSpeed(speed: Float) {
        if (!speed.isFinite()) return
        val player = exoPlayer ?: return
        val clampedSpeed = speed.coerceIn(0.25f, 3f)
        if (player.playbackParameters.speed == clampedSpeed) return
        player.setPlaybackSpeed(clampedSpeed)
        updatePlaybackProgress()
        updatePlaybackState()
    }

    override fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val duration = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, duration)
        if (target == player.currentPosition) return
        player.seekTo(target)
        updatePlaybackProgress()
    }

    override fun setMediaMetadata(metadata: MediaMetadata) {
        val player = exoPlayer ?: return
        val current = player.currentMediaItem ?: return
        if (current.mediaMetadata == metadata) return
        val next = current.buildUpon()
            .setMediaMetadata(metadata)
            .build()
        player.replaceMediaItem(player.currentMediaItemIndex, next)
    }

    override fun stopForReuse() {
        sourceGeneration++
        sourceBuildJob?.cancel()
        sourceBuildJob = null
        finishMetrics()
        stopSampling()
        val player = exoPlayer ?: run {
            resetRuntimeState()
            _currentSource.value = null
            resetPlaybackFlows()
            return
        }
        resetRuntimeState()
        _currentSource.value = null
        player.pause()
        player.stop()
        player.clearMediaItems()
        resetPlaybackFlows()
    }

    override fun release() {
        sourceGeneration++
        sourceBuildJob?.cancel()
        sourceBuildJob = null
        finishMetrics()
        stopSampling()
        val player = exoPlayer
        resetRuntimeState()
        exoPlayer = null
        _player.value = null
        _currentSource.value = null
        resetPlaybackFlows()
        player?.removeListener(playerListener)
        player?.removeAnalyticsListener(analyticsListener)
        player?.release()
    }

    private fun buildPlayer(context: Context, config: PlayerConfig): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(config.decoderFallback)
            .setMediaCodecSelector(buildCodecSelector(config))

        return ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(buildLoadControl(config))
            .setWakeMode(C.WAKE_MODE_NONE)
            .build()
            .apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build(),
                    true
                )
                setHandleAudioBecomingNoisy(true)
                addListener(playerListener)
                addAnalyticsListener(analyticsListener)
            }
    }

    private fun buildCodecSelector(config: PlayerConfig): MediaCodecSelector {
        return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            when (config.decoderMode) {
                DecoderMode.Hard -> {
                    val infos = MediaCodecSelector.DEFAULT
                        .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                    infos.sortedBy { if (it.hardwareAccelerated) 0 else if (it.softwareOnly) 2 else 1 }
                }

                DecoderMode.Soft -> MediaCodecSelector.PREFER_SOFTWARE
                    .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            }
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val player = buildPlayer(appContext, playerConfig)
        exoPlayer = player
        _player.value = player
        resetPlaybackFlows()
        return player
    }

    private fun buildLoadControl(config: PlayerConfig): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMsForStreaming(
                config.minBufferMs,
                config.maxBufferMs,
                config.playBufferMs,
                config.rebufferMs
            )
            .setBufferDurationsMsForLocalPlayback(1_000, 5_000, 100, 250)
            .setTargetBufferBytes(32 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholdsForStreaming(false)
            .setPrioritizeTimeOverSizeThresholdsForLocalPlayback(false)
            .setBackBuffer(config.backBufferMs, false)
            .build()
    }

    private suspend fun buildMediaSource(
        source: EngineSource,
        metadata: MediaMetadata,
        metrics: PlaybackMetricsRecorder?
    ): MediaSource {
        val dataSources = PlaybackDataSources(appContext, videoOkHttpClient, source, networkTransferListener, metrics)
        return when (source) {
            is EngineSource.LiveFlv -> {
                val mediaSourceFactory = buildProgressiveMediaSourceFactory(dataSources)
                val item = mediaItem(source.url, metadata)
                    .buildUpon()
                    .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
                    .build()
                mediaSourceFactory.createMediaSource(item)
            }

            is EngineSource.LocalMerged -> {
                val mediaSourceFactory = buildProgressiveMediaSourceFactory(dataSources)
                val video = mediaSourceFactory.createMediaSource(mediaItem(source.videoUrl, metadata))
                if (source.audioUrl.isNullOrBlank()) {
                    video
                } else {
                    val audio = mediaSourceFactory.createMediaSource(mediaItem(source.audioUrl, metadata))
                    MergingMediaSource(true, video, audio)
                }
            }

            is EngineSource.SingleFileDash -> singleFileDashMediaSourceFactory.create(source, metadata, dataSources)

            is EngineSource.Progressive -> {
                val mediaSourceFactory = buildProgressiveMediaSourceFactory(dataSources)
                if (source.segments.size == 1) {
                    mediaSourceFactory.createMediaSource(
                        mediaItem(source.segments.first().url, metadata)
                    )
                } else {
                    val builder = ConcatenatingMediaSource2.Builder()
                    source.segments.forEach { segment ->
                        builder.add(
                            mediaSourceFactory.createMediaSource(mediaItem(segment.url, metadata)),
                            segment.durationMs ?: C.TIME_UNSET
                        )
                    }
                    builder.build()
                }
            }
        }
    }

    private suspend fun buildProgressiveMediaSourceFactory(dataSources: PlaybackDataSources): ProgressiveMediaSource.Factory =
        ProgressiveMediaSource.Factory(dataSources.factory())
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(1))

    private fun finishMetrics() {
        activeMetrics?.let { metrics ->
            metrics.finish()
            Logger.d(TAG) { "playback diagnostics=${metrics.snapshot()}" }
        }
        activeMetrics = null
    }

    private fun mediaItem(uri: String, metadata: MediaMetadata): MediaItem {
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun updatePlaybackState(
        transform: (PlayerPlaybackState) -> PlayerPlaybackState = { it }
    ) {
        val player = exoPlayer
        _playbackState.update { state ->
            transform(
                state.copy(
                    isPlaying = player?.isPlaying ?: false,
                    playWhenReady = player?.playWhenReady ?: false,
                    playbackState = (player?.playbackState ?: Player.STATE_IDLE).toPlaybackState(),
                    speed = player?.playbackParameters?.speed ?: 1f,
                    videoWidth = player?.videoSize?.width ?: 0,
                    videoHeight = player?.videoSize?.height ?: 0,
                    firstFrameSeq = firstFrameSeq,
                    videoDecoderName = videoDecoderName,
                    audioDecoderName = audioDecoderName
                )
            )
        }
    }

    private fun updatePlaybackProgress() {
        val player = exoPlayer
        val durationMs = player?.duration?.takeIf { it > 0L } ?: 0L
        val upperBound = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        _playbackProgress.value = PlaybackProgress(
            positionMs = player?.currentPosition?.coerceIn(0L, upperBound) ?: 0L,
            bufferedPositionMs = player?.bufferedPosition?.coerceIn(0L, upperBound) ?: 0L,
            durationMs = durationMs
        )
    }

    private fun updateSampling() {
        val player = exoPlayer
        val measureSpeed = player?.isLoading == true && _downloadSpeedBytesPerSecond.subscriptionCount.value > 0
        speedMeter.setEnabled(measureSpeed, SystemClock.elapsedRealtime())
        if (!measureSpeed) _downloadSpeedBytesPerSecond.value = 0L
        if (player == null || (!player.isPlaying && !player.isLoading)) {
            stopSampling()
            return
        }
        if (samplingJob?.isActive == true) return
        samplingJob = runtimeScope.launch {
            while (isActive) {
                delay(SAMPLE_INTERVAL_MS)
                updatePlaybackProgress()
                if (speedMeter.enabled) {
                    _downloadSpeedBytesPerSecond.value = speedMeter.sample(SystemClock.elapsedRealtime())
                }
            }
        }
    }

    private fun stopSampling() {
        samplingJob?.cancel()
        samplingJob = null
        resetDownloadSpeed()
    }

    private fun resetDownloadSpeed() {
        speedMeter.setEnabled(false, SystemClock.elapsedRealtime())
        _downloadSpeedBytesPerSecond.value = 0L
    }

    private fun resetPlaybackFlows() {
        _playbackState.value = PlayerPlaybackState()
        _playbackProgress.value = PlaybackProgress()
        resetDownloadSpeed()
    }

    private fun resetRuntimeState() {
        firstFrameSeq = 0L
        videoDecoderName = null
        audioDecoderName = null
    }

    private fun Int.toPlaybackState(): PlaybackState {
        return when (this) {
            Player.STATE_BUFFERING -> PlaybackState.Buffering
            Player.STATE_READY -> PlaybackState.Ready
            Player.STATE_ENDED -> PlaybackState.Ended
            else -> PlaybackState.Idle
        }
    }

    private fun Int.isSeekDiscontinuity(): Boolean {
        return this == Player.DISCONTINUITY_REASON_SEEK ||
            this == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
    }

    private companion object {
        const val TAG = "Media3Player"
        const val SAMPLE_INTERVAL_MS = 1_000L
    }
}
