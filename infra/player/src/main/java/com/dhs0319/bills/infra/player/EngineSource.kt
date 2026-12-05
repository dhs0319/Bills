package com.dhs0319.bills.infra.player

sealed interface EngineSource {

    // Audio features opt in explicitly; a video's audio track is still video playback.
    val isAudioOnly: Boolean get() = false

    data class LiveFlv(val url: String, val backupUrls: List<String> = emptyList()) : EngineSource

    data class LocalMerged(
        val videoUrl: String,
        val audioUrl: String? = null
    ) : EngineSource

    data class SingleFileDash(
        val videoUrl: String,
        val audioUrl: String? = null,
        val videoSampleMimeType: String? = null,
        val audioSampleMimeType: String? = null,
        val durationMs: Long? = null,
        val videoBackupUrls: List<String> = emptyList(),
        val audioBackupUrls: List<String> = emptyList()
    ) : EngineSource

    data class ProgressiveSegment(
        val url: String,
        val durationMs: Long?,
        val backupUrls: List<String> = emptyList()
    )

    data class Progressive(
        val segments: List<ProgressiveSegment>,
        override val isAudioOnly: Boolean = false
    ) : EngineSource
}
