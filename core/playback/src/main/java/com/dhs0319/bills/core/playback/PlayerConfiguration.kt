package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlayerSettingsState
import com.dhs0319.bills.infra.player.DecoderMode
import com.dhs0319.bills.infra.player.PlayerConfig

internal fun PlayerSettingsState.toPlayerConfig(): PlayerConfig {
    val profile = buffer.profile
    return PlayerConfig(
        minBufferMs = profile.minBufferMs,
        maxBufferMs = profile.maxBufferMs,
        playBufferMs = profile.playBufferMs,
        rebufferMs = profile.rebufferMs,
        backBufferMs = profile.backBufferMs,
        decoderMode = if (playback.preferSoftwareDecode) DecoderMode.Soft else DecoderMode.Hard,
        decoderFallback = playback.decoderFallback
    )
}

internal fun PlayerConfig.forLive(): PlayerConfig = copy(
    minBufferMs = minBufferMs.coerceAtMost(2_000),
    maxBufferMs = maxBufferMs.coerceAtMost(5_000),
    rebufferMs = rebufferMs.coerceAtMost(1_000),
    backBufferMs = 0
)
