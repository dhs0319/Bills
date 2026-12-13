package com.dhs0319.bills.playback

import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.PlayerPlaybackPrefs
import com.dhs0319.bills.core.model.StreamPlaybackSessionState
import com.dhs0319.bills.core.model.StreamPlaybackTarget

enum class PlaybackHostMode {
    Hidden,
    Expanded,
    Mini
}

internal enum class MiniPlayerKind { Video, VideoAudio, Listen }

internal fun StreamPlaybackSessionState.miniPlayerKind(
    mode: PlaybackHostMode,
    prefs: PlayerPlaybackPrefs,
    onDetailPage: Boolean
): MiniPlayerKind? {
    if (mode == PlaybackHostMode.Expanded || onDetailPage) return null
    if (target == null) {
        // FM owns its source directly. The audio host also checks the source and its FM metadata.
        return if (mode == PlaybackHostMode.Hidden && prefs.backgroundAudioPlayback) MiniPlayerKind.Listen else null
    }
    if (mode != PlaybackHostMode.Mini || !canMinimize(prefs)) return null
    return if (isAudioOnly) MiniPlayerKind.VideoAudio else MiniPlayerKind.Video
}

internal fun StreamPlaybackSessionState.canMinimize(prefs: PlayerPlaybackPrefs): Boolean = when (target) {
    is StreamPlaybackTarget.Live -> prefs.inAppMiniPlayer
    is StreamPlaybackTarget.Video -> if (isAudioOnly) {
        prefs.inAppMiniPlayer || prefs.backgroundAudioPlayback
    } else {
        prefs.inAppMiniPlayer && !waitingForPlay && (playbackState != PlaybackState.Ended || isPreparing)
    }
    null -> false
}

internal val StreamPlaybackSessionState.playRequested: Boolean
    get() = playWhenReady && !waitingForPlay && playbackState != PlaybackState.Ended && playerError == null
