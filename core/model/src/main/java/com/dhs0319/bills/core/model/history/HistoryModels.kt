package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

enum class HistoryTab(
    val business: String,
    val title: String
) {
    ALL("all", "全部"),
    ARCHIVE("archive", "视频"),
    LIVE("live", "直播"),
    ARTICLE("article", "专栏");

    companion object {
        fun fromBusiness(business: String): HistoryTab {
            return entries.firstOrNull { it.business == business } ?: ALL
        }
    }
}

@Immutable
data class HistoryCursor(
    val max: Long = 0L,
    val maxTp: Int = 0
)

@Immutable
data class HistoryPage(
    val items: List<HistoryItem>,
    val cursor: HistoryCursor,
    val hasMore: Boolean
)

@Immutable
data class HistorySearchPage(
    val items: List<HistoryItem>,
    val hasMore: Boolean
)

@Immutable
data class HistoryItem(
    val key: String,
    val type: String,
    val typeLabel: String,
    val title: String,
    val cover: String?,
    val ownerName: String?,
    val badge: String?,
    val subtitle: String?,
    val deviceLabel: String?,
    val viewedAtSec: Long,
    val progressSec: Long?,
    val durationSec: Long?,
    val target: HistoryTarget?,
    val historyId: Long = 0L
) {
    val isOpenable: Boolean
        get() = target != null
}

sealed interface HistoryTarget {
    @Immutable
    data class Video(val target: VideoTarget) : HistoryTarget

    @Immutable
    data class Live(val route: LiveRoute) : HistoryTarget

    @Immutable
    data class Article(val opusId: String, val opusType: Int) : HistoryTarget
}

enum class WatchLaterTab(
    val sortField: Int,
    val title: String
) {
    UNFINISHED(10, "未看完"),
    ALL(1, "全部")
}

@Immutable
data class WatchLaterCursor(
    val startKey: String = "",
    val splitKey: String = ""
)

@Immutable
data class WatchLaterPage(
    val items: List<WatchLaterItem>,
    val cursor: WatchLaterCursor,
    val hasMore: Boolean
)

@Immutable
data class WatchLaterItem(
    val key: String,
    val aid: Long,
    val cardType: Int,
    override val title: String,
    override val cover: String?,
    override val ownerName: String?,
    override val viewText: String?,
    override val danmakuText: String?,
    override val durationSec: Long?,
    val progressSec: Long?,
    val addedAtSec: Long,
    val badge: String?,
    override val target: VideoTarget?
) : VideoQueueItem {
    val isOpenable: Boolean
        get() = target != null

    val isSectionDivider: Boolean
        get() = cardType != CARD_TYPE_VIDEO && aid <= 0L && title.isNotBlank()

    companion object {
        const val CARD_TYPE_VIDEO = 0
    }
}
