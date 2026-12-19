package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class SpaceRoute(
    val mid: Long = 0L,
    val name: String? = null,
    val from: Int = SpaceRouteTool.FROM_DEFAULT,
    val fromViewAid: Long? = null
)

object SpaceRouteTool {
    const val FROM_DEFAULT = 0
}

@Immutable
data class SpaceHome(
    val profile: SpaceProfile,
    val bannerUrl: String?,
    val nightBannerUrl: String?,
    val videos: List<SpaceVideo>,
    val orders: List<SpaceOrderOption>,
    val defaultOrder: String,
    val hasMore: Boolean,
    val collections: List<SpaceCategory.Collection> = emptyList(),
    val resumeAid: Long? = null
)

@Immutable
data class SpaceProfile(
    val mid: Long,
    val name: String,
    val face: String?,
    val sign: String,
    val level: Int,
    val vipLabel: String?,
    val fansCount: Long,
    val followingCount: Long,
    val likeCount: Long,
    val videoCount: Int,
    val articleCount: Int,
    val seasonCount: Int,
    val seriesCount: Int,
    val tags: List<String>,
    val relation: Int = -999,
    val guestRelation: Int = -999,
    val verification: SpaceVerification? = null
)

@Immutable
data class SpaceVerification(
    val description: String,
    val organization: Boolean
)

@Immutable
data class SpaceVideo(
    val aid: Long,
    val cid: Long,
    override val target: VideoTarget.Ugc,
    override val title: String,
    override val cover: String,
    val author: String?,
    val categoryName: String?,
    override val durationSec: Long,
    override val viewText: String,
    override val danmakuText: String?,
    val publishTimeText: String?,
    val publishTimeSec: Long = 0L
) : VideoQueueItem {
    override val ownerName get() = author
}

class SpacePlaylist(
    val page: VideoQueuePage,
    val ownerName: String,
    val total: Int?,
    val collectionName: String? = null,
    val ascending: Boolean = false,
    val startAid: Long? = null,
    val loadByTime: (suspend (oldestFirst: Boolean, loaded: VideoQueuePage) -> VideoQueuePage)? = null
)

@Immutable
data class SpaceOrderOption(
    val title: String,
    val value: String
)

@Immutable
data class SpaceArchivePage(
    val videos: List<SpaceVideo>,
    val orders: List<SpaceOrderOption>,
    val hasMore: Boolean,
    val hasPrevious: Boolean = false,
    val resumeAid: Long? = null
)

@Immutable
sealed interface SpaceCategory {
    val label: String
    val key: String

    data object Videos : SpaceCategory {
        override val label = "视频"
        override val key = "videos"
    }

    data object Opuses : SpaceCategory {
        override val label = "图文"
        override val key = "opuses"
    }

    @Immutable
    data class Collection(
        val kind: Kind,
        val id: Long,
        override val label: String,
        val total: Int? = null
    ) : SpaceCategory {
        enum class Kind { SEASON, SERIES }
        override val key = "$kind:$id"
    }
}

@Immutable
data class SpaceOpus(
    val id: String,
    val title: String,
    val cover: String?,
    val published: String?,
    val likes: String?
)

data class SpaceListPage<T>(val items: List<T>, val hasMore: Boolean)
data class SpaceCollectionVideoPage(val items: List<SpaceVideo>, val next: Long?, val total: Int?)
data class SpaceOpusPage(val items: List<SpaceOpus>, val nextOffset: String?)
