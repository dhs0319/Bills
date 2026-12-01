package com.dhs0319.bills.infra.player

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.dhs0319.bills.core.model.PlaybackProgress
import kotlinx.coroutines.flow.StateFlow

enum class DecoderMode {
    Hard,
    Soft
}

data class PlayerConfig(
    val minBufferMs: Int = 2_000,
    val maxBufferMs: Int = 15_000,
    val playBufferMs: Int = 250,
    val rebufferMs: Int = 1_500,
    val backBufferMs: Int = 2_000,
    val decoderMode: DecoderMode = DecoderMode.Hard,
    val decoderFallback: Boolean = true
)

internal fun PlayerConfig.normalized(): PlayerConfig {
    val playMs = playBufferMs.coerceAtLeast(0)
    val rebuffer = rebufferMs.coerceAtLeast(0)
    val minMs = minBufferMs.coerceAtLeast(maxOf(playMs, rebuffer))
    return copy(
        minBufferMs = minMs,
        maxBufferMs = maxBufferMs.coerceAtLeast(minMs),
        playBufferMs = playMs,
        rebufferMs = rebuffer,
        backBufferMs = backBufferMs.coerceAtLeast(0)
    )
}

interface PlayerEngine {
    val player: StateFlow<Player?>
    val currentSource: StateFlow<EngineSource?>
    val playbackState: StateFlow<PlayerPlaybackState>
    val playbackProgress: StateFlow<PlaybackProgress>
    val downloadSpeedBytesPerSecond: StateFlow<Long>

    fun updateConfig(config: PlayerConfig)
    suspend fun setSource(
        source: EngineSource,
        startPositionMs: Long? = null,
        playWhenReady: Boolean = true,
        metadata: MediaMetadata? = null,
        requestStartedAtMs: Long? = null
    )
    fun play()
    fun pause()
    fun setSpeed(speed: Float)
    fun seekTo(positionMs: Long)
    fun setMediaMetadata(metadata: MediaMetadata)
    fun stopForReuse()
    fun release()
}
