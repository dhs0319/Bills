package com.dhs0319.bills.core.feed

import android.os.SystemClock
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.FeedDislikeContext
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.InterestAge
import com.dhs0319.bills.core.model.InterestChoose
import com.dhs0319.bills.core.model.InterestGender
import com.dhs0319.bills.core.model.InterestItem
import com.dhs0319.bills.core.model.InterestSubItem
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.LiveRouteTool
import com.dhs0319.bills.core.model.ThreePointItem
import com.dhs0319.bills.core.model.ThreePointReason
import com.dhs0319.bills.core.model.ThreePointReasonKind
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.settings.FeedRequestSettings
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.feedProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class FeedInterest(val id: Int, val result: String, val posIds: String)

data class FeedResult(
    val items: List<FeedItem>,
    val toast: String?,
    val interestChoose: InterestChoose?,
    val hasMore: Boolean
)

@Singleton
class FeedRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authStore: AuthStore,
    private val appSettings: AppSettings
) {

    companion object {
        private const val FEED_ENDPOINT = "/x/v2/feed/index"
    }

    private val initial = InitialFeedPrefetch(SystemClock::elapsedRealtime)

    suspend fun prefetchInitialFeed(scope: CoroutineScope) {
        if (initial.started) return
        val settings = appSettings.feedRequestSettings.first()
        val account = authStore.session
        initial.start(scope, account.cacheKey, settings) {
            fetchFeedDirect(0, settings, null, account)
        }
    }

    fun discardInitialPrefetch() = initial.discard()

    suspend fun fetchFeed(page: Int, interest: FeedInterest? = null): FeedResult {
        val settings = appSettings.feedRequestSettings.first()
        val account = authStore.session
        if (page == 0) {
            if (interest == null) {
                initial.claim(account.cacheKey, settings)?.let { return it }
            } else {
                initial.discard()
            }
        }
        return fetchFeedDirect(page, settings, interest, account)
    }

    private suspend fun fetchFeedDirect(
        page: Int,
        settings: FeedRequestSettings,
        interest: FeedInterest?,
        account: AuthSession
    ): FeedResult = withContext(Dispatchers.Default) {
        val start = SystemClock.elapsedRealtime()
        val profile = account.feedProfile
        val params = restParamBuilder.app(profile, System.currentTimeMillis() / 1000, account.accessToken) +
            feedParams(page, settings, interest)
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_APP}$FEED_ENDPOINT",
            params = params,
            profile = profile,
            cancelWithCaller = true
        )
        // 游客翻页也可能返回完整兴趣表，关闭后不要在滚动时反复弹出。
        val result = FeedParser.parseResponse(
            json, showInterests = page == 0 && interest == null && !settings.interestDone
        )
        Logger.d("FeedRepository") {
            val raw = json.optJSONObject("data")?.optJSONArray("items")?.length() ?: 0
            "page=$page raw=$raw filtered=${result.items.size} elapsedMs=${SystemClock.elapsedRealtime() - start}"
        }
        result
    }
}

internal object FeedParser {
    fun parseResponse(json: JSONObject, showInterests: Boolean): FeedResult {
        val data = json.optJSONObject("data") ?: error("推荐数据缺少 data")
        val rawItems = data.optJSONArray("items")
        val items = parseItems(rawItems)
        val toast = data.optJSONObject("toast")?.takeIf { it.optBoolean("has_toast") }
            ?.optString("toast_message")?.takeIf(String::isNotBlank)
        val interestChoose = if (showInterests) data.optJSONObject("interest_choose")?.let(::parseInterestChoose) else null
        return FeedResult(items, toast, interestChoose, (rawItems?.length() ?: 0) > 0)
    }

    private val adCardGotos = setOf(
        "banner",
        "ad_web_s",
        "ad_inline_egg",
        "ad_inline_eggs",
        "ad_web",
        "ad_web_gif"
    )

    private fun parseItems(arr: JSONArray?): List<FeedItem> {
        if (arr == null) return emptyList()
        val result = ArrayList<FeedItem>(arr.length())
        val feedback = PageFeedback()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optString("card_goto") in adCardGotos) continue
            parseFeedItem(obj, feedback)?.let(result::add)
        }
        return result
    }

    private fun parseFeedItem(obj: JSONObject, feedback: PageFeedback): FeedItem? {
        val item = obj.optJSONObject("item")
        val card = item?.optJSONObject("inline_pgc") ?: obj
        fun field(name: String) = card.optJSONObject(name) ?: item?.optJSONObject(name)
            ?: if (card !== obj) obj.optJSONObject(name) else null
        fun text(name: String) = card.optString(name).ifBlank { item?.optString(name).orEmpty() }
            .ifBlank { obj.optString(name) }
        fun label(name: String) = card.optString(name).takeIf(String::isNotEmpty)
            ?: if (card !== obj) obj.optString(name).takeIf(String::isNotEmpty) else null

        val args = field("args")
        val player = field("player_args")
        val uri = text("uri")
        val link = VideoTargetTool.ParsedUri(uri)
        val goto = text("goto")
        val cardGoto = if (goto == "dynamic") goto else text("card_goto")
        val param = text("param")
        val paramId = param.toLongOrNull()?.takeIf { it > 0L }
        val dynamicId = if (cardGoto == "dynamic") paramId ?: link.dynamicId() ?: return null else null
        val title = card.optString("title")
            .ifBlank { item?.optString("title").orEmpty() }
            .ifBlank { item?.optString("subtitle").orEmpty() }
            .ifBlank { obj.optString("title") }
        val cover = card.optString("cover")
            .ifBlank { item?.optString("cover").orEmpty() }
            .ifBlank { item?.optString("large_cover").orEmpty() }
            .ifBlank { obj.optString("cover") }
            .httpsImageUrl()
        val ownerName = field("desc_button")?.optString("text")
            ?.takeIf(String::isNotEmpty)
            ?: args?.optString("up_name")?.takeIf(String::isNotEmpty)
        val isLive = dynamicId == null && isLiveCard(cardGoto, goto, uri, player)
        val isPugv = cardGoto == "ketang" || goto == "ketang"
        val isPgc = cardGoto == "bangumi" || goto == "bangumi" ||
            cardGoto == "ad_ogv" || goto == "ad_ogv"
        val argsAid = args?.optLong("aid")?.takeIf { it > 0L }
        val ownerMid = args?.optLong("up_id")?.takeIf { it > 0L }
        val views = label("cover_left_text_1")
        val target = if (isLive || dynamicId != null) {
            null
        } else {
            val src = VideoTargetTool.feed(
                trackId = label("track_id"),
                reportFlowData = label("report_flow_data") ?: link.arg("report_flow_data"),
                titleHint = title,
                ownerNameHint = ownerName,
                ownerMidHint = ownerMid,
                coverHint = cover
            )
            if (isPugv || isPgc) {
                val season = player?.optLong("season_id")?.takeIf { it > 0L }
                    ?: link.arg("season_id")?.toLongOrNull()
                val ep = if (isPugv) link.epId() else paramId ?: link.epId()
                when {
                    ep == null && season == null -> null
                    isPugv -> VideoTarget.Pugv(
                        aid = paramId ?: argsAid ?: 0L,
                        epId = ep ?: 0L,
                        seasonId = season,
                        src = src
                    )
                    else -> VideoTarget.Pgc(
                        epId = ep ?: 0L,
                        seasonId = season,
                        subType = player?.optInt("sub_type")?.takeIf { it >= 0 },
                        src = src
                    )
                }
            } else {
                (paramId ?: link.aid() ?: argsAid)?.let { aid ->
                    VideoTarget.Ugc(
                        aid = aid,
                        cid = player?.optLong("cid")?.takeIf { it > 0L } ?: link.cid() ?: 0L,
                        bvid = player?.optString("bvid")?.takeIf(String::isNotEmpty) ?: link.bvid(),
                        src = src
                    )
                }
            }
        }
        val liveRoute = if (isLive) {
            resolveLiveRoomId(param, player, args)?.let { roomId ->
                LiveRoute(
                    roomId = roomId,
                    title = title.takeIf(String::isNotBlank),
                    cover = cover.takeIf(String::isNotBlank),
                    ownerName = ownerName,
                    onlineText = views,
                    jumpFrom = LiveRouteTool.JUMP_FROM_HOME_RECOMMEND
                )
            }
        } else {
            null
        }
        val feedbackGroups = if (param.isBlank() || goto.isBlank()) emptyList()
            else feedback.parse(obj.optJSONArray("three_point_v2"))
        val dislike = if (feedbackGroups.isEmpty()) null else {
            FeedDislikeContext(
                id = param,
                goto = goto,
                trackId = target?.src?.trackId,
                reportData = label("report_data") ?: link.arg("report_data"),
                mid = ownerMid,
                rid = argsAid,
                tagId = args?.optLong("tid")?.takeIf { it > 0L }
            )
        }
        return FeedItem(
            cardGoto = cardGoto,
            goto = goto,
            param = dynamicId?.toString() ?: param,
            title = title,
            cover = cover,
            coverLeftText1 = views,
            coverLeftText2 = if (target != null) label("cover_left_text_2") else null,
            coverRightText = label("cover_right_text"),
            idx = obj.optLong("idx"),
            target = target,
            liveRoute = liveRoute,
            ownerName = ownerName,
            recommendationReason = field("rcmd_reason_style")?.optString("text")?.takeIf(String::isNotEmpty),
            feedbackGroups = feedbackGroups,
            dislikeContext = dislike
        )
    }

    // 只在单次响应内按完整字段复用。包含 UP 主名称、反馈类型或附加参数的差异都不能合并。
    private class PageFeedback {
        val options = HashMap<ThreePointReason, ThreePointReason>()
        val menus = HashMap<List<ThreePointItem>, List<ThreePointItem>>()
    }

    private fun PageFeedback.parse(arr: JSONArray?): List<ThreePointItem> {
        if (arr == null || arr.length() == 0) return emptyList()
        val groups = buildList(arr.length()) {
            for (index in 0 until arr.length()) {
                val item = arr.optJSONObject(index) ?: continue
                val reasons = item.optJSONArray("reasons")
                val feedbacks = item.optJSONArray("feedbacks")
                if (reasons == null && feedbacks == null) continue
                val kind = if (item.optString("type") == "feedback") ThreePointReasonKind.FEEDBACK
                    else ThreePointReasonKind.DISLIKE
                val capacity = (reasons?.length() ?: 0) + (feedbacks?.length() ?: 0)
                val choices = buildList(capacity) {
                    addReasons(reasons, kind, options)
                    addReasons(feedbacks, ThreePointReasonKind.FEEDBACK, options)
                }
                if (choices.isNotEmpty()) add(ThreePointItem(item.optString("title"), choices))
            }
        }
        if (groups.isEmpty()) return emptyList()
        return menus.getOrPut(groups) { groups }
    }

    private fun MutableList<ThreePointReason>.addReasons(
        arr: JSONArray?,
        kind: ThreePointReasonKind,
        options: MutableMap<ThreePointReason, ThreePointReason>
    ) {
        if (arr == null) return
        for (index in 0 until arr.length()) {
            val reason = arr.optJSONObject(index) ?: continue
            val id = reason.optInt("id", Int.MIN_VALUE)
            if (id == Int.MIN_VALUE || reason.isNull("name")) continue
            val name = reason.optString("name").trim()
            if (name.isEmpty()) continue
            val option = ThreePointReason(
                id = id,
                name = name,
                toast = reason.optString("toast"),
                extra = reason.optString("extend").takeIf(String::isNotEmpty),
                kind = kind
            )
            add(options.getOrPut(option) { option })
        }
    }

    private fun parseInterestChoose(obj: JSONObject): InterestChoose {
        val genders = obj.optJSONArray("genders")?.let { arr ->
            (0 until arr.length()).map {
                val item = arr.getJSONObject(it)
                InterestGender(id = item.optInt("id"), title = item.optString("title"))
            }
        } ?: emptyList()
        val ages = obj.optJSONArray("ages")?.let { arr ->
            (0 until arr.length()).map {
                val item = arr.getJSONObject(it)
                InterestAge(id = item.optInt("id"), title = item.optString("title"))
            }
        } ?: emptyList()
        val items = obj.optJSONArray("items")?.let { arr ->
            (0 until arr.length()).map {
                val item = arr.getJSONObject(it)
                val subItems = item.optJSONArray("sub_items")?.let { subArr ->
                    (0 until subArr.length()).map { subIndex ->
                        val sub = subArr.getJSONObject(subIndex)
                        InterestSubItem(id = sub.optInt("id"), name = sub.optString("name"))
                    }
                } ?: emptyList()
                InterestItem(
                    id = item.optInt("id"),
                    name = item.optString("name"),
                    icon = item.optString("icon"),
                    subItems = subItems
                )
            }
        } ?: emptyList()
        return InterestChoose(
            style = obj.optInt("style"),
            uniqueId = obj.optInt("unique_id"),
            title = obj.optString("title"),
            subTitle = obj.optString("sub_title"),
            confirmText = obj.optString("confirm_text"),
            genders = genders,
            genderTitle = obj.optString("gender_title"),
            ages = ages,
            ageTitle = obj.optString("age_title"),
            items = items
        )
    }

    private fun isLiveCard(
        cardGoto: String,
        goto: String,
        uri: String,
        player: JSONObject?
    ): Boolean {
        return cardGoto == "live" ||
            goto == "live" ||
            player?.optInt("is_live") == 1 ||
            player?.optString("type") == "live" ||
            player?.optLong("room_id")?.takeIf { it > 0L } != null ||
            uri.contains("live.bilibili.com")
    }

    private fun resolveLiveRoomId(
        param: String,
        player: JSONObject?,
        args: JSONObject?
    ): Long? {
        return player?.optLong("room_id")?.takeIf { it > 0L }
            ?: args?.optLong("room_id")?.takeIf { it > 0L }
            ?: param.toLongOrNull()
    }
}
