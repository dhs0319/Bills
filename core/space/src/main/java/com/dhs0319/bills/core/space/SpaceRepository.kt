package com.dhs0319.bills.core.space

import com.bapis.bilibili.relation.interfaces.Act
import com.bapis.bilibili.relation.interfaces.FollowingReq
import com.bapis.bilibili.relation.interfaces.ModifyRelationReply
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.RelationUser
import com.dhs0319.bills.core.model.SpaceArchivePage
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceHome
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceOpusPage
import com.dhs0319.bills.core.model.SpaceOrderOption
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceVerification
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.infra.crypto.BiliSessionId
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.BiliRestProfile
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
    private val grpcClient: BiliGrpcClient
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
    }

    suspend fun modifyRelation(fid: Long, isFollow: Boolean) {
        modifyRelationAct(fid, if (isFollow) Act.ACT_ADD_FOLLOWING else Act.ACT_DEL_FOLLOWING)
    }

    suspend fun modifyBlacklist(fid: Long, isBlack: Boolean) {
        modifyRelationAct(fid, if (isBlack) Act.ACT_ADD_BLACK else Act.ACT_DEL_BLACK)
    }

    suspend fun fetchHome(route: SpaceRoute): SpaceHome = withContext(Dispatchers.Default) {
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$SPACE_HOME_ENDPOINT",
            params = buildHomeParams(route),
            cancelWithCaller = true,
            profile = BiliRestProfile.APP
        )
        parseHome(route, json)
    }

    suspend fun fetchArchive(
        mid: Long,
        order: String,
        cursorAid: Long? = null,
        fromViewAid: Long? = null
    ): SpaceArchivePage = withContext(Dispatchers.Default) {
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$SPACE_ARCHIVE_CURSOR_ENDPOINT",
            params = buildArchiveParams(mid, order, cursorAid, fromViewAid),
            cancelWithCaller = true,
            profile = BiliRestProfile.APP
        )
        parseArchivePage(json)
    }

    private suspend fun submissionData(path: String, params: Map<String, String>) =
        restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}/x/$path", params = params, cancelWithCaller = true
        ).getJSONObject("data")

    suspend fun fetchCollections(mid: Long, page: Int): SpaceListPage<SpaceCategory.Collection> =
        withContext(Dispatchers.Default) {
            val data = submissionData("polymer/web-space/seasons_series_list", mapOf(
                "mid" to mid.toString(), "page_num" to page.toString(), "page_size" to PAGE_SIZE.toString()
            ))
            parseCollections(data.getJSONObject("items_lists"))
        }

    suspend fun fetchCollectionVideos(
        mid: Long, collection: SpaceCategory.Collection, page: Int
    ): SpaceListPage<SpaceVideo> = withContext(Dispatchers.Default) {
        val data = when (collection.kind) {
            SpaceCategory.Collection.Kind.SEASON -> submissionData("polymer/web-space/seasons_archives_list", mapOf(
                "mid" to mid.toString(), "season_id" to collection.id.toString(),
                "page_num" to page.toString(), "page_size" to PAGE_SIZE.toString()
            ))
            SpaceCategory.Collection.Kind.SERIES -> submissionData("series/archives", mapOf(
                "mid" to mid.toString(), "series_id" to collection.id.toString(),
                "pn" to page.toString(), "ps" to PAGE_SIZE.toString(), "sort" to SORT_DESC
            ))
        }
        parseCollectionVideos(data)
    }

    suspend fun fetchOpuses(mid: Long, offset: String): SpaceOpusPage = withContext(Dispatchers.Default) {
        val data = submissionData("polymer/web-dynamic/v1/opus/feed/space", mapOf(
            "host_mid" to mid.toString(), "offset" to offset
        ))
        parseOpuses(data, offset)
    }

    private fun buildHomeParams(route: SpaceRoute): Map<String, String> {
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

    private fun buildArchiveParams(
        mid: Long,
        order: String,
        cursorAid: Long?,
        fromViewAid: Long?
    ): Map<String, String> {
        return buildCommonParams(fromViewAid) + buildMap {
            put("vmid", mid.toString())
            put("ps", PAGE_SIZE.toString())
            put("order", order.ifBlank { DEFAULT_ORDER })
            put("sort", SORT_DESC)
            put("include_cursor", FALSE)
            cursorAid?.takeIf { it > 0L }?.let { put("aid", it.toString()) }
        }
    }

    private fun buildCommonParams(fromViewAid: Long?): Map<String, String> {
        val ts = System.currentTimeMillis() / 1000L
        return restParamBuilder.app(BiliRestProfile.APP, ts, authStore.accessToken) + buildMap {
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
            hasMore = total > videos.size
        )
    }

    private fun parseArchivePage(json: JSONObject): SpaceArchivePage {
        val data = json.optJSONObject("data")
            ?: throw IllegalStateException("个人空间投稿列表缺少 data")
        return SpaceArchivePage(
            videos = parseSpaceVideos(data.optJSONArray("item")),
            orders = parseOrders(data.optJSONArray("order")),
            hasMore = data.optBoolean("has_next")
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
            seasonCount = season?.optInt("count") ?: 0,
            seriesCount = series?.optInt("count") ?: 0,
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
        val params = restParamBuilder.app(BiliRestProfile.APP, ts, authStore.accessToken) + buildMap {
            put("vmid", vmid.toString())
            put("pn", page.toString())
            put("ps", PAGE_SIZE.toString())
            put("scene", "1")
        }
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$endpoint",
            params = params,
            profile = BiliRestProfile.APP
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
        const val SPACE_ARCHIVE_CURSOR_ENDPOINT = "/x/v2/space/archive/cursor"
        const val FOLLOWINGS_ENDPOINT = "/x/relation/followings"
        const val FANS_ENDPOINT = "/x/relation/fans"
        const val MODIFY_RELATION_ENDPOINT = "bilibili.relation.interface.v1.RelationInterface/ModifyRelation"
        const val PAGE_SIZE = 20
        const val DEFAULT_ORDER = "pubdate"
        const val SORT_DESC = "desc"
        const val FALSE = "false"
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
