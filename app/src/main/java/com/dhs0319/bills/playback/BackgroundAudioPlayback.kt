package com.dhs0319.bills.playback

import com.dhs0319.bills.core.model.PlayerPlaybackPrefs
import com.dhs0319.bills.infra.player.EngineSource

internal fun EngineSource?.allowsBackgroundPlayback(prefs: PlayerPlaybackPrefs): Boolean =
    when {
        this == null -> false
        isAudioOnly -> prefs.backgroundAudioPlayback
        else -> prefs.backgroundPlayback
    }

/** Remembers only audio paused by the app's background policy, never video or a replaced source. */
internal class BackgroundAudioPlayback {
    private var pausedSource: EngineSource? = null

    fun update(
        source: EngineSource?,
        playWhenReady: Boolean,
        enabled: Boolean,
        isForeground: Boolean,
        canResume: Boolean = true
    ): Boolean? {
        if (source !== pausedSource) pausedSource = null
        if (!canResume) pausedSource = null
        if (source?.isAudioOnly != true || !canResume) return null
        if (!isForeground && !enabled) {
            if (!playWhenReady) return null
            pausedSource = source
            return false
        }
        if (pausedSource === source) {
            pausedSource = null
            if (!playWhenReady) return true
        }
        return null
    }
}
