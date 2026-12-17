package com.dhs0319.bills.core.model

interface VideoQueueItem {
    val target: VideoTarget?
    // Watch later can resolve an absent card ID from the target URI.
    val queueAid: Long get() = (target as? VideoTarget.Ugc)?.aid ?: 0L
    val title: String
    val cover: String?
    val ownerName: String?
    val viewText: String?
    val danmakuText: String?
    val durationSec: Long?
}

// Only retain paging callbacks, never the originating screen.
class VideoQueuePage(
    val items: List<VideoQueueItem>,
    val loadPrevious: (suspend () -> VideoQueuePage)? = null,
    val loadNext: (suspend () -> VideoQueuePage)? = null
)
