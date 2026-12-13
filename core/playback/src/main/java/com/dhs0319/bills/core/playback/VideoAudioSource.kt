package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlaybackAudio
import com.dhs0319.bills.infra.player.EngineSource

internal fun EngineSource.audioOnlySource(audio: PlaybackAudio?, durationMs: Long): EngineSource.Progressive? {
    audio ?: return null
    val dashSource = this as? EngineSource.SingleFileDash
    val audioUrl = dashSource?.audioUrl?.takeIf(String::isNotBlank)
        ?: audio.url.takeIf(String::isNotBlank)
        ?: return null
    val audioBackups = if (dashSource?.audioUrl == audioUrl) {
        dashSource.audioBackupUrls
    } else {
        audio.backupUrls
    }
    return EngineSource.Progressive(
        segments = listOf(
            EngineSource.ProgressiveSegment(
                url = audioUrl,
                durationMs = durationMs,
                backupUrls = audioBackups
            )
        ),
        isAudioOnly = true
    )
}
