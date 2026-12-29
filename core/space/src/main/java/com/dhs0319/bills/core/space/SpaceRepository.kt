package com.dhs0319.bills.core.space

import com.bapis.bilibili.app.interfaces.v1.SearchArchiveReply
import com.bapis.bilibili.app.interfaces.v1.SearchArchiveReq
import com.bapis.bilibili.relation.interfaces.Act
import com.bapis.bilibili.relation.interfaces.FollowingReq
import com.bapis.bilibili.relation.interfaces.ModifyRelationReply
import com.dhs0319.bills.core.auth.AccountRelationChanges
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.RelationUser
import com.dhs0319.bills.core.model.SpaceArchivePage
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceCollectionVideoPage
import com.dhs0319.bills.core.model.SpaceHome
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceOpusPage
import com.dhs0319.bills.core.model.SpaceOrderOption
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceVerification
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoQueuePage
import com.dhs0319.bills.infra.crypto.BiliSessionId
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestProfile
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.appProfile
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal fun parseSpaceVerification(card: JSONObject?): SpaceVerification? {
    val verify = card?.optJSONObject("official_verify")
    val official = card?.optJSONObject("Official") ?: card?.optJSONObject("official")
    val type = verify?.takeUnless { it.isNull("type") }?.optInt("type", -1)
        ?: official?.optInt("type", -1) ?: return null
    if (type !in 0..1) return null

    fun JSONObject?.label(key: String) = (this?.opt(key) as? String)?.trim()
        ?.takeUnless { it.isEmpty() || it == "null" }

    val description = verify.label("desc") ?: official.label("title")
        ?: verify.label("title") ?: official.label("desc") ?: return null
    return SpaceVerification(description, organization = type == 1)
}

@Singleton
class SpaceRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authStore: AuthStore,
    private val grpcClient: BiliGrpcClient,
    private val relationChanges: AccountRelationChanges
) {

    // 空间页专用的关系操作与空间数据请求放在同一职责模块，避免为薄封装增加独立模块。
    private suspend fun modifyRelationAct(fid: Long, act: Act) {
        val req = FollowingReq.newBuilder()
            .setFid(fid)
            .setAct(act)
            .setSource(31)
            .setSpmid("main.space.0.0")
            .setExtendContent("{\"entity\":\"user\",\"entity_id\":\"$fid\"}")
            .setActionId(BiliSessionId.polarisAction())
            .build()
        grpcClient.call(
            endpoint = MODIFY_RELATION_ENDPOINT,
            requestBytes = req.toByteArray(),
            parser = ModifyRelationReply.parser()
        )
        relationChanges.markChanged()
    }

    suspend fun modifyRelation(fid: Long, isFollow: Boolean) {
        modifyRelationAct(fid, if (isFollow) Act.ACT_ADD_FOLLOWING else Act.ACT_DEL_FOLLOWING)
    }

    suspend fun modifyBlacklist(fid: Long, isBlack: Boolean) {
        modifyRelationAct(fid, if (isBlack) Act.ACT_ADD_BLACK else Act.ACT_DEL_BLACK)
    }

    suspend fun fetchHome(route: SpaceRoute): SpaceHome = withContext(Dispatchers.Default) {
        val session = authStore.session
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$SPACE_HOME_ENDPOINT",
            params = session.buildHomeParams(route),
            cancelWithCaller = true,
            profile = session.appProfile
        )
        parseHome(route, json)
    }

    suspend fun searchArchive(mid: Long, keyword: String, page: Int): SpaceListPage<SpaceVideo> =
        withContext(Dispatchers.Default) {
            val request = SearchArchiveReq.newBuilder()
                .setMid(mid).setKeyword(keyword).setPn(page.toLong()).setPs(PAGE_SIZE.toLong())
                .build()
            val reply = grpcClient.call(
                endpoint = "bilibili.app.interface.v1.Space/SearchArchive",
                requestBytes = request.toByteArray(),
                parser = SearchArchiveReply.parser(),
                cancelWithCaller = true
            )
            reply.toSpaceVideos(page, PAGE_SIZE)
        }

    suspend fun fetchArchive(
        mid: Long,
        order: String,
        cursorAid: Long? = null,
        fromViewAid: Long? = null,
        includeCursor: Boolean = false,
        previous: Boolean = false
    ): SpaceArchivePage = withContext(Dispatchers.Default) {
        val session = authStore.session
        val params = session.buildArchiveParams(mid, order, fromViewAid, cursorAid, includeCursor, previous)
        parseArchivePage(session.archiveData(params))
    }

    suspend fun fetchResumeAid(mid: Long, order: String, fromViewAid: Long?): Long? =
        withContext(Dispatchers.Default) {
            val session = authStore.session
            val params = session.buildArchiveParams(mid, order, fromViewAid, pageSize = 1)
            parseResumeAid(session.archiveData(params))
        }

    private suspend fun AuthSession.archiveData(params: Map<String, String>, endpoint: String = SPACE_ARCHIVE_CURSOR_ENDPOINT) =
        restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$endpoint",
            params = params,
            cancelWithCaller = true,
            profile = appProfile
        ).optJSONObject("data") ?: throw IllegalStateException("个人空间投稿列表缺少 data")

    private suspend fun submissionData(
        path: String, params: Map<String, String>, profile: BiliRestProfile = BiliRestProfile.APP
    ) =
        restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}/x/$path", params = params, profile = profile, cancelWithCaller = true
        ).getJSONObject("data")

    suspend fun fetchCollections(mid: Long, page: Int): SpaceListPage<SpaceCategory.Collection> =
        withContext(Dispatchers.Default) {
            val data = submissionData("polymer/web-space/seasons_series_list", mapOf(
                "mid" to mid.toString(), "page_num" to page.toString(), "page_size" to PAGE_SIZE.toString()
            ))
            parseCollections(data.getJSONObject("items_lists"))
        }

    suspend fun fetchCollectionVideos(
        mid: Long, collection: SpaceCategory.Collection, cursor: Long?, ascending: Boolean
    ): SpaceCollectionVideoPage = withContext(Dispatchers.Default) {
        val endpoint = when (collection.kind) {
            SpaceCategory.Collection.Kind.SEASON -> SPACE_SEASON_ENDPOINT
            SpaceCategory.Collection.Kind.SERIES -> SPACE_SERIES_ENDPOINT
        }
        val session = authStore.session
        val params = session.buildCommonParams(fromViewAid = null) +
            collectionVideoParams(mid, collection, cursor, PAGE_SIZE, ascending)
        parseCollectionVideos(session.archiveData(params, endpoint), cursor)
    }

    // Capture only the source identifiers. A playing queue can outlive the space screen.
    fun playlistOrderLoader(
        mid: Long, collection: Boolean
    ): suspend (Boolean, VideoQueuePage) -> VideoQueuePage = { oldestFirst, loaded ->
        if (collection) withContext(Dispatchers.Default) { sortCollectionByTime(loaded, oldestFirst) }
        else fetchTimedPlaylist(mid, oldestFirst)
    }

    private suspend fun fetchTimedPlaylist(
        mid: Long, oldestFirst: Boolean, after: Long? = null
    ): VideoQueuePage = withContext(Dispatchers.Default) {
        val session = authStore.session
        val params = restParamBuilder.app(session.appProfile, System.currentTimeMillis() / 1000L, session.accessToken)
        val data = submissionData(
            "v2/medialist/resource/list", params + playlistParams(mid, oldestFirst, after, PAGE_SIZE), session.appProfile
        )
        parseMediaPage(data, after) { cursor -> fetchTimedPlaylist(mid, oldestFirst, cursor) }
    }

    fun archiveQueuePage(
        videos: List<SpaceVideo>, hasMore: Boolean, mid: Long, order: String, fromViewAid: Long?,
        hasPrevious: Boolean = false
    ): VideoQueuePage {
        if (videos.isEmpty()) return VideoQueuePage(videos)
        // Both cursor directions return videos in the original display order.
        fun loader(cursor: Long, previous: Boolean): suspend () -> VideoQueuePage = {
            val page = fetchArchive(mid, order, cursor, fromViewAid, previous = previous)
            archiveQueuePage(
                page.videos, !previous && page.hasMore, mid, order, fromViewAid,
                hasPrevious = previous && page.hasPrevious
            )
        }
        return VideoQueuePage(
            videos,
            loadPrevious = if (hasPrevious) loader(videos.first().aid, true) else null,
            loadNext = if (hasMore) loader(videos.last().aid, false) else null
        )
    }

    fun collectionQueuePage(
        videos: List<SpaceVideo>, mid: Long, collection: SpaceCategory.Collection, cursor: Long?, ascending: Boolean
    ): VideoQueuePage {
        if (cursor == null || videos.isEmpty()) return VideoQueuePage(videos)
        return VideoQueuePage(videos) {
            val page = fetchCollectionVideos(mid, collection, cursor, ascending)
            collectionQueuePage(page.items, mid, collection, page.next, ascending)
        }
    }

    suspend fun fetchOpuses(mid: Long, offset: String): SpaceOpusPage = withContext(Dispatchers.Default) {
        val data = submissionData("polymer/web-dynamic/v1/opus/feed/space", mapOf(
            "host_mid" to mid.toString(), "offset" to offset
        ))
        parseOpuses(data, offset)
    }

    private fun AuthSession.buildHomeParams(route: SpaceRoute): Map<String, String> {
        val base = buildCommonParams(route.fromViewAid)
        return base + buildMap {
            if (route.mid > 0L) {
                put("vmid", route.mid.toString())
                put("from", route.from.toString())
            } else {
                val name = route.name?.takeIf(String::isNotBlank)
                    ?: throw IllegalArgumentException("space name is required when mid <= 0")
                put("name", name)
            }
        }
    }

    private fun AuthSession.buildArchiveParams(
        mid: Long,
        order: String,
        fromViewAid: Long?,
        cursorAid: Long? = null,
        includeCursor: Boolean = false,
        previous: Boolean = false,
        pageSize: Int = PAGE_SIZE
    ): Map<String, String> {
        return buildCommonParams(fromViewAid) + buildMap {
            put("vmid", mid.toString())
            put("ps", pageSize.toString())
            put("order", order.ifBlank { DEFAULT_ORDER })
            put("sort", if (previous) "asc" else "desc")
            put("include_cursor", includeCursor.toString())
            cursorAid?.takeIf { it > 0L }?.let { put("aid", it.toString()) }
        }
    }

    private fun AuthSession.buildCommonParams(fromViewAid: Long?): Map<String, String> {
        val ts = System.currentTimeMillis() / 1000L
        return restParamBuilder.app(appProfile, ts, accessToken) + buildMap {
            put("client_attr", ZERO)
            put("fnval", FNVAL)
            put("fnver", FNVER)
            put("force_host", ZERO)
            put("fourk", ZERO)
            put("local_time", localTime().toString())
            put("player_extra_content", PLAYER_EXTRA_CONTENT)
            put("player_net", PLAYER_NET)
            put("qn", QN)
            put("qn_policy", QN_POLICY)
            put("voice_balance", VOICE_BALANCE)
            fromViewAid?.takeIf { it > 0L }?.let { put("from_view_aid", it.toString()) }
        }
    }

    private fun parseHome(
        route: SpaceRoute,
        json: JSONObject
    ): SpaceHome {
        val data = json.optJSONObject("data")
            ?: throw IllegalStateException("个人空间首页缺少 data")
        val archive = data.optJSONObject("archive")
        val orders = parseOrders(archive?.optJSONArray("order"))
        val defaultOrder = orders.firstOrNull()?.value ?: DEFAULT_ORDER
        val videos = parseSpaceVideos(archive?.optJSONArray("item"))
        val total = archive?.optInt("count") ?: videos.size
        val images = data.optJSONObject("images")
        fun bannerUrl(key: String) = (images?.opt(key) as? String)
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it != "null" }
            ?.httpsImageUrl()
        return SpaceHome(
            profile = parseProfile(route, data),
            bannerUrl = bannerUrl("imgUrl"),
            nightBannerUrl = bannerUrl("night_imgurl"),
            videos = videos,
            orders = orders,
            defaultOrder = defaultOrder,
            hasMore = total > videos.size,
            collections = parseHomeCollections(data),
            resumeAid = parseResumeAid(archive)
        )
    }

    private fun parseArchivePage(data: JSONObject): SpaceArchivePage {
        return SpaceArchivePage(
            videos = parseSpaceVideos(data.optJSONArray("item")),
            orders = parseOrders(data.optJSONArray("order")),
            hasMore = data.optBoolean("has_next"),
            hasPrevious = data.optBoolean("has_prev"),
            resumeAid = parseResumeAid(data)
        )
    }

    private fun parseProfile(
        route: SpaceRoute,
        data: JSONObject
    ): SpaceProfile {
        val card = data.optJSONObject("card")
        val archive = data.optJSONObject("archive")
        val article = data.optJSONObject("article")
        val season = data.optJSONObject("ugc_season")
        val series = data.optJSONObject("series")
        val vip = card?.optJSONObject("vip")
        val level = card?.optJSONObject("level_info")?.optInt("current_level") ?: 0
        val likeCount = card?.optJSONObject("likes")?.optLong("like_num") ?: 0L
        val name = card?.optString("name")
            ?.takeIf(String::isNotBlank)
            ?: route.name?.takeIf(String::isNotBlank)
            ?: "个人空间"
        return SpaceProfile(
            mid = card.optLongCompat("mid"),
            name = name,
            face = card?.optString("face").orEmpty().httpsImageUrl().ifBlank { null },
            sign = card?.optString("sign").orEmpty(),
            level = level,
            vipLabel = vip?.takeIf { it.optInt("vipStatus") > 0 }
                ?.optJSONObject("label")
                ?.optString("text")
                ?.takeIf(String::isNotBlank),
            fansCount = card?.optLong("fans") ?: 0L,
            followingCount = card?.optLong("attention") ?: 0L,
            likeCount = likeCount,
            videoCount = archive?.optInt("count") ?: 0,
            articleCount = article?.optInt("count") ?: 0,
            seasonCount = season?.optInt("count", season.optJSONArray("item")?.length() ?: 0) ?: 0,
            seriesCount = series?.optInt("count", series.optJSONArray("item")?.length() ?: 0) ?: 0,
            tags = parseTagTitles(card?.optJSONArray("space_tag")),
            relation = data.optInt("relation", -999),
            guestRelation = data.optInt("guest_relation", -999),
            verification = parseSpaceVerification(card)
        )
    }

    private fun parseOrders(arr: JSONArray?): List<SpaceOrderOption> {
        val orders = buildList {
            if (arr == null) return@buildList
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val value = item.optString("value").ifBlank { continue }
                add(
                    SpaceOrderOption(
                        title = item.optString("title").ifBlank { value },
                        value = value
                    )
                )
            }
        }
        return orders.ifEmpty { DEFAULT_ORDERS }
    }

    private fun parseTagTitles(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val title = item.optString("title").ifBlank { continue }
                add(title)
            }
        }.distinct()
    }

    private fun localTime(): Int {
        return TimeZone.getDefault().rawOffset / 3_600_000
    }

    private fun JSONObject?.optLongCompat(key: String): Long {
        this ?: return 0L
        return optLong(key).takeIf { it != 0L }
            ?: optString(key).toLongOrNull()
            ?: 0L
    }

    suspend fun fetchRelationUsers(vmid: Long, page: Int, isFans: Boolean): List<RelationUser> {
        val ts = System.currentTimeMillis() / 1000L
        val endpoint = if (isFans) FANS_ENDPOINT else FOLLOWINGS_ENDPOINT
        val session = authStore.session
        val params = restParamBuilder.app(session.appProfile, ts, session.accessToken) + buildMap {
            put("vmid", vmid.toString())
            put("pn", page.toString())
            put("ps", PAGE_SIZE.toString())
            put("scene", "1")
        }
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$endpoint",
            params = params,
            profile = session.appProfile
        )
        return withContext(Dispatchers.Default) {
            parseRelationUsers(json)
        }
    }

    private fun parseRelationUsers(json: JSONObject): List<RelationUser> {
        val data = json.optJSONObject("data") ?: return emptyList()
        val list = data.optJSONArray("list") ?: return emptyList()
        return buildList {
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                val mid = item.optLongCompat("mid")
                if (mid <= 0L) continue
                val uname = item.optString("uname").orEmpty()
                val face = item.optString("face").orEmpty().httpsImageUrl()
                val sign = item.optString("sign").orEmpty()
                val vipObj = item.optJSONObject("vip")
                val isVip = vipObj?.optInt("vipStatus") ?: 0 > 0
                val vipLabel = vipObj
                    ?.takeIf { isVip }
                    ?.optJSONObject("label")
                    ?.optString("text")
                    ?.takeIf(String::isNotBlank)
                add(
                    RelationUser(
                        mid = mid,
                        uname = uname,
                        face = face,
                        sign = sign,
                        isVip = isVip,
                        vipLabel = vipLabel
                    )
                )
            }
        }
    }
    private companion object {
        const val SPACE_HOME_ENDPOINT = "/x/v2/space"
        const val SPACE_ARCHIVE_CURSOR_ENDPOINT = "$SPACE_HOME_ENDPOINT/archive/cursor"
        const val SPACE_SEASON_ENDPOINT = "$SPACE_HOME_ENDPOINT/season/videos"
        const val SPACE_SERIES_ENDPOINT = "$SPACE_HOME_ENDPOINT/series"
        const val FOLLOWINGS_ENDPOINT = "/x/relation/followings"
        const val FANS_ENDPOINT = "/x/relation/fans"
        const val MODIFY_RELATION_ENDPOINT = "bilibili.relation.interface.v1.RelationInterface/ModifyRelation"
        const val PAGE_SIZE = 20
        const val DEFAULT_ORDER = "pubdate"
        const val ZERO = "0"
        const val FNVAL = "272"
        const val FNVER = "0"
        const val PLAYER_NET = "1"
        const val PLAYER_EXTRA_CONTENT = "{\"short_edge\":\"1080\",\"long_edge\":\"1920\"}"
        const val QN = "80"
        const val QN_POLICY = "0"
        const val VOICE_BALANCE = "1"
        val DEFAULT_ORDERS = listOf(
            SpaceOrderOption(title = "最新发布", value = "pubdate"),
            SpaceOrderOption(title = "最多播放", value = "click")
        )
    }
}
