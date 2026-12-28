package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlaybackAudio
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.infra.player.EngineSource

private const val AUDIO_64K = 30216
private const val AUDIO_132K = 30232
private const val AUDIO_192K = 30280
internal const val AUDIO_DOLBY = 30250
internal const val AUDIO_HI_RES = 30251

internal fun selectVideoAudio(
    stream: PlaybackStream,
    audios: List<PlaybackAudio>,
    preferredId: Int
): PlaybackAudio? {
    val targetId = when (stream.quality) {
        in 1..32 -> AUDIO_64K
        in 33..79 -> AUDIO_132K
        else -> AUDIO_192K
    }
    val automaticId = (stream as? PlaybackStream.Dash)?.audioId ?: targetId

    // 一次扫描按偏好、服务端关联、画质匹配的顺序选音。缺档时优先降级。
    var best: PlaybackAudio? = null
    var bestRank = Int.MAX_VALUE
    for (audio in audios) {
        val id = audio.id
        val rank = when {
            id <= 0 -> continue
            id == preferredId -> return audio
            id == AUDIO_DOLBY || id == AUDIO_HI_RES -> continue
            id == automaticId -> 0
            id == targetId -> 1
            id == AUDIO_132K -> 2
            id == AUDIO_64K -> 3
            id == AUDIO_192K -> 4
            else -> 5
        }
        if (rank == 0 && preferredId <= 0) return audio
        if (rank < bestRank) {
            best = audio
            bestRank = rank
        }
    }
    return best
}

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
