package com.dhs0319.bills.core.playback

import androidx.media3.common.Player
import com.dhs0319.bills.core.model.DanmakuSessionState
import com.dhs0319.bills.core.model.PlaybackMarker
import com.dhs0319.bills.core.model.PlaybackProgress
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoDetailResult
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoSleepTimerState
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import kotlinx.coroutines.flow.StateFlow

class VideoPlaybackRestore(
    val target: VideoTarget,
    val detail: VideoDetailResult?,
    val positionMs: Long?,
    val audioOnly: Boolean,
)

interface VideoPlaybackController {
    val player: StateFlow<Player?>
    val currentTarget: StateFlow<StreamPlaybackTarget?>
    val videoState: StateFlow<VideoPlaybackState>
    val playbackProgress: StateFlow<PlaybackProgress>
    val segmentMarkers: StateFlow<List<PlaybackMarker>>
    val skipPrompt: StateFlow<SegmentPrompt?>
    val downloadSpeedBytesPerSecond: StateFlow<Long>
    val danmakuState: StateFlow<DanmakuSessionState>
    val sleepTimerState: StateFlow<VideoSleepTimerState>
    val watchLaterQueue: StateFlow<WatchLaterQueueState?>

    fun openVideo(target: VideoTarget, audioOnly: Boolean = false)
    fun restoreVideo(restore: VideoPlaybackRestore, autoPlay: Boolean?)
    fun playWatchLater(tab: WatchLaterTab, asc: Boolean, page: WatchLaterPage): VideoTarget?
    fun playSpacePlaylist(playlist: SpacePlaylist): VideoTarget?
    fun selectWatchLater(index: Int)
    suspend fun toggleQueueOrder(): Boolean
    fun loadMoreWatchLater(previous: Boolean = false)
    fun play()
    fun pause()
    fun setSleepTimer(minutes: Int, isCustom: Boolean = false)
    fun seekTo(positionMs: Long)
    fun activateSegmentPrompt(prompt: SegmentPrompt)
    fun dismissSegmentPrompt(prompt: SegmentPrompt)
    fun setSpeed(speed: Float)
    fun switchVideoQuality(quality: Int)
    suspend fun switchVideoToAudioOnly(): Boolean
    suspend fun restoreVideoFromAudioOnly(): Boolean
}
