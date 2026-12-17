package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoTarget

sealed interface VideoAudioTrack {
    data class WatchLater(val index: Int) : VideoAudioTrack
    data class Part(val cid: Long) : VideoAudioTrack
    data class Episode(val target: VideoTarget) : VideoAudioTrack
}

data class VideoAudioTracks(
    val previous: VideoAudioTrack? = null,
    val next: VideoAudioTrack? = null
)

fun VideoPlaybackState.audioTracks(queue: WatchLaterQueueState?): VideoAudioTracks {
    if (isPreparing) return VideoAudioTracks()
    // Keep the same list at both ends, even when another playlist is available.
    if (queue != null) {
        if (queue.items.getOrNull(queue.index)?.queueAid != ids.aid) return VideoAudioTracks()
        fun item(index: Int) = queue.items.getOrNull(index)?.target?.let { VideoAudioTrack.WatchLater(index) }
        return VideoAudioTracks(item(queue.previousIndex), item(queue.nextIndex))
    }
    val video = detail ?: return VideoAudioTracks()
    if (biz == PlayBiz.UGC && video.pages.size > 1) {
        if (ids.aid <= 0L || ids.cid <= 0L) return VideoAudioTracks()
        val current = video.pages.indexOfFirst { it.cid == ids.cid }
        if (current < 0) return VideoAudioTracks()
        fun part(index: Int) = video.pages.getOrNull(index)?.cid
            ?.takeIf { it > 0L && it != ids.cid }?.let { VideoAudioTrack.Part(it) }
        return VideoAudioTracks(part(current - 1), part(current + 1))
    }
    val season = video.season ?: return VideoAudioTracks()
    val episodes = season.sections.flatMap { it.eps }
    val current = episodes.indexOfFirst { it.isCurrent(ids) }
    if (current < 0) return VideoAudioTracks()
    fun episode(index: Int): VideoAudioTrack.Episode? {
        val item = episodes.getOrNull(index) ?: return null
        if (item.isCurrent(ids)) return null
        val valid = when (val target = item.target) {
            is VideoTarget.Ugc -> target.aid > 0L || !target.bvid.isNullOrBlank()
            is VideoTarget.Pgc -> target.epId > 0L || (target.aid > 0L && target.cid > 0L)
            is VideoTarget.Pugv -> target.epId > 0L
        }
        return if (valid) VideoAudioTrack.Episode(item.target) else null
    }
    return VideoAudioTracks(episode(current - 1), episode(current + 1))
}
