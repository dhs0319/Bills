package com.dhs0319.bills.core.history

import android.os.SystemClock
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.WatchLaterCursor
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.appProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Singleton
class WatchLaterRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authStore: AuthStore
) {
    private val firstPageCache = WatchLaterFirstPageCache(SystemClock::elapsedRealtime)

    fun cachedFirstPage(mid: Long): WatchLaterPage? = firstPageCache.get(mid, authStore.session.cacheKey)

    suspend fun addVideo(aid: Long) {
        check(aid > 0L) { "视频信息无效" }
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$WATCH_LATER_ADD_ENDPOINT",
            params = restParamBuilder.app(
                profile = account.appProfile,
                ts = System.currentTimeMillis() / 1000,
                accessKey = account.accessToken
            ) + mapOf("aid" to aid.toString()),
            profile = account.appProfile
        )
        firstPageCache.invalidate()
    }

    suspend fun removeVideo(aid: Long) {
        check(aid > 0L) { "视频信息无效" }
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        val csrf = authStore.getSavedCredential()
            ?.cookies
            ?.firstOrNull { it.name == CSRF_COOKIE_NAME }
            ?.value
            ?.takeIf(String::isNotBlank)
            ?: error("登录凭证无效，请重新登录")
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$WATCH_LATER_DELETE_ENDPOINT",
            params = restParamBuilder.app(
                profile = account.appProfile,
                ts = System.currentTimeMillis() / 1000,
                accessKey = account.accessToken
            ) + mapOf(
                "aid" to aid.toString(),
                "csrf" to csrf
            ),
            profile = account.appProfile
        )
        firstPageCache.invalidate()
    }

    suspend fun fetchPage(
        tab: WatchLaterTab,
        asc: Boolean,
        cursor: WatchLaterCursor = WatchLaterCursor()
    ): WatchLaterPage = withContext(Dispatchers.Default) {
        val cacheFirstPage = tab == WatchLaterTab.UNFINISHED && !asc &&
            cursor.startKey.isEmpty() && cursor.splitKey.isEmpty()
        val version = if (cacheFirstPage) firstPageCache.invalidate() else null
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$WATCH_LATER_LIST_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken) + mapOf(
                "asc" to asc.toString(),
                "sort_field" to tab.sortField.toString(),
                "split_key" to cursor.splitKey,
                "start_key" to cursor.startKey
            ),
            profile = account.appProfile,
            cancelWithCaller = true
        )
        val data = json.getJSONObject("data")
        val nextKey = data.optString("next_key")
        val nextSplitKey = data.optString("split_key")
        val page = WatchLaterPage(
            items = buildList {
                val list = data.optJSONArray("list") ?: return@buildList
                for (i in 0 until list.length()) {
                    mapItem(list.optJSONObject(i))?.let(::add)
                }
            },
            cursor = WatchLaterCursor(startKey = nextKey, splitKey = nextSplitKey),
            hasMore = data.optBoolean("has_more")
        )
        if (version != null && account === authStore.session) {
            ensureActive()
            firstPageCache.put(version, account.mid, account.cacheKey, page)
        }
        page
    }

    private fun mapItem(item: JSONObject?): WatchLaterItem? {
        item ?: return null
        val aid = item.optLong("aid")
        val cid = item.optLong("cid")
        val title = item.optString("title")
        val cardType = item.optInt("card_type")
        val addedAt = item.optLong("add_at")
        val key = buildString {
            append(cardType)
            append(':')
            append(aid)
            append(':')
            append(cid)
            append(':')
            append(addedAt)
        }
        if (cardType != WatchLaterItem.CARD_TYPE_VIDEO) {
            return WatchLaterItem(
                key = key,
                aid = aid,
                cardType = cardType,
                title = title,
                cover = null,
                ownerName = null,
                viewText = null,
                danmakuText = null,
                durationSec = null,
                progressSec = null,
                addedAtSec = addedAt,
                badge = null,
                target = null
            )
        }
        val owner = item.optJSONObject("owner")
        val ownerName = owner?.optString("name").blankToNull()
        val cover = item.optString("pic").blankToNull().httpsImageUrlOrNull()
        return WatchLaterItem(
            key = key,
            aid = aid,
            cardType = cardType,
            title = title,
            cover = cover,
            ownerName = ownerName,
            viewText = item.optString("left_text").blankToNull()?.let(::compactCount),
            danmakuText = item.optString("right_text").blankToNull()?.let(::compactCount),
            durationSec = item.optLong("duration").takeIf { it > 0L },
            // -1 表示已看完；保留该值供卡片展示完成状态。
            progressSec = item.opt("progress")?.toString()?.toLongOrNull(),
            addedAtSec = addedAt,
            badge = item.optString("pgc_label").blankToNull(),
            target = buildTarget(
                aid = aid,
                cid = cid,
                uri = item.optString("uri"),
                bvid = item.optString("bvid").blankToNull(),
                pageCid = item.optJSONObject("page")?.optLong("cid") ?: 0L,
                title = title,
                ownerName = ownerName,
                ownerMid = owner?.optLong("mid")?.takeIf { it > 0L },
                cover = cover
            )
        )
    }

    private fun buildTarget(
        aid: Long,
        cid: Long,
        uri: String,
        bvid: String?,
        pageCid: Long,
        title: String,
        ownerName: String?,
        ownerMid: Long?,
        cover: String?
    ): VideoTarget? {
        val link = if (aid <= 0L || (cid <= 0L && pageCid <= 0L)) VideoTargetTool.ParsedUri(uri) else null
        val targetAid = aid.takeIf { it > 0L } ?: link?.aid() ?: return null
        val targetCid = cid.takeIf { it > 0L } ?: pageCid.takeIf { it > 0L } ?: link?.cid() ?: return null
        return VideoTarget.Ugc(
            aid = targetAid,
            cid = targetCid,
            bvid = bvid,
            src = WATCH_LATER_VIDEO_SRC.copy(
                titleHint = title,
                ownerNameHint = ownerName,
                ownerMidHint = ownerMid,
                coverHint = cover
            )
        )
    }

    private fun String?.blankToNull(): String? {
        return this?.takeIf { it.isNotBlank() }
    }

    private companion object {
        const val WATCH_LATER_ADD_ENDPOINT = "/x/v2/history/toview/add"
        const val WATCH_LATER_DELETE_ENDPOINT = "/x/v2/history/toview/del"
        const val WATCH_LATER_LIST_ENDPOINT = "/x/v2/history/toview/v2/list"
        const val CSRF_COOKIE_NAME = "bili_jct"
        val WATCH_LATER_VIDEO_SRC = VideoTargetTool.watchLater()
    }
}
