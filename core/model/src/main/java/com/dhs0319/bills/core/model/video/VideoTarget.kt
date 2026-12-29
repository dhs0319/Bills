package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable
import java.net.URI
import java.net.URLDecoder

sealed interface VideoTarget {
    val src: VideoSrc
    val resumePosition: VideoResumePosition?

    @Immutable
    data class Ugc(
        val aid: Long,
        val cid: Long,
        val bvid: String? = null,
        override val src: VideoSrc = VideoTargetTool.feed(),
        override val resumePosition: VideoResumePosition? = null
    ) : VideoTarget

    @Immutable
    data class Pgc(
        val aid: Long = 0L,
        val cid: Long = 0L,
        val epId: Long = 0L,
        val seasonId: Long? = null,
        val subType: Int? = null,
        override val src: VideoSrc = VideoTargetTool.feed(),
        override val resumePosition: VideoResumePosition? = null
    ) : VideoTarget

    @Immutable
    data class Pugv(
        val aid: Long = 0L,
        val epId: Long = 0L,
        val seasonId: Long? = null,
        override val src: VideoSrc = VideoTargetTool.feed(),
        override val resumePosition: VideoResumePosition? = null
    ) : VideoTarget
}

@Immutable
data class VideoResumePosition(
    val positionMs: Long,
    val updatedAtSec: Long
)

fun VideoTarget.previewDetail(season: VideoSeason? = null): VideoDetail? {
    val title = src.titleHint?.takeIf(String::isNotBlank)
    val ownerName = src.ownerNameHint?.takeIf(String::isNotBlank)
    val cover = src.coverHint?.takeIf(String::isNotBlank)
    if (title == null && ownerName == null && cover == null && season == null) return null
    return VideoDetail(
        title = title ?: "视频详情",
        cover = cover,
        coverFromHint = cover != null,
        owner = ownerName?.let { name ->
            VideoOwner(
                mid = src.ownerMidHint ?: 0L,
                name = name,
                fansText = null,
                arcCountText = null,
                face = src.ownerFaceHint?.takeIf(String::isNotBlank)
            )
        },
        season = season
    )
}

fun VideoTarget.isSameEntry(other: VideoTarget?): Boolean {
    other ?: return false
    return when (this) {
        is VideoTarget.Ugc -> other is VideoTarget.Ugc && when {
            aid > 0L && other.aid > 0L -> aid == other.aid
            !bvid.isNullOrBlank() && !other.bvid.isNullOrBlank() -> bvid == other.bvid
            else -> false
        }
        is VideoTarget.Pgc -> other is VideoTarget.Pgc &&
            (
                epId > 0L && other.epId > 0L && epId == other.epId ||
                    aid > 0L && other.aid > 0L && aid == other.aid ||
                    seasonId != null && seasonId == other.seasonId
                )
        is VideoTarget.Pugv -> other is VideoTarget.Pugv &&
            (
                epId > 0L && other.epId > 0L && epId == other.epId ||
                    aid > 0L && other.aid > 0L && aid == other.aid ||
                    seasonId != null && seasonId == other.seasonId
                )
    }
}

fun VideoTarget.toPlayableParams(): PlayableParams {
    val ids = when (this) {
        is VideoTarget.Ugc -> VideoRequestIds(
            aid = aid,
            cid = cid,
            bvid = bvid
        )

        is VideoTarget.Pgc -> VideoRequestIds(
            aid = aid,
            cid = cid,
            epId = epId,
            seasonId = seasonId ?: 0L
        )

        is VideoTarget.Pugv -> VideoRequestIds(
            aid = aid,
            epId = epId,
            seasonId = seasonId ?: 0L
        )
    }
    val biz = when (this) {
        is VideoTarget.Ugc -> PlayBizInfo(biz = PlayBiz.UGC)
        is VideoTarget.Pgc -> PlayBizInfo(
            biz = PlayBiz.PGC,
            subType = subType,
            seasonId = seasonId?.takeIf { it > 0L },
            epId = epId.takeIf { it > 0L }
        )

        is VideoTarget.Pugv -> PlayBizInfo(
            biz = PlayBiz.PUGV,
            seasonId = seasonId?.takeIf { it > 0L },
            epId = epId.takeIf { it > 0L }
        )
    }
    return when (this) {
        is VideoTarget.Ugc,
        is VideoTarget.Pgc,
        is VideoTarget.Pugv -> PlayableParams(
            ids = ids,
            src = src,
            biz = biz,
            resumePosition = resumePosition
        )
    }
}

@Immutable
data class VideoSrc(
    val from: String = VideoTargetTool.FROM_FEED,
    val fromSpmid: String = VideoTargetTool.FROM_SPMID_FEED,
    val trackId: String? = null,
    val reportFlowData: String? = null,
    val titleHint: String? = null,
    val ownerNameHint: String? = null,
    val ownerMidHint: Long? = null,
    val coverHint: String? = null,
    val ownerFaceHint: String? = null
)

object VideoTargetTool {
    const val SPMID = "united.player-video-detail.0.0"
    const val FROM_FEED = "7"
    const val FROM_HISTORY = "64"
    const val FROM_SPACE = "66"
    const val FROM_SEARCH = "3"
    const val FROM_RELATE = "2"
    const val FROM_DYNAMIC = "6"
    const val FROM_DEFAULT = "6" //60
    const val FROM_SPMID_FEED = "tm.recommend.0.0"
    const val FROM_SPMID_HISTORY = "main.my-history.0.0"
    const val FROM_SPMID_WATCH_LATER = "main.later-watch.0.0"
    const val FROM_SPMID_FAVORITE = "main.my-fav.0.0"
    const val FROM_SPMID_SPACE = "main.space-contribution.0.0"
    const val FROM_SPMID_SEARCH = "search.search-result.0.0"
    const val FROM_SPMID_DYNAMIC = "dt.dt.video.0"
    const val FROM_SPMID_DEFAULT = "default-value"
    private const val RELATE_SPMID_PRE = "united.player-video-detail.relatedvideo"

    fun feed(
        trackId: String? = null,
        reportFlowData: String? = null,
        titleHint: String? = null,
        ownerNameHint: String? = null,
        ownerMidHint: Long? = null,
        coverHint: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_FEED,
            fromSpmid = FROM_SPMID_FEED,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull(),
            titleHint = titleHint.blankToNull(),
            ownerNameHint = ownerNameHint.blankToNull(),
            ownerMidHint = ownerMidHint?.takeIf { it > 0L },
            coverHint = coverHint.blankToNull()
        )
    }

    fun default(
        trackId: String? = null,
        reportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_DEFAULT,
            fromSpmid = FROM_SPMID_DEFAULT,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun dynamic(
        trackId: String? = null,
        reportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_DYNAMIC,
            fromSpmid = FROM_SPMID_DYNAMIC,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun history(
        trackId: String? = null,
        reportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_HISTORY,
            fromSpmid = FROM_SPMID_HISTORY,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun watchLater(
        trackId: String? = null,
        reportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_HISTORY,
            fromSpmid = FROM_SPMID_WATCH_LATER,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun favorite(
        trackId: String? = null,
        reportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_DYNAMIC,
            fromSpmid = FROM_SPMID_FAVORITE,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun space(
        trackId: String? = null,
        reportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_SPACE,
            fromSpmid = FROM_SPMID_SPACE,
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun search(
        link: ParsedUri,
        fallbackTrackId: String? = null,
        fallbackReportFlowData: String? = null
    ): VideoSrc {
        return VideoSrc(
            from = FROM_SEARCH,
            fromSpmid = FROM_SPMID_SEARCH,
            trackId = link.arg("trackid")
                ?: link.arg("track_id")
                ?: fallbackTrackId.blankToNull(),
            reportFlowData = link.arg("report_flow_data")
                ?: fallbackReportFlowData.blankToNull()
        )
    }

    fun relate(
        trackId: String? = null,
        reportFlowData: String? = null,
        fromSpmidSuffix: String? = null
    ): VideoSrc {
        val suffix = fromSpmidSuffix.blankToNull() ?: "0"
        return VideoSrc(
            from = FROM_RELATE,
            fromSpmid = "$RELATE_SPMID_PRE.$suffix",
            trackId = trackId.blankToNull(),
            reportFlowData = reportFlowData.blankToNull()
        )
    }

    fun aid(uri: String): Long? = ParsedUri(uri).aid()
    fun bvid(uri: String): String? = ParsedUri(uri).bvid()
    fun cid(uri: String): Long? = ParsedUri(uri).cid()
    fun arg(uri: String, key: String): String? = ParsedUri(uri).arg(key)

    // 同一张卡片的多个回退字段共用解析结果，不在列表中保留原始链接。
    class ParsedUri(uri: String) {
        val parsed = if (uri.isBlank()) null else runCatching { URI(uri) }.getOrNull()

        internal val path = parsed?.path.orEmpty().trimEnd('/')
        internal val native = parsed?.scheme == "bilibili"
        internal val web = parsed?.scheme == "https" || parsed?.scheme == "http"
        internal val host = parsed?.host

        internal val site = web && (host == "bilibili.com" || host?.endsWith(".bilibili.com") == true)
        internal val video = (native && host == "video") || (site && path.startsWith("/video/"))

        // 评论线程、直播间等链接末尾的数字不是稿件 ID。
        fun aid(): Long? {
            val segment = when {
                video -> path.removePrefix(if (native) "/" else "/video/")
                parsed?.scheme == null && host == null -> path.removePrefix("/video/")
                else -> return null
            }
            return segment.removePrefix("av").positiveId()
        }

        fun dynamicId(): Long? = when {
            native && host == "following" && path.startsWith("/detail/") -> path.removePrefix("/detail/")
            native && (host == "opus" || host == "dynamic") -> path.removePrefix("/").removePrefix("detail/")
            web && host == "t.bilibili.com" -> path.removePrefix("/")
            web && host in CONTENT_HOSTS && path.startsWith("/opus/") -> path.removePrefix("/opus/")
            else -> null
        }?.positiveId()

        fun articleId(): Long? = when {
            native && host == "article" -> path.removePrefix("/")
            web && host in CONTENT_HOSTS && path.startsWith("/read/cv") -> path.removePrefix("/read/cv")
            else -> null
        }?.positiveId()

        private fun String.positiveId() = toLongOrNull()?.takeIf { it > 0L }

        fun bvid(): String? = BV_REGEX.find(path)?.value ?: arg("bvid") ?: arg("BVID")

        fun cid(): Long? = arg("cid")?.positiveId()

        fun epId(): Long? {
            val last = path.substringAfterLast('/')
            return if (last.startsWith("ep")) last.substring(2).positiveId() else arg("ep_id")?.positiveId()
        }

        fun arg(key: String): String? {
            val raw = parsed?.rawQuery ?: return null
            var start = 0
            while (start < raw.length) {
                val end = raw.indexOf('&', start).let { if (it < 0) raw.length else it }
                var split = start
                var encoded = false
                while (split < end && raw[split] != '=') {
                    if (raw[split] == '%' || raw[split] == '+') encoded = true
                    split++
                }
                // 只解码命中的值，保留同名参数首个值优先的语义。
                val matches = if (encoded) URLDecoder.decode(raw.substring(start, split), UTF_8) == key
                    else split - start == key.length && raw.regionMatches(start, key, 0, key.length)
                if (matches && split > start) {
                    if (split == end) return null
                    return URLDecoder.decode(raw.substring(split + 1, end), UTF_8).blankToNull()
                }
                start = end + 1
            }
            return null
        }
    }

    private fun String?.blankToNull(): String? {
        return this?.takeIf { it.isNotBlank() }
    }

    private const val UTF_8 = "UTF-8"
    private val CONTENT_HOSTS = setOf("bilibili.com", "www.bilibili.com", "m.bilibili.com")
    private val BV_REGEX = Regex("BV[0-9A-Za-z]+")
}
