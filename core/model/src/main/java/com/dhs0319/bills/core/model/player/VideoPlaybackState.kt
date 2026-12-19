package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

enum class PlaybackState {
    Idle,
    Buffering,
    Ready,
    Ended
}

@Immutable
data class VideoPlaybackState(
    val biz: PlayBiz,
    val ids: ResolvedVideoIds = ResolvedVideoIds(),
    val detail: VideoDetail? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val isPreparing: Boolean = false,
    val playbackSource: PlaybackSource? = null,
    val currentStream: PlaybackStream? = null,
    val currentAudio: PlaybackAudio? = null,
    val waitingForPlay: Boolean = false,
    val error: PlaybackError? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val playbackState: PlaybackState = PlaybackState.Idle,
    val speed: Float = 1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoDecoderName: String? = null,
    val audioDecoderName: String? = null,
    val renderedFrameCount: Long = 0L,
    val seekEventId: Long = 0L,
    val playerError: String? = null,
    val detailPlaceholder: VideoDetail? = null,
    val detailConnectionFailed: Boolean = false,
    val isAudioOnly: Boolean = false,
    val target: VideoTarget? = null
) {
    val hasRenderedFirstFrame: Boolean get() = renderedFrameCount > 0L

    val playRequested: Boolean
        get() = playWhenReady && playbackState != PlaybackState.Ended && playerError == null
}
