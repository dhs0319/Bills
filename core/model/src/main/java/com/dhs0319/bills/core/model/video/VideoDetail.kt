package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class VideoDetail(
    val title: String,
    val cover: String? = null,
    val owner: VideoOwner? = null,
    val stat: VideoStat? = null,
    val pubTs: Long? = null,
    val tags: List<String> = emptyList(),
    val desc: String = "",
    val staffs: List<VideoStaff> = emptyList(),
    val season: VideoSeason? = null,
    val pages: List<VideoPagePart> = emptyList(),
    val relates: List<VideoRelate> = emptyList(),
    val isLiked: Boolean = false,
    val isDisliked: Boolean = false,
    val isFavorited: Boolean = false,
    val userCoinCount: Int = 0,
    val needsWebExtras: Boolean = false,
    val coverFromHint: Boolean = false
)

@Immutable
data class VideoDetailResult(
    val detail: VideoDetail,
    val ids: ResolvedVideoIds,
    val biz: PlayBiz
)

@Immutable
data class VideoOwner(
    val mid: Long,
    val name: String,
    val fansText: String?,
    val arcCountText: String?,
    val face: String?,
    val isFollowing: Boolean = false,
    val isFollowedBy: Boolean = false
)

@Immutable
data class VideoStat(
    val view: String,
    val danmaku: String,
    val reply: String,
    val like: String,
    val coin: String,
    val fav: String,
    val share: String
)

@Immutable
data class VideoStaff(
    val role: String,
    val name: String,
    val mid: Long,
    val face: String?,
    val isFollowing: Boolean,
    val isFollowedBy: Boolean = false
)

@Immutable
data class VideoSeason(
    val title: String,
    val subTitle: String?,
    val sections: List<VideoSeasonSection>,
    val id: Long = 0L
) {
    private val ugcAids = HashSet<Long>()
    private val rowsByCid = HashMap<Long, Int>()
    val episodeCount: Int

    init {
        var count = 0
        sections.forEachIndexed { section, group ->
            for (episode in group.eps) {
                val target = episode.target
                if (target is VideoTarget.Ugc && target.aid > 0L) ugcAids.add(target.aid)
                // The sheet has a title and one header per section.
                count++
                if (episode.cid > 0L) rowsByCid.putIfAbsent(episode.cid, count + section + 1)
            }
        }
        episodeCount = count
    }

    fun containsEntry(target: VideoTarget): Boolean {
        if (target is VideoTarget.Ugc && target.aid > 0L) {
            if (target.aid in ugcAids) return true
            if (target.bvid.isNullOrBlank()) return false
        }
        return sections.any { section ->
            section.eps.any { episode -> episode.target.isSameEntry(target) }
        }
    }

    fun sheetItemIndex(ids: ResolvedVideoIds): Int? {
        if (ids.epId <= 0L) return rowsByCid[ids.cid]
        // Only episode-based playback needs the mixed EP/CID selection rule.
        var first = 2
        for (section in sections) {
            val match = section.eps.indexOfFirst { it.isCurrent(ids) }
            if (match >= 0) return first + match
            first += section.eps.size + 1
        }
        return null
    }

    fun episodeNumber(cid: Long): Int? {
        val row = rowsByCid[cid] ?: return null
        var end = 1
        sections.forEachIndexed { i, section ->
            end += section.eps.size + 1
            if (row < end) return row - i - 1
        }
        return null
    }
}

@Immutable
data class VideoSeasonSection(
    val title: String,
    val eps: List<VideoSeasonEpisode>
)

@Immutable
data class VideoSeasonEpisode(
    val target: VideoTarget,
    val cid: Long,
    val title: String,
    val subTitle: String?,
    val cover: String?,
    val publishTimeText: String? = null,
    val durationText: String? = null,
    val viewText: String? = null,
    val danmakuText: String? = null,
    val pubTs: Long? = null
) {
    private val episodeId: Long
        get() = when (val target = target) {
            is VideoTarget.Pgc -> target.epId
            is VideoTarget.Pugv -> target.epId
            is VideoTarget.Ugc -> 0L
        }

    fun isCurrent(ids: ResolvedVideoIds): Boolean {
        val epId = episodeId
        return if (epId > 0L && ids.epId > 0L) epId == ids.epId else cid > 0L && cid == ids.cid
    }
}

@Immutable
data class VideoPagePart(
    val cid: Long,
    val part: String,
    val durationSec: Long,
    val cover: String? = null
)

@Immutable
data class VideoRelate(
    val target: VideoTarget.Ugc,
    val title: String,
    val cover: String,
    val author: String?,
    val durationText: String?,
    val viewText: String?,
    val danmakuText: String?,
    val reason: String?
)
