package com.dhs0319.bills.core.playback

import android.net.Uri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.dhs0319.bills.core.download.VideoDownloadRepository
import com.dhs0319.bills.core.model.DownloadPlaybackState
import com.dhs0319.bills.core.model.DownloadPlaybackStatus
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.model.VideoDownloadTask
import com.dhs0319.bills.core.model.summaryLabel
import com.dhs0319.bills.infra.player.EngineSource
import com.dhs0319.bills.infra.player.PlayerEngine
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Singleton
class DownloadPlaybackControllerImpl @Inject constructor(
    private val downloadRepository: VideoDownloadRepository,
    private val playerSettings: AppSettings,
    private val playerEngine: PlayerEngine
) : DownloadPlaybackController {

    override val player: StateFlow<Player?> = playerEngine.player
    override val playbackProgress: StateFlow<PlaybackProgress> = playerEngine.playbackProgress

    private val runtimeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val session = MutableStateFlow(DownloadPlaybackSession())
    private val _state = MutableStateFlow(DownloadPlaybackState())
    override val state: StateFlow<DownloadPlaybackState> = _state.asStateFlow()
    private var openGeneration = 0L

    init {
        runtimeScope.launch {
            combine(session, playerEngine.playbackState) { session, state ->
                val task = session.task
                    ?: return@combine DownloadPlaybackState(error = session.error)
                DownloadPlaybackState(
                    taskId = task.id,
                    title = task.title,
                    subtitle = task.summaryLabel(),
                    isPreparing = session.isPreparing,
                    isPlaying = state.isPlaying,
                    playWhenReady = state.playWhenReady,
                    playbackStatus = state.playbackState.toModel(),
                    durationMs = task.durationMs,
                    speed = state.speed,
                    seekEventId = state.seekEventSeq,
                    videoWidth = state.videoWidth,
                    videoHeight = state.videoHeight,
                    error = session.error ?: state.errorMessage
                )
            }.collect { _state.value = it }
        }
    }

    override suspend fun open(taskId: Long) {
        val generation = ++openGeneration
        if (taskId <= 0L) {
            session.value = DownloadPlaybackSession(error = "缓存任务无效")
            return
        }
        val task = downloadRepository.getTask(taskId)
        if (generation != openGeneration) return
        if (task == null) {
            session.value = DownloadPlaybackSession(error = "缓存不存在")
            return
        }
        if (!task.isPlayable) {
            session.value = DownloadPlaybackSession(task = task, error = "缓存未完成")
            return
        }
        session.value = DownloadPlaybackSession(task = task, isPreparing = true)
        try {
            val config = playerSettings.state.first().toPlayerConfig()
            if (generation != openGeneration) return
            playerEngine.updateConfig(config)
            playerEngine.setSource(
                source = task.toEngineSource(),
                startPositionMs = 0L,
                playWhenReady = true,
                metadata = MediaMetadata.Builder()
                    .setTitle(task.title.takeIf(String::isNotBlank))
                    .setArtist(task.summaryLabel().takeIf(String::isNotBlank))
                    .build()
            )
            if (generation == openGeneration) session.value = DownloadPlaybackSession(task = task)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            if (generation != openGeneration) return
            session.value = DownloadPlaybackSession(
                task = task,
                error = t.message ?: "打开缓存失败"
            )
        }
    }

    override fun play() {
        playerEngine.play()
    }

    override fun pause() {
        playerEngine.pause()
    }

    override fun seekTo(positionMs: Long) {
        playerEngine.seekTo(positionMs)
    }

    override fun setSpeed(speed: Float) {
        playerEngine.setSpeed(speed)
    }

    override fun release() {
        openGeneration++
        session.value = DownloadPlaybackSession()
        playerEngine.release()
    }

    private fun VideoDownloadTask.toEngineSource(): EngineSource {
        val videoUri = videoPath?.let { Uri.fromFile(java.io.File(it)).toString() }
        val audioUri = audioPath?.let { Uri.fromFile(java.io.File(it)).toString() }
        return when {
            !videoUri.isNullOrBlank() -> EngineSource.LocalMerged(
                videoUrl = videoUri,
                audioUrl = audioUri
            )
            !audioUri.isNullOrBlank() -> EngineSource.Progressive(
                segments = listOf(EngineSource.ProgressiveSegment(audioUri, durationMs))
            )
            else -> error("缓存文件不存在")
        }
    }

    private fun PlaybackState.toModel(): DownloadPlaybackStatus {
        return when (this) {
            PlaybackState.Buffering -> DownloadPlaybackStatus.BUFFERING
            PlaybackState.Ready -> DownloadPlaybackStatus.READY
            PlaybackState.Ended -> DownloadPlaybackStatus.ENDED
            PlaybackState.Idle -> DownloadPlaybackStatus.IDLE
        }
    }
}

private data class DownloadPlaybackSession(
    val task: VideoDownloadTask? = null,
    val isPreparing: Boolean = false,
    val error: String? = null
)
