package com.dhs0319.bills.core.search

import com.bapis.bilibili.polymer.app.search.v1.AvItem
import com.bapis.bilibili.polymer.app.search.v1.Item
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.LiveStatus
import com.dhs0319.bills.core.model.SearchArticle
import com.dhs0319.bills.core.model.SearchAuthor
import com.dhs0319.bills.core.model.SearchCategory
import com.dhs0319.bills.core.model.SearchLive
import com.dhs0319.bills.core.model.SearchResult
import com.dhs0319.bills.core.model.SearchVideo
import com.dhs0319.bills.core.model.SearchVideoPreview
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import java.net.URI

internal val SearchResult.category: SearchCategory
    get() = when (this) {
        is SearchVideo -> SearchCategory.VIDEO
        is SearchAuthor -> SearchCategory.USER
        is SearchLive -> SearchCategory.LIVE
        is SearchArticle -> SearchCategory.ARTICLE
    }

internal fun Item.toSearchResult(pageTrackId: String, includeAuthorVideos: Boolean): SearchResult? = when (cardItemCase) {
    Item.CardItemCase.AV -> av.let {
        video(
            trackId = pageTrackId,
            title = it.title,
            cover = it.cover,
            author = it.author,
            mid = it.mid,
            duration = it.duration,
            viewText = it.viewContent.ifBlank { compactCount(it.play.toLong()) },
            danmaku = it.danmaku,
            publishTime = it.showCardDesc2,
            reason = it.rcmdReason.content,
            cid = it.share.video.cid,
            bvid = it.share.video.bvid
        )
    }
    Item.CardItemCase.DOUBLE_COLUMN -> doubleColumn.let {
        video(
            trackId = pageTrackId,
            title = it.title,
            cover = it.cover,
            author = it.author,
            mid = it.mid,
            duration = it.duration,
            viewText = it.viewContent.ifBlank { compactCount(it.play.toLong()) },
            danmaku = it.danmaku,
            publishTime = it.showCardDesc2,
            cid = it.share.video.cid,
            bvid = it.share.video.bvid
        )
    }
    Item.CardItemCase.UGC_INLINE -> ugcInline.let {
        val inline = it.ugcInline
        video(
            trackId = pageTrackId,
            title = it.title.ifBlank { inline.title },
            cover = it.cover.ifBlank { inline.cover },
            author = it.author,
            mid = it.mid,
            duration = inline.coverRightText,
            viewText = inline.coverLeftText1.ifBlank { compactCount(it.play) },
            danmaku = it.danmaku,
            cid = inline.playerArgs.cid.takeIf { cid -> cid > 0 } ?: inline.share.video.cid,
            bvid = inline.share.video.bvid,
            link = uri.ifBlank { inline.uri },
            aidText = param.ifBlank { inline.playerArgs.aid.takeIf { aid -> aid > 0 }?.toString().orEmpty() }
        )
    }
    Item.CardItemCase.AUTHOR_NEW -> authorNew.let {
        author(it.mid, it.title, it.cover, it.sign, it.fans, it.archives, it.level,
            it.officialVerify.desc, if (includeAuthorVideos) it.avItemsList else emptyList(), pageTrackId)
    }
    Item.CardItemCase.AUTHOR -> author.let {
        author(0L, it.title, it.cover, it.sign, it.fans, it.archives, it.level,
            it.officialVerify.desc, if (includeAuthorVideos) it.avItemsList else emptyList(), pageTrackId)
    }
    Item.CardItemCase.LIVE -> live.let {
        live(
            roomId = it.roomid,
            title = it.title,
            cover = it.cover,
            owner = it.name,
            watched = it.cardLeftText,
            online = it.online,
            area = it.showCardDesc2.trim().removePrefix("·").trimStart(),
            status = LiveStatus.Living,
            link = it.liveLink
        )
    }
    Item.CardItemCase.LIVE_INLINE -> liveInline.let {
        val args = it.liveRoomInline.args
        live(it.roomid, it.title, it.cover, args.upName, it.liveRoomInline.coverLeftText1,
            args.online, args.tname, LiveStatus.Living, it.liveLink)
    }
    Item.CardItemCase.LIVE_ROOM -> liveRoom.let {
        live(it.roomid, it.title, it.cover, it.name, it.watchedShow.textSmall, it.online,
            it.areaV2Name, LiveStatus.from(it.liveStatus), it.uri.ifBlank { it.liveLink })
    }
    Item.CardItemCase.LIVE_MASTER -> liveMaster.let {
        live(it.roomid, it.name.ifBlank { it.title }, it.ucover.ifBlank { it.cover }, it.name,
            it.watchedShow.textSmall, it.online, it.cateName, LiveStatus.from(it.liveStatus),
            it.uri.ifBlank { it.liveLink })
    }
    Item.CardItemCase.ARTICLE, Item.CardItemCase.ARTICLE_NEW -> article()
    else -> null
}

private fun Item.video(
    trackId: String,
    title: String,
    cover: String,
    author: String,
    mid: Long,
    duration: String,
    viewText: String,
    danmaku: Int,
    cid: Long,
    bvid: String,
    publishTime: String = "",
    reason: String = "",
    link: String = uri,
    aidText: String = param
): SearchVideo? {
    val image = cover.httpsImageUrl()
    val target = videoTarget(
        link, aidText, cid, bvid, title, author, mid, image, this.trackid.ifBlank { trackId }
    ) ?: return null
    return SearchVideo(
        aid = target.aid,
        cid = target.cid,
        target = target,
        title = title,
        cover = image,
        author = author,
        duration = duration,
        viewText = viewText,
        danmakuText = compactCount(danmaku.toLong()),
        publishTimeText = publishTime.removePrefix("· ").takeIf(String::isNotBlank),
        reason = reason.takeIf(String::isNotBlank)
    )
}

private fun Item.author(
    mid: Long,
    title: String,
    cover: String,
    sign: String,
    fans: Int,
    archives: Int,
    level: Int,
    verification: String,
    videos: List<AvItem>,
    trackId: String
): SearchAuthor? {
    val id = mid.takeIf { it > 0 } ?: param.positiveId() ?: uri.lastPathId() ?: return null
    val name = title.replace(KEYWORD_TAG, "").takeIf(String::isNotBlank) ?: return null
    return SearchAuthor(
        mid = id,
        name = name,
        avatar = cover.httpsImageUrl().takeIf(String::isNotBlank),
        sign = sign.takeIf(String::isNotBlank),
        fansText = compactCount(fans.toLong()),
        archivesText = compactCount(archives.toLong()),
        level = level,
        verification = verification.takeIf(String::isNotBlank),
        videos = if (videos.isEmpty()) emptyList() else videos.mapNotNull { item ->
            val image = item.cover.httpsImageUrl()
            val target = videoTarget(
                item.uri, item.param, 0, "", item.title, name, id, image, this.trackid.ifBlank { trackId }
            ) ?: return@mapNotNull null
            SearchVideoPreview(
                target = target,
                title = item.title,
                cover = image,
                duration = item.duration,
                viewText = item.viewContent.ifBlank { compactCount(item.play.toLong()) },
                publishTimeText = item.ctimeLabelV2.ifBlank { item.ctimeLabel }
            )
        }.distinctBy { it.target.aid to it.target.cid }
    )
}

private fun videoTarget(
    uri: String,
    param: String,
    cid: Long,
    bvid: String,
    title: String,
    author: String,
    mid: Long,
    cover: String,
    trackId: String
): VideoTarget.Ugc? {
    val aid = param.positiveId() ?: uri.lastPathId("av") ?: return null
    return VideoTarget.Ugc(
        aid = aid,
        cid = VideoTargetTool.cid(uri)?.takeIf { it > 0 } ?: cid,
        bvid = VideoTargetTool.bvid(uri) ?: bvid.takeIf(String::isNotBlank),
        src = VideoTargetTool.search(uri, trackId).copy(
            titleHint = title.replace(KEYWORD_TAG, ""),
            ownerNameHint = author,
            ownerMidHint = mid.takeIf { it > 0 },
            coverHint = cover.takeIf(String::isNotBlank)
        )
    )
}

private fun Item.live(
    roomId: Long,
    title: String,
    cover: String,
    owner: String,
    watched: String,
    online: Int,
    area: String?,
    status: LiveStatus,
    link: String
): SearchLive? {
    val id = roomId.takeIf { it > 0 } ?: uri.lastPathId() ?: link.lastPathId()
        ?: param.positiveId() ?: return null
    return SearchLive(
        route = LiveRoute(
            roomId = id,
            title = title.replace(KEYWORD_TAG, "").ifBlank { owner },
            cover = cover.httpsImageUrl().takeIf(String::isNotBlank),
            ownerName = owner.replace(KEYWORD_TAG, "").takeIf(String::isNotBlank),
            onlineText = watched.ifBlank { if (online > 0) compactCount(online.toLong()) else "" }
                .takeIf(String::isNotBlank)
        ),
        area = area?.takeIf(String::isNotBlank),
        status = status
    )
}

private fun Item.article(): SearchArticle? {
    val data = if (cardItemCase == Item.CardItemCase.ARTICLE_NEW) articleNew else article
    val path = runCatching { URI(uri).path }.getOrNull().orEmpty()
    val isOpus = path.startsWith("/opus/") || uri.startsWith("bilibili://opus/")
    val id = if (isOpus) {
        uri.lastPathId() ?: param.positiveId() ?: data.id.takeIf { it > 0 }
    } else {
        data.id.takeIf { it > 0 } ?: param.removePrefix("cv").positiveId() ?: uri.lastPathId("cv")
    } ?: return null
    return SearchArticle(
        id = id,
        opusType = if (isOpus) 0 else 1,
        title = data.title,
        cover = data.cover.ifBlank { data.imageUrlsList.firstOrNull().orEmpty() }
            .httpsImageUrl().takeIf(String::isNotBlank),
        author = data.author.ifBlank { data.name },
        summary = data.desc,
        viewCount = data.view.takeIf { it > 0 } ?: data.play,
        publishTimeText = data.pubTime
    )
}

private fun String.positiveId() = toLongOrNull()?.takeIf { it > 0 }

private fun String.lastPathId(prefix: String = ""): Long? =
    runCatching { URI(this).path }.getOrNull()
        ?.trimEnd('/')?.substringAfterLast('/')?.removePrefix(prefix)?.positiveId()

private val KEYWORD_TAG = Regex("""</?em(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
