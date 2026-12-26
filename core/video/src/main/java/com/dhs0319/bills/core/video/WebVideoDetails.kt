package com.dhs0319.bills.core.video

import android.os.SystemClock
import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoDetailResult
import com.dhs0319.bills.core.model.VideoOwner
import com.dhs0319.bills.core.model.VideoPagePart
import com.dhs0319.bills.core.model.VideoRelate
import com.dhs0319.bills.core.model.VideoRequestIds
import com.dhs0319.bills.core.model.VideoSeason
import com.dhs0319.bills.core.model.VideoSeasonEpisode
import com.dhs0319.bills.core.model.VideoSeasonSection
import com.dhs0319.bills.core.model.VideoStaff
import com.dhs0319.bills.core.model.VideoStat
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestProfile
import com.dhs0319.bills.infra.network.appProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Singleton
class WebVideoDetails @Inject constructor(
    private val rest: BiliRestClient,
    private val auth: AuthProvider
) {
    private val cards = DetailCache<Long, OwnerCounts>(16, 60_000)
    private val recommendations = DetailCache<Pair<Any, Long>, List<VideoRelate>>(4, 60_000)
    private val tags = DetailCache<Long, List<String>>(8, 60_000)
    private val followsViewer = DetailCache<Pair<Any, Long>, Boolean>(16, 60_000)

    // Use the same signed REST transport as the existing page-cover lookup. Only the
    // viewer-specific calls need login. The reverse relation is keyed by both accounts.
    private suspend fun get(path: String, params: Map<String, String>, personalized: Boolean = false): JSONObject {
        val session = auth.session
        return rest.getSigned(
            url = "${BiliConstants.BASE_URL_API}/x/$path",
            params = if (personalized) params + ("access_key" to session.accessToken) else params,
            profile = if (personalized) session.appProfile else BiliRestProfile.APP,
            cancelWithCaller = true
        )
    }

    internal suspend fun fetch(
        ids: VideoRequestIds,
        onPreview: (VideoDetailResult) -> Unit,
        onRedirect: (WebPublication) -> Unit
    ): VideoDetailResult? = coroutineScope {
        val params = when {
            ids.aid > 0 -> mapOf("aid" to ids.aid.toString())
            !ids.bvid.isNullOrBlank() -> mapOf("bvid" to ids.bvid.orEmpty())
            else -> return@coroutineScope null
        }
        val relation = if (auth.mid > 0) async(Dispatchers.IO) {
            get("web-interface/archive/relation", params, personalized = true).getJSONObject("data")
        } else null
        val basic = withContext(Dispatchers.IO) { mapWebDetail(ids, view(params), onRedirect) }
        if (basic == null) {
            relation?.cancel()
            return@coroutineScope null
        }
        if (relation == null) return@coroutineScope basic
        // Publish the text and resolved IDs immediately. Actions stay disabled until the
        // authenticated result arrives, so a delayed response cannot undo a user action.
        if (!relation.isCompleted) onPreview(basic)
        basic.withRelation(relation.await())
    }

    internal suspend fun view(params: Map<String, String>): JSONObject =
        get("web-interface/view", params).getJSONObject("data")

    suspend fun teamFollowing(viewer: Long, mids: List<Long>): Map<Long, Boolean>? = withContext(Dispatchers.IO) {
        if (viewer <= 0 || auth.mid != viewer || mids.isEmpty()) return@withContext null
        optional {
            val response = get("relation/relations", mapOf("fids" to mids.joinToString(",")), personalized = true)
            parseTeamFollowing(mids, response).takeIf { auth.mid == viewer }
        }
    }

    suspend fun ownerFollowsViewer(mid: Long): Boolean = withContext(Dispatchers.IO) {
        val viewer = auth.session
        if (viewer.mid <= 0 || viewer.mid == mid) return@withContext false
        optional {
            followsViewer.getOrLoad(viewer.cacheKey to mid) {
                val attribute = get("space/acc/relation", mapOf("mid" to mid.toString()), personalized = true)
                    .getJSONObject("data").getJSONObject("be_relation").optInt("attribute")
                (attribute in 2..6).takeIf { auth.session === viewer }
            }
        } == true
    }

    suspend fun ownerCounts(mid: Long): OwnerCounts = withContext(Dispatchers.IO) {
        optional {
            cards.getOrLoad(mid) {
                val card = get("web-interface/card", mapOf("mid" to mid.toString(), "photo" to "false"))
                    .getJSONObject("data")
                OwnerCounts(
                    compactCount(card.getLong("follower")) + "粉丝",
                    compactCount(card.getLong("archive_count")) + "视频"
                )
            }
        } ?: OwnerCounts(null, null)
    }

    suspend fun related(aid: Long): List<VideoRelate> = withContext(Dispatchers.IO) {
        val viewer = auth.session
        optional {
            recommendations.getOrLoad(viewer.cacheKey to aid) {
                get("web-interface/archive/related", mapOf("aid" to aid.toString()), personalized = viewer.mid > 0)
                    .getJSONArray("data").objects(::mapRelated)
                    .takeIf { it.isNotEmpty() && auth.session === viewer }
            }
        }.orEmpty()
    }

    suspend fun tags(aid: Long): List<String> = withContext(Dispatchers.IO) {
        optional {
            tags.getOrLoad(aid) {
                get("web-interface/view/detail/tag", mapOf("aid" to aid.toString()))
                    .getJSONArray("data").objects { it.text("tag_name") }.distinct()
            }
        }.orEmpty()
    }

    data class OwnerCounts(val fans: String?, val videos: String?)
}

internal class DetailCache<K, V : Any>(
    capacity: Int,
    private val ttlMs: Long,
    private val now: () -> Long = SystemClock::elapsedRealtime
) {
    private class Cached<V>(val time: Long, val value: V)
    private val entries = object : LinkedHashMap<K, Cached<V>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Cached<V>>) = size > capacity
    }

    private val pending = mutableMapOf<K, CompletableDeferred<V?>>()

    suspend fun getOrLoad(key: K, load: suspend () -> V?): V? {
        while (true) {
            var leader = false
            val request = synchronized(entries) {
                entries[key]?.let { if (now() - it.time < ttlMs) return it.value }
                pending.getOrPut(key) {
                    leader = true
                    CompletableDeferred()
                }
            }
            if (!leader) {
                try {
                    return request.await()
                } catch (e: CancellationException) {
                    // If the page that started the request left, an active page can take over.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            try {
                val value = load()
                synchronized(entries) {
                    if (value != null) entries[key] = Cached(now(), value)
                    pending.remove(key)
                }
                request.complete(value)
                return value
            } catch (t: Throwable) {
                synchronized(entries) { pending.remove(key) }
                request.completeExceptionally(t)
                throw t
            }
        }
    }
}

internal inline fun <T> optional(block: () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

internal fun parseTeamFollowing(mids: List<Long>, response: JSONObject): Map<Long, Boolean> {
    // A successful lookup can omit the entire map when none of the requested users are followed.
    require(response.optInt("code", -1) == 0)
    if (response.isNull("data") || response.optJSONArray("data")?.length() == 0) {
        return mids.associateWith { false }
    }
    val data = response.getJSONObject("data")
    return mids.associateWith { mid ->
        val key = mid.toString()
        val attribute = if (data.isNull(key)) 0 else data.getJSONObject(key).getInt("attribute")
        attribute == 1 || attribute == 2 || attribute == 6
    }
}

internal fun VideoDetailResult.withRelation(relation: JSONObject): VideoDetailResult {
    val following = relation.getBoolean("attention")
    val liked = relation.getBoolean("like")
    val disliked = relation.getBoolean("dislike")
    val favorited = relation.getBoolean("favorite")
    val coins = relation.getInt("coin").coerceIn(0, 2)
    val owner = detail.owner
    val ownerChanged = owner != null && owner.isFollowing != following
    val ownerIndex = detail.staffs.indexOfFirst { it.mid == owner?.mid }
    val staffChanged = ownerIndex >= 0 && detail.staffs[ownerIndex].isFollowing != following
    if (!ownerChanged && !staffChanged && liked == detail.isLiked && disliked == detail.isDisliked &&
        favorited == detail.isFavorited && coins == detail.userCoinCount
    ) return this
    return copy(detail = detail.copy(
        owner = if (ownerChanged) owner?.copy(isFollowing = following) else owner,
        staffs = if (!staffChanged) detail.staffs else detail.staffs.toMutableList().apply {
            this[ownerIndex] = this[ownerIndex].copy(isFollowing = following)
        },
        isLiked = liked,
        isDisliked = disliked,
        isFavorited = favorited,
        userCoinCount = coins
    ))
}

private fun JSONObject.webTeam(owner: VideoOwner): List<VideoStaff>? {
    val staff = optJSONArray("staff")
    if (staff == null && !isNull("staff")) return null
    if (staff == null || staff.length() == 0) {
        return if (optJSONObject("rights")?.optInt("is_cooperation") == 1) null else emptyList()
    }
    val members = ArrayList<VideoStaff>(staff.length())
    for (i in 0 until staff.length()) {
        val entry = staff.optJSONObject(i) ?: return null
        val mid = entry.optLong("mid").takeIf { it > 0 } ?: return null
        members += VideoStaff(
            role = entry.text("title") ?: "成员",
            name = entry.text("name") ?: return null,
            mid = mid,
            face = entry.text("face")?.httpsImageUrl(),
            isFollowing = false
        )
    }
    return mapTeam(members, owner).takeIf { it.isNotEmpty() }
}

// A PGC episode's release time can differ from the upload time of the underlying video.
internal class WebPublication(val aid: Long, val timestamp: Long)

internal fun mapWebDetail(
    ids: VideoRequestIds,
    view: JSONObject,
    onRedirect: ((WebPublication) -> Unit)? = null
): VideoDetailResult? {
    val aid = view.optLong("aid").takeIf { it > 0 } ?: return null
    val bvid = view.text("bvid") ?: return null
    if (ids.aid > 0 && ids.aid != aid) return null
    if (!ids.bvid.isNullOrBlank() && bvid != ids.bvid) return null
    if (view.text("redirect_url") != null || view.optInt("is_ogv") != 0) {
        val pubdate = view.optLong("pubdate")
        if (pubdate > 0) onRedirect?.invoke(WebPublication(aid, pubdate))
        return null
    }
    val author = view.optJSONObject("owner") ?: return null
    val owner = VideoOwner(
        mid = author.optLong("mid").takeIf { it > 0 } ?: return null,
        name = author.text("name") ?: return null,
        face = author.text("face")?.httpsImageUrl(),
        fansText = null,
        arcCountText = null
    )
    val team = view.webTeam(owner) ?: return null
    val stat = view.optJSONObject("stat") ?: return null
    val title = view.text("title") ?: return null
    val pageCount = view.optInt("videos")
    val rawPages = view.optJSONArray("pages") ?: return null
    val singlePageTitle = title.takeIf { pageCount == 1 && rawPages.length() == 1 }
    val pages = rawPages.objects { page ->
        VideoPagePart(
            cid = page.optLong("cid").takeIf { it > 0 } ?: return@objects null,
            part = page.text("part") ?: singlePageTitle ?: return@objects null,
            durationSec = page.optLong("duration"),
            cover = page.text("first_frame")?.httpsImageUrl()?.takeIf { it.startsWith("https://") }
        )
    }
    if (pages.isEmpty() || pages.size < pageCount) return null
    val cid = ids.cid.takeIf { it > 0 } ?: view.optLong("cid").takeIf { it > 0 } ?: pages.first().cid
    if (pages.none { it.cid == cid }) return null
    val season = view.optJSONObject("ugc_season")?.let { mapWebSeason(it) ?: return null }
    if (view.optLong("season_id") > 0 && season == null) return null
    val detail = VideoDetail(
        title = title,
        cover = view.text("pic")?.httpsImageUrl(),
        owner = owner,
        staffs = team,
        stat = VideoStat(
            view = compactCount(stat.text("view") ?: return null),
            danmaku = compactCount(stat.text("danmaku") ?: return null),
            reply = stat.text("reply") ?: return null,
            like = stat.text("like") ?: return null,
            coin = stat.text("coin") ?: return null,
            fav = stat.text("favorite") ?: return null,
            share = stat.text("share") ?: return null
        ),
        pubTs = view.optLong("pubdate").takeIf { it > 0 },
        desc = view.text("desc").orEmpty(),
        season = season,
        pages = pages,
        needsWebExtras = true
    )
    return VideoDetailResult(detail, ResolvedVideoIds(aid = aid, cid = cid, bvid = bvid), PlayBiz.UGC)
}

private fun mapWebSeason(season: JSONObject): VideoSeason? {
    val sections = season.optJSONArray("sections").objects { section ->
        val episodes = section.optJSONArray("episodes").objects episode@{ ep ->
            val arc = ep.optJSONObject("arc") ?: return@episode null
            val target = ep.target(arc, arc.optJSONObject("author")) ?: return@episode null
            val stat = arc.optJSONObject("stat")
            VideoSeasonEpisode(
                target = target,
                cid = target.cid,
                title = target.src.titleHint.orEmpty(),
                subTitle = null,
                cover = target.src.coverHint,
                pubTs = arc.optLong("pubdate").takeIf { it > 0 },
                durationText = arc.optLong("duration").takeIf { it > 0 }?.let(::formatVideoSeconds),
                viewText = stat?.text("view"),
                danmakuText = stat?.text("danmaku")
            )
        }
        if (episodes.isEmpty()) null else VideoSeasonSection(section.text("title").orEmpty(), episodes)
    }
    if (sections.isEmpty()) return null
    return VideoSeason(season.text("title") ?: return null, null, sections, season.optLong("id"))
        .takeIf { it.episodeCount >= season.optInt("ep_count") }
}

internal fun mapRelated(item: JSONObject): VideoRelate? {
    if (item.optInt("is_ogv") != 0 || item.text("redirect_url") != null) return null
    val target = item.target(item, item.optJSONObject("owner")) ?: return null
    val stat = item.optJSONObject("stat")
    return VideoRelate(
        target = target,
        title = target.src.titleHint.orEmpty(),
        cover = target.src.coverHint.orEmpty(),
        author = target.src.ownerNameHint,
        durationText = item.optLong("duration").takeIf { it > 0 }?.let(::formatVideoSeconds),
        viewText = stat?.text("view"),
        danmakuText = stat?.text("danmaku"),
        reason = item.optJSONObject("rcmd_reason")?.text("content")
    )
}

private val relatedSource = VideoTargetTool.relate()

private fun JSONObject.target(arc: JSONObject, author: JSONObject?): VideoTarget.Ugc? {
    val aid = optLong("aid").takeIf { it > 0 } ?: return null
    val cid = optLong("cid").takeIf { it > 0 } ?: return null
    return VideoTarget.Ugc(aid, cid, text("bvid"), relatedSource.copy(
        titleHint = text("title") ?: arc.text("title") ?: return null,
        coverHint = arc.text("pic")?.httpsImageUrl(),
        ownerMidHint = author?.optLong("mid")?.takeIf { it > 0 },
        ownerFaceHint = author?.text("face")?.httpsImageUrl(),
        ownerNameHint = author?.text("name")
    ))
}

private fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key).ifBlank { null }

private inline fun <T> JSONArray?.objects(map: (JSONObject) -> T?): List<T> {
    if (this == null) return emptyList()
    return buildList(length()) {
        for (i in 0 until length()) map(optJSONObject(i) ?: continue)?.let(::add)
    }
}

fun formatVideoSeconds(seconds: Long): String {
    val minutes = seconds / 60
    return buildString(8) {
        if (minutes >= 60) {
            append(minutes / 60).append(':')
            if (minutes % 60 < 10) append('0')
        }
        append(minutes % 60).append(':')
        if (seconds % 60 < 10) append('0')
        append(seconds % 60)
    }
}
