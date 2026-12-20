package com.dhs0319.bills.core.video

import android.util.LruCache
import com.bapis.bilibili.app.archive.middleware.v1.PlayerArgs
import com.bapis.bilibili.app.archive.middleware.v1.QnPolicy
import com.bapis.bilibili.app.viewunite.common.Module
import com.bapis.bilibili.app.viewunite.common.RelateCard
import com.bapis.bilibili.app.viewunite.common.ViewEpisode
import com.bapis.bilibili.app.viewunite.common.Stat
import com.bapis.bilibili.app.viewunite.common.UgcSeasons
import com.bapis.bilibili.app.viewunite.pgcanymodel.ViewPgcAny
import com.bapis.bilibili.app.viewunite.pugvanymodel.VideoEpisode
import com.bapis.bilibili.app.viewunite.pugvanymodel.ViewPugvAny
import com.bapis.bilibili.app.viewunite.ugcanymodel.ViewUgcAny
import com.bapis.bilibili.app.viewunite.v1.Relate
import com.bapis.bilibili.app.viewunite.v1.TabType
import com.bapis.bilibili.app.viewunite.v1.ViewReply
import com.bapis.bilibili.app.viewunite.v1.ViewReq
import com.bapis.bilibili.pagination.Pagination
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoDetailResult
import com.dhs0319.bills.core.model.VideoOwner
import com.dhs0319.bills.core.model.VideoPagePart
import com.dhs0319.bills.core.model.VideoRelate
import com.dhs0319.bills.core.model.VideoRequestIds
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.VideoSeason
import com.dhs0319.bills.core.model.VideoSeasonEpisode
import com.dhs0319.bills.core.model.VideoSeasonSection
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoStaff
import com.dhs0319.bills.core.model.VideoStat
import com.dhs0319.bills.infra.crypto.BiliSessionId
import com.dhs0319.bills.infra.crypto.DeviceIdentity
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import com.dhs0319.bills.core.model.toUgcTarget
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

@Singleton
class VideoDetailRepository @Inject constructor(
    private val grpcClient: BiliGrpcClient,
    private val deviceIdentity: DeviceIdentity,
    val web: WebVideoDetails
) {
    private val seasonPublishTimes = LruCache<Long, Map<Long, Long>>(8)
    private val webVideoMetadata = LruCache<Long, WebVideoMetadata>(8)
    private val webMetadataScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val webMetadataLock = Any()
    private val pendingWebMetadata = mutableMapOf<Long, Deferred<WebVideoMetadata>>()
    private val pendingSeasonAids = mutableMapOf<Long, Long>()
    @Volatile
    private var cachedUgcSeason: CachedUgcSeason? = null

    // The gRPC season list only includes a shortened date. Load exact timestamps once per season.
    suspend fun fetchSeasonPublishTimes(aid: Long, seasonId: Long): Map<Long, Long> {
        if (aid <= 0L || seasonId <= 0L) return emptyMap()
        seasonPublishTimes.get(seasonId)?.let { return it }
        val (requestAid, request) = synchronized(webMetadataLock) {
            seasonPublishTimes.get(seasonId)?.let { return it }
            val sharedAid = pendingSeasonAids[seasonId] ?: aid
            if (sharedAid == aid) {
                webVideoMetadata.get(aid)?.let { return it.publishTimesFor(seasonId) }
            }
            pendingSeasonAids[seasonId] = sharedAid
            sharedAid to startWebMetadataRequest(sharedAid)
        }
        if (requestAid == aid) return request.await().publishTimesFor(seasonId)

        val timestamps = try {
            request.await().publishTimesFor(seasonId)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            emptyMap()
        }
        return timestamps.ifEmpty {
            loadWebVideoMetadata(aid, seasonId).publishTimesFor(seasonId)
        }
    }

    suspend fun fetchPageCovers(aid: Long): Map<Long, String> {
        if (aid <= 0L) return emptyMap()
        return loadWebVideoMetadata(aid).pageCovers
    }

    private suspend fun loadWebVideoMetadata(aid: Long, seasonId: Long? = null): WebVideoMetadata {
        webVideoMetadata.get(aid)?.let { return it }
        val request = synchronized(webMetadataLock) {
            webVideoMetadata.get(aid)?.let { return it }
            if (seasonId != null && seasonId !in pendingSeasonAids) {
                pendingSeasonAids[seasonId] = aid
            }
            startWebMetadataRequest(aid)
        }
        return request.await()
    }

    // The caller holds webMetadataLock. The repository owns the request so callers can change
    // episodes without interrupting a load shared with the next episode.
    private fun startWebMetadataRequest(aid: Long): Deferred<WebVideoMetadata> {
        val request = pendingWebMetadata.getOrPut(aid) {
            webMetadataScope.async(start = CoroutineStart.LAZY) {
                try {
                    fetchWebVideoMetadata(aid)
                } finally {
                    synchronized(webMetadataLock) {
                        pendingWebMetadata.remove(aid)
                        pendingSeasonAids.values.removeAll { it == aid }
                    }
                }
            }
        }
        request.start()
        return request
    }

    private suspend fun fetchWebVideoMetadata(aid: Long): WebVideoMetadata {
        val data = web.view(mapOf("aid" to aid.toString()))
        val metadata = withContext(Dispatchers.Default) {
            val season = data.optJSONObject("ugc_season")
            val seasonId = season?.optLong("id") ?: 0L
            val sections = season?.optJSONArray("sections")
            // Different videos in one season share a single timestamp map.
            val timestamps = seasonPublishTimes.get(seasonId) ?: buildMap<Long, Long> {
                if (sections != null) {
                    for (sectionIndex in 0 until sections.length()) {
                        val episodes = sections.optJSONObject(sectionIndex)?.optJSONArray("episodes") ?: continue
                        for (episodeIndex in 0 until episodes.length()) {
                            val episode = episodes.optJSONObject(episodeIndex) ?: continue
                            val cid = episode.optLong("cid").takeIf { it > 0L } ?: continue
                            val pubTs = episode.optJSONObject("arc")?.optLong("pubdate")
                                ?.takeIf { it > 0L }
                                ?: episode.optLong("pubdate").takeIf { it > 0L }
                                ?: continue
                            put(cid, pubTs)
                        }
                    }
                }
            }
            val pages = data.optJSONArray("pages")
            val pageCovers = buildMap<Long, String> {
                if (pages != null) {
                    for (pageIndex in 0 until pages.length()) {
                        val page = pages.optJSONObject(pageIndex) ?: continue
                        val cid = page.optLong("cid").takeIf { it > 0L } ?: continue
                        val cover = page.optString("first_frame").takeIf {
                            it.startsWith("https://") || it.startsWith("http://")
                        } ?: continue
                        put(cid, cover.httpsImageUrl())
                    }
                }
            }
            WebVideoMetadata(
                seasonId = seasonId,
                seasonPublishTimes = timestamps,
                pageCovers = pageCovers
            )
        }
        return synchronized(webMetadataLock) {
            val existingTimes = seasonPublishTimes.get(metadata.seasonId)
            val result = if (existingTimes != null) {
                metadata.copy(seasonPublishTimes = existingTimes)
            } else {
                if (metadata.seasonId > 0L && metadata.seasonPublishTimes.isNotEmpty()) {
                    seasonPublishTimes.put(metadata.seasonId, metadata.seasonPublishTimes)
                }
                metadata
            }
            webVideoMetadata.put(aid, result)
            result
        }
    }

    suspend fun fetchPlaybackDetail(
        ids: VideoRequestIds,
        src: VideoSrc,
        biz: PlayBiz,
        onPreview: (VideoDetailResult) -> Unit
    ): VideoDetailResult {
        var publication: WebPublication? = null
        if (biz == PlayBiz.UGC) {
            optional { web.fetch(ids, onPreview) { publication = it } }?.let { return it }
        }
        return fetchGrpcDetail(ids, src, cancelWithCaller = true, publication = publication)
    }

    suspend fun fetchVideoDetail(
        ids: VideoRequestIds,
        src: VideoSrc,
        cancelWithCaller: Boolean = false
    ): VideoDetailResult = fetchGrpcDetail(ids, src, cancelWithCaller, publication = null)

    private suspend fun fetchGrpcDetail(
        ids: VideoRequestIds,
        src: VideoSrc,
        cancelWithCaller: Boolean,
        publication: WebPublication?
    ): VideoDetailResult {
        val reply = withContext(Dispatchers.IO) {
            grpcClient.call(
                endpoint = ENDPOINT,
                requestBytes = buildRequest(ids, src).toByteArray(),
                parser = ViewReply.parser(),
                cancelWithCaller = cancelWithCaller
            )
        }
        return withContext(Dispatchers.Default) {
            mapReply(ids, reply, publication)
        }
    }

    private fun buildRequest(
        ids: VideoRequestIds,
        src: VideoSrc
    ): ViewReq {
        val playerArgs = PlayerArgs.newBuilder()
            .setQn(DEFAULT_QN)
            .setFnver(DEFAULT_FNVER)
            .setFnval(DEFAULT_FNVAL)
            .setForceHost(DEFAULT_FORCE_HOST)
            .setVoiceBalance(DEFAULT_VOICE_BALANCE)
            .setQnPolicy(QnPolicy.QN_POLICY_DEFAULT)
            .setClientAttr(DEFAULT_CLIENT_ATTR)
            .putExtraContent("short_edge", SHORT_EDGE)
            .putExtraContent("long_edge", LONG_EDGE)
            .build()

        val builder = ViewReq.newBuilder()
            .setFrom(src.from)
            .setSpmid(VideoTargetTool.SPMID)
            .setFromSpmid(src.fromSpmid)
            .setSessionId(BiliSessionId.view(deviceIdentity.buvid))
            .setPlayerArgs(playerArgs)
            .putAllExtraContent(EXTRA_CONTENT)
            .setRelate(
                Relate.newBuilder()
                    .setPagination(Pagination.newBuilder().build())
                    .build()
            )
            .setFromScene(FROM_SCENE)
        ids.aid.takeIf { it > 0L }?.let(builder::setAid)
        ids.bvid?.takeIf(String::isNotBlank)?.let(builder::setBvid)
        ids.cid.takeIf { it > 0L }?.let { builder.putExtraContent("cid", it.toString()) }
        ids.epId.takeIf { it > 0L }?.let { builder.putExtraContent("ep_id", it.toString()) }
        ids.seasonId.takeIf { it > 0L }?.let { builder.putExtraContent("season_id", it.toString()) }
        if (!src.trackId.isNullOrBlank()) {
            builder.trackId = src.trackId
        }
        return builder.build()
    }

    private fun mapReply(
        requestIds: VideoRequestIds,
        reply: ViewReply,
        publication: WebPublication?
    ): VideoDetailResult {
        val biz = resolveBiz(reply)
        val data = reply.supplement.value
        val pgc = if (biz == PlayBiz.PGC && !data.isEmpty) ViewPgcAny.parseFrom(data) else null
        val selected = when {
            pgc != null -> pgc.selectEpisode(requestIds)
            biz == PlayBiz.PUGV && !data.isEmpty -> ViewPugvAny.parseFrom(data).selectEpisode(requestIds)
            else -> null
        }
        val ids = resolveIds(requestIds, reply, selected)
        val owner = mapOwner(reply) ?: pgc?.resolveOwner(reply, ids)
        var title = reply.arc.title
        var pubTs = publication?.takeIf {
            biz == PlayBiz.PGC && it.aid == ids.aid && it.aid == reply.arc.aid
        }?.timestamp
        var desc = ""
        val tags = mutableListOf<String>()
        val staffs = mutableListOf<VideoStaff>()
        val relates = mutableListOf<VideoRelate>()
        var season: VideoSeason? = null

        reply.tab.tabModuleList
            .firstOrNull { it.tabType == TabType.TAB_INTRODUCTION }
            ?.introduction
            ?.modulesList
            ?.forEach { mod ->
                when (mod.dataCase) {
                    Module.DataCase.HEAD_LINE -> {
                        if (title.isBlank()) {
                            title = mod.headLine.content
                        }
                    }

                    Module.DataCase.UGC_INTRODUCTION -> {
                        val ugc = mod.ugcIntroduction
                        ugc.tagsList.mapNotNullTo(tags) { it.name.takeIf(String::isNotBlank) }
                        if (pubTs == null) pubTs = ugc.pubdate.takeIf { it > 0L }
                        desc = ugc.descList.joinToString("\n") { it.text.trim() }.trim()
                    }

                    Module.DataCase.STAFFS -> {
                        mod.staffs.staffList.mapNotNullTo(staffs) { staff ->
                            val name = staff.name.ifBlank { return@mapNotNullTo null }
                            VideoStaff(
                                role = staff.title.ifBlank { "成员" },
                                name = name,
                                mid = staff.mid,
                                face = staff.face.httpsImageUrl().ifBlank { null },
                                isFollowing = staff.attention > 0
                            )
                        }
                    }

                    Module.DataCase.UGC_SEASON -> {
                        season = mapSeason(mod.ugcSeason, owner)
                    }

                    Module.DataCase.SECTION_DATA -> {
                        if (season == null) {
                            season = mapSectionDataSeason(mod.sectionData)
                        }
                    }

                    Module.DataCase.RELATES -> {
                        mod.relates.cardsList.mapNotNullTo(relates, ::mapRelatedCard)
                    }

                    else -> Unit
                }
            }
        return VideoDetailResult(
            detail = VideoDetail(
                title = title.ifBlank { "视频详情" },
                cover = reply.arc.cover.httpsImageUrl().ifBlank { null },
                owner = owner,
                stat = mapStat(reply.arc.stat),
                pubTs = pubTs,
                tags = tags.distinct(),
                desc = desc,
                staffs = mapTeam(staffs, owner),
                season = season,
                pages = parsePages(reply),
                relates = relates,
                isLiked = reply.reqUser.like > 0,
                isDisliked = reply.reqUser.dislike > 0,
                isFavorited = reply.reqUser.favorite > 0,
                userCoinCount = reply.reqUser.coin.coerceIn(0, 2)
            ),
            ids = ids,
            biz = biz
        )
    }

    private fun mapOwner(reply: ViewReply): VideoOwner? {
        val owner = reply.owner
        val name = owner.title.ifBlank { return null }
        val fansText = owner.fans.ifBlank {
            owner.fansNum.takeIf { it > 0L }?.toString().orEmpty()
        }.ifBlank { null }
        val relation = owner.attentionRelation.number
        val isFollowing = relation == RELATION_FOLLOW_HIM ||
            relation == RELATION_BUDDY ||
            relation == RELATION_SPECIAL ||
            (relation == RELATION_NONE && owner.attention > 0)
        val isFollowedBy = relation == RELATION_FOLLOW_ME || relation == RELATION_BUDDY
        return VideoOwner(
            mid = owner.mid,
            name = name,
            fansText = fansText,
            arcCountText = owner.arcCount.ifBlank { null },
            face = owner.face.httpsImageUrl().ifBlank { null },
            isFollowing = isFollowing,
            isFollowedBy = isFollowedBy
        )
    }

    private fun mapStat(stat: Stat): VideoStat {
        return VideoStat(
            view = stat.vt.text.ifBlank { stat.vt.value.toString() },
            danmaku = stat.danmaku.text.ifBlank { stat.danmaku.value.toString() },
            reply = stat.reply.toString(),
            like = stat.like.toString(),
            coin = stat.coin.toString(),
            fav = stat.fav.toString(),
            share = stat.share.toString()
        )
    }

    private fun mapSeason(season: UgcSeasons, owner: VideoOwner?): VideoSeason? {
        val title = season.title.ifBlank { season.seasonTitle }.ifBlank { return null }
        val subTitle = season.supernatantTitle.ifBlank { season.unionTitle }.ifBlank { null }
        val cached = cachedUgcSeason?.takeIf {
            it.detail.id == season.id && it.detail.title == title && it.detail.subTitle == subTitle
        }
        if (cached != null &&
            cached.owner?.mid == owner?.mid &&
            cached.owner?.name == owner?.name &&
            cached.owner?.face == owner?.face &&
            cached.source.sectionList == season.sectionList
        ) {
            return cached.detail
        }

        val src = VideoTargetTool.relate()
        val sections = season.sectionList.mapNotNull { sec ->
            val eps = sec.episodesList.mapNotNull { ep ->
                val epTitle = ep.title.ifBlank { return@mapNotNull null }
                val cover = ep.cover.httpsImageUrl().ifBlank { null }
                val authorMid = ep.author.mid.takeIf { it > 0L }
                val authorName = ep.author.name.takeIf(String::isNotBlank)
                val sharedOwner = owner?.takeIf {
                    if (authorMid != null) it.mid == authorMid else authorName == null || it.name == authorName
                }
                val ids = ResolvedVideoIds(
                    aid = ep.aid,
                    cid = ep.cid
                )
                VideoSeasonEpisode(
                    target = ids.toUgcTarget(
                        src.copy(
                            titleHint = epTitle,
                            ownerNameHint = sharedOwner?.name ?: authorName,
                            ownerMidHint = authorMid ?: sharedOwner?.mid?.takeIf { it > 0L },
                            coverHint = cover,
                            ownerFaceHint = sharedOwner?.face
                        )
                    ),
                    cid = ids.cid,
                    title = epTitle,
                    subTitle = ep.coverRightText.ifBlank { null },
                    cover = cover,
                    publishTimeText = ep.coverRightText.ifBlank { null },
                    durationText = ep.duration.takeIf { it > 0L }
                        ?.let(::formatVideoSeconds)
                        ?: ep.page.duration.takeIf { it > 0L }?.let(::formatVideoSeconds),
                    viewText = if (ep.hasVt()) ep.vt.text.ifBlank { ep.vt.value.toString() } else null,
                    danmakuText = if (ep.hasDanmaku()) ep.danmaku.text.ifBlank { ep.danmaku.value.toString() } else null
                )
            }
            if (eps.isEmpty()) {
                null
            } else {
                VideoSeasonSection(
                    title = sec.title,
                    eps = eps
                )
            }
        }
        val detail = cached?.detail?.takeIf { it.sections == sections } ?: VideoSeason(
            title = title,
            subTitle = subTitle,
            sections = sections,
            id = season.id
        )
        cachedUgcSeason = CachedUgcSeason(season, owner, detail)
        return detail
    }

    private fun mapSectionDataSeason(section: com.bapis.bilibili.app.viewunite.common.SectionData): VideoSeason? {
        val sectionTitle = section.title.ifBlank { "选集" }
        val src = VideoTargetTool.relate()
        val eps = section.episodesList.mapNotNull { ep ->
            val epId = ep.epId.takeIf { it > 0L } ?: return@mapNotNull null
            val title = ep.showTitle.ifBlank {
                when {
                    ep.title.isNotBlank() && ep.longTitle.isNotBlank() -> "第${ep.title}话 ${ep.longTitle}"
                    ep.title.isNotBlank() -> "第${ep.title}话"
                    ep.longTitle.isNotBlank() -> ep.longTitle
                    else -> return@mapNotNull null
                }
            }
            VideoSeasonEpisode(
                target = VideoTarget.Pgc(
                    aid = ep.aid,
                    cid = ep.cid,
                    epId = epId,
                    src = src.copy(
                        titleHint = title,
                        coverHint = ep.cover.httpsImageUrl().ifBlank { null }
                    )
                ),
                cid = ep.cid,
                title = title,
                subTitle = ep.subtitle.ifBlank { null },
                cover = ep.cover.httpsImageUrl().ifBlank { null },
                publishTimeText = ep.releaseDate.ifBlank { null },
                durationText = ep.duration.takeIf { it > 0 }?.let { formatVideoSeconds(it.toLong() / 1000) },
                viewText = if (ep.statForUnity.hasVt()) {
                    ep.statForUnity.vt.text.ifBlank { ep.statForUnity.vt.value.toString() }
                } else null,
                danmakuText = if (ep.statForUnity.hasDanmaku()) {
                    ep.statForUnity.danmaku.text.ifBlank { ep.statForUnity.danmaku.value.toString() }
                } else null,
                pubTs = ep.pubTime.takeIf { it > 0L }
            )
        }
        if (eps.isEmpty()) return null
        return VideoSeason(
            title = sectionTitle,
            subTitle = section.more.ifBlank { null },
            sections = listOf(
                VideoSeasonSection(
                    title = sectionTitle,
                    eps = eps
                )
            )
        )
    }

    private fun parsePages(reply: ViewReply): List<VideoPagePart> {
        if (!reply.hasSupplement()) return emptyList()
        val supplement = reply.supplement
        if (supplement.typeUrl.isBlank() || supplement.value.isEmpty) return emptyList()
        if (!supplement.typeUrl.endsWith("ViewUgcAny")) return emptyList()
        val ugc = ViewUgcAny.parseFrom(supplement.value)
        return ugc.pagesList.mapNotNull { page ->
            val part = page.part.ifBlank { return@mapNotNull null }
            VideoPagePart(
                cid = page.cid,
                part = part,
                durationSec = page.duration
            )
        }
    }

    private fun mapRelatedCard(card: RelateCard): VideoRelate? {
        if (card.cardCase != RelateCard.CardCase.AV) return null
        val basic = card.basicInfo
        val av = card.av
        val title = basic.title.ifBlank { return null }
        val aid = basic.id.takeIf { it > 0L } ?: VideoTargetTool.aid(basic.uri) ?: return null
        val cid = av.cid.takeIf { it > 0L } ?: VideoTargetTool.cid(basic.uri) ?: return null
        val cover = basic.cover.httpsImageUrl()
        val author = basic.author.title.ifBlank { null }
        val src = VideoTargetTool.relate(
            trackId = basic.trackId,
            reportFlowData = basic.reportFlowData,
            fromSpmidSuffix = basic.fromSpmidSuffix
        ).copy(titleHint = title, ownerNameHint = author, coverHint = cover.ifBlank { null })
        return VideoRelate(
            target = VideoTarget.Ugc(aid, cid, VideoTargetTool.bvid(basic.uri), src),
            title = title,
            cover = cover,
            author = author,
            durationText = av.durationText.ifBlank { av.duration.takeIf { it > 0L }?.let(::formatVideoSeconds) },
            viewText = av.stat.vt.text.ifBlank { av.stat.vt.value.toString() },
            danmakuText = av.stat.danmaku.text.ifBlank { av.stat.danmaku.value.toString() },
            reason = av.rcmdReason.text.takeIf(String::isNotBlank)
        )
    }

    private fun resolveIds(
        requestIds: VideoRequestIds,
        reply: ViewReply,
        selected: ResolvedVideoIds?
    ): ResolvedVideoIds {
        val report = reply.reportMap
        return ResolvedVideoIds(
            aid = requestIds.aid.takeIf { it > 0L }
                ?: selected?.aid?.takeIf { it > 0L }
                ?: report["aid"]?.toLongOrNull()?.takeIf { it > 0L }
                ?: reply.arc.aid,
            cid = requestIds.cid.takeIf { it > 0L }
                ?: selected?.cid?.takeIf { it > 0L }
                ?: report["cid"]?.toLongOrNull()?.takeIf { it > 0L }
                ?: reply.arc.cid,
            epId = requestIds.epId.takeIf { it > 0L }
                ?: selected?.epId?.takeIf { it > 0L }
                ?: (report["epid"]?.toLongOrNull() ?: report["ep_id"]?.toLongOrNull())?.takeIf { it > 0L }
                ?: 0L,
            seasonId = requestIds.seasonId.takeIf { it > 0L }
                ?: selected?.seasonId?.takeIf { it > 0L }
                ?: (report["sid"]?.toLongOrNull() ?: report["season_id"]?.toLongOrNull())?.takeIf { it > 0L }
                ?: 0L,
            bvid = requestIds.bvid?.takeIf(String::isNotBlank)
                ?: selected?.bvid?.takeIf(String::isNotBlank)
                ?: report["bvid"]?.takeIf(String::isNotBlank)
                ?: reply.arc.bvid.takeIf(String::isNotBlank)
        )
    }

    private fun resolveBiz(reply: ViewReply): PlayBiz {
        return when {
            reply.supplement.typeUrl.endsWith("ViewPugvAny") -> PlayBiz.PUGV
            reply.supplement.typeUrl.endsWith("ViewPgcAny") -> PlayBiz.PGC
            else -> PlayBiz.UGC
        }
    }

    private data class WebVideoMetadata(
        val seasonId: Long,
        val seasonPublishTimes: Map<Long, Long>,
        val pageCovers: Map<Long, String>
    ) {
        fun publishTimesFor(seasonId: Long): Map<Long, Long> =
            if (this.seasonId == seasonId) seasonPublishTimes else emptyMap()
    }

    private data class CachedUgcSeason(
        val source: UgcSeasons,
        val owner: VideoOwner?,
        val detail: VideoSeason
    )

    private companion object {
        const val ENDPOINT = "bilibili.app.viewunite.v1.View/View"
        const val FROM_SCENE = "normal"
        const val DEFAULT_QN = 64L
        const val DEFAULT_FNVER = 0L
        const val DEFAULT_FNVAL = 272L
        const val DEFAULT_FORCE_HOST = 0L
        const val DEFAULT_VOICE_BALANCE = 1L
        const val DEFAULT_CLIENT_ATTR = 0L
        const val SHORT_EDGE = "1080"
        const val LONG_EDGE = "1920"
        const val RELATION_NONE = 0
        const val RELATION_FOLLOW_HIM = 2
        const val RELATION_FOLLOW_ME = 3
        const val RELATION_BUDDY = 4
        const val RELATION_SPECIAL = 5
        val EXTRA_CONTENT = mapOf(
            "autoplay" to "0",
            "questionaire_info" to "",
            "nature_ad" to "",
            "is_from_ugc_season" to "false",
            "reply_down_style" to "0"
        )
    }
}

// Keep references to candidates. Only the selected episode needs its share link parsed.
private class EpisodeSelection<T : Any>(private val request: VideoRequestIds) {
    private var byCid: T? = null
    private var byAid: T? = null
    private var byEpisode: T? = null
    val match: T? get() = byEpisode ?: byCid ?: byAid

    fun select(episode: T, epId: Long, cid: Long, aid: Long): Boolean {
        if (request.epId > 0 && request.epId == epId) byEpisode = episode
        if (byCid == null && request.cid > 0 && request.cid == cid) byCid = episode
        if (byAid == null && request.aid > 0 && request.aid == aid) byAid = episode
        return when {
            request.epId > 0 -> byEpisode != null
            request.cid > 0 -> byCid != null
            else -> byAid != null
        }
    }
}

internal fun ViewPgcAny.selectEpisode(request: VideoRequestIds): ResolvedVideoIds? {
    val seasonId = ogvData.seasonId
    val latestId = ogvData.newEp.id.toLong()
    val selection = EpisodeSelection<ViewEpisode>(request)
    var fallback: ViewEpisode? = null
    for (ep in ogvData.reserve.episodesList) {
        if (selection.select(ep, ep.epId, ep.cid, ep.aid)) break
        if (fallback != null) continue
        if (latestId > 0) {
            if (ep.epId == latestId) fallback = ep
        } else if (seasonId > 0 || ep.epId > 0 || ep.cid > 0 || ep.aid > 0 ||
            ep.bvid.isNotBlank() || VideoTargetTool.bvid(ep.shareUrl) != null
        ) fallback = ep
    }
    val ep = selection.match ?: fallback
        ?: return if (latestId > 0) ResolvedVideoIds(epId = latestId, seasonId = seasonId) else null
    return ResolvedVideoIds(
        aid = ep.aid, cid = ep.cid, epId = ep.epId, seasonId = seasonId,
        bvid = ep.bvid.takeIf(String::isNotBlank) ?: VideoTargetTool.bvid(ep.shareUrl)
    )
}

internal fun ViewPugvAny.selectEpisode(request: VideoRequestIds): ResolvedVideoIds? {
    val seasonId = seasonOverview.seasonId
    val selection = EpisodeSelection<VideoEpisode>(request)
    var first: VideoEpisode? = null
    var lastPlayed: VideoEpisode? = null
    sections@ for (section in sectionInfo.sectionsList) for (ep in section.episodesList) {
        if (!ep.hasVideoEpisode()) continue
        val video = ep.videoEpisode
        if (selection.select(video, video.episodeId, video.cid, video.aid)) break@sections
        if (lastPlayed == null && video.history.lastPlay) lastPlayed = video
        if (first == null && (seasonId > 0 || video.episodeId > 0 || video.cid > 0 || video.aid > 0 ||
                VideoTargetTool.bvid(video.shareLink) != null)
        ) first = video
    }
    val video = selection.match ?: lastPlayed ?: first ?: return null
    return ResolvedVideoIds(
        aid = video.aid, cid = video.cid, epId = video.episodeId, seasonId = seasonId,
        bvid = VideoTargetTool.bvid(video.shareLink)
    )
}

internal fun ViewPgcAny.resolveOwner(reply: ViewReply, ids: ResolvedVideoIds): VideoOwner? {
    if (allUpInfoCount == 0) return null
    if (reply.arc.aid > 0 && ids.aid > 0 && reply.arc.aid != ids.aid) return null
    // The season can contain uploads by different accounts. Only use the current video's MID.
    val reported = reply.reportMap["up_mid"]?.toLongOrNull()?.takeIf { it > 0 }
    val mid = if (allUpInfoCount == 1 && reported != null && containsAllUpInfo(reported)) {
        reported
    } else {
        reply.currentEpisodeMid(ids) ?: reported ?: return null
    }
    val up = allUpInfoMap[mid] ?: return null
    if (up.mid > 0 && up.mid != mid) return null
    return VideoOwner(
        mid = mid,
        name = up.name.ifBlank { return null },
        fansText = up.fans.ifBlank { null },
        arcCountText = null,
        face = up.face.httpsImageUrl().ifBlank { null },
        isFollowing = up.attention > 0
    )
}

private fun ViewReply.currentEpisodeMid(ids: ResolvedVideoIds): Long? {
    val intro = tab.tabModuleList.firstOrNull { it.tabType == TabType.TAB_INTRODUCTION } ?: return null
    for (module in intro.introduction.modulesList) {
        if (!module.hasSectionData()) continue
        val ep = module.sectionData.episodesList.firstOrNull {
            when {
                ids.cid > 0 && it.cid > 0 -> it.cid == ids.cid
                ids.aid > 0 && it.aid > 0 -> it.aid == ids.aid
                else -> ids.epId > 0 && it.epId == ids.epId
            }
        } ?: continue
        return ep.upInfo.mid.takeIf { it > 0 } ?: ep.upInfosList.singleOrNull()?.mid?.takeIf { it > 0 }
    }
    return null
}

internal fun mapTeam(staffs: List<VideoStaff>, owner: VideoOwner?): List<VideoStaff> {
    if (staffs.isEmpty()) return emptyList()
    val members = staffs.distinctBy { if (it.mid > 0L) it.mid else it.name to it.role }
    if (owner == null) return members
    val (ownerEntries, collaborators) = members.partition {
        if (it.mid > 0L && owner.mid > 0L) it.mid == owner.mid else it.name == owner.name
    }
    if (collaborators.isEmpty()) return emptyList()

    val ownerEntry = ownerEntries.firstOrNull()
    val uploader = VideoStaff(
        role = "UP主",
        name = owner.name,
        mid = owner.mid.takeIf { it > 0L } ?: ownerEntry?.mid ?: 0L,
        face = owner.face ?: ownerEntry?.face,
        isFollowing = owner.isFollowing,
        isFollowedBy = owner.isFollowedBy
    )
    return listOf(uploader) + collaborators
}
