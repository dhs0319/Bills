package com.dhs0319.bills.core.space

import com.bapis.bilibili.app.interfaces.v1.SearchArchiveReply
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.SpaceCategory.Collection
import com.dhs0319.bills.core.model.SpaceCollectionVideoPage
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceOpusPage
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoQueuePage
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import java.text.SimpleDateFormat
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.text(key: String) = (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() }

private inline fun JSONArray?.forEachObject(block: (JSONObject) -> Unit) {
    if (this == null) return
    for (i in 0 until length()) optJSONObject(i)?.let(block)
}

private fun JSONObject.videoTotal(): Int? = optInt("total", -1).takeIf { it >= 0 }

private fun JSONObject.hasNextPage(): Boolean {
    val page = optJSONObject("page") ?: return false
    val number = page.optInt("page_num", page.optInt("num"))
    val size = page.optInt("page_size", page.optInt("size"))
    return number > 0 && size > 0 && number.toLong() * size < page.optLong("total")
}

internal fun parseResumeAid(archive: JSONObject?): Long? {
    val button = archive?.optJSONObject("episodic_button") ?: return null
    if (button.text("text") != "继续播放") return null
    val uri = button.text("uri") ?: return null
    return VideoTargetTool.arg(uri, "oid")?.toLongOrNull()?.takeIf { it > 0 }
}

internal fun parseHomeCollections(data: JSONObject): List<Collection> {
    val seasonTotals = mutableMapOf<Long, Int>()
    data.optJSONObject("ugc_season")?.optJSONArray("item").forEachObject { season ->
        val count = season.optInt("count", -1)
        if (count >= 0) seasonTotals[season.optLong("season_id")] = count
    }
    val tabs = linkedMapOf<String, Collection>()
    data.optJSONArray("tab2").forEachObject { section ->
        if (section.text("param") != "contribute") return@forEachObject
        section.optJSONArray("items").forEachObject tab@{ item ->
            val title = item.text("title") ?: return@tab
            val category = when (item.text("param")) {
                "season_video" -> {
                    val id = item.optLong("season_id")
                    Collection(Collection.Kind.SEASON, id, title, seasonTotals[id])
                }
                "series" -> Collection(Collection.Kind.SERIES, item.optLong("series_id"), title)
                else -> return@tab
            }
            if (category.id > 0) tabs[category.key] = category
        }
    }
    return tabs.values.toList()
}

internal fun parseCollections(data: JSONObject): SpaceListPage<Collection> {
    val items = buildList {
        fun append(key: String, kind: Collection.Kind, idKey: String) {
            data.optJSONArray(key).forEachObject { item ->
                val meta = item.optJSONObject("meta") ?: return@forEachObject
                val id = meta.optLong(idKey).takeIf { it > 0 } ?: return@forEachObject
                val title = meta.text("title") ?: meta.text("name")?.removePrefix("合集·")
                if (!title.isNullOrBlank()) add(Collection(kind, id, title, meta.videoTotal()))
            }
        }
        append("seasons_list", Collection.Kind.SEASON, "season_id")
        append("series_list", Collection.Kind.SERIES, "series_id")
    }
    return SpaceListPage(items, data.hasNextPage())
}

internal fun collectionVideoParams(
    mid: Long, collection: Collection, cursor: Long?, pageSize: Int, ascending: Boolean
): Map<String, String> = buildMap {
    put("vmid", mid.toString())
    val idKey = when (collection.kind) {
        Collection.Kind.SEASON -> "season_id"
        Collection.Kind.SERIES -> "series_id"
    }
    put(idKey, collection.id.toString())
    put("ps", pageSize.toString())
    put("sort", if (ascending) "asc" else "desc")
    cursor?.let { put("next", it.toString()) }
}

internal fun parseCollectionVideos(data: JSONObject, cursor: Long?): SpaceCollectionVideoPage {
    val items = parseSpaceVideos(data.optJSONArray("item"))
    // Series cursors can decrease and need not match the number of videos loaded.
    val next = data.optLong("next").takeIf { it > 0 && it != cursor && items.isNotEmpty() }
    return SpaceCollectionVideoPage(items, next, data.videoTotal())
}

internal fun parseOpuses(data: JSONObject, offset: String): SpaceOpusPage {
    val items = buildList {
        data.optJSONArray("items").forEachObject { item ->
            val id = item.text("opus_id") ?: return@forEachObject
            val cover = item.optJSONObject("cover")?.text("url")?.httpsImageUrl()
            val title = item.text("title") ?: item.text("content") ?: if (cover != null) "图片" else return@forEachObject
            add(SpaceOpus(id, title, cover, item.text("pub_time"), item.optJSONObject("stat")?.text("like")))
        }
    }
    val next = data.text("offset")?.takeIf { it != offset && data.optBoolean("has_more") }
    return SpaceOpusPage(items, next)
}

internal fun playlistParams(mid: Long, oldestFirst: Boolean, after: Long?, size: Int) = buildMap {
    put("type", "1")
    put("biz_id", mid.toString())
    put("ps", size.toString())
    put("sort_field", "1")
    put("desc", (!oldestFirst).toString())
    put("direction", "false")
    put("with_current", "false")
    put("tid", "0")
    if (after != null) {
        put("oid", after.toString())
        put("otype", "2")
    }
}

// Collection order is curated. Only the first time sort needs to read the remaining pages.
internal suspend fun sortCollectionByTime(first: VideoQueuePage, oldestFirst: Boolean): VideoQueuePage {
    val ordered = first.items as? TimedCollection
    if (ordered != null && first.loadNext == null) return VideoQueuePage(ordered.inOrder(oldestFirst))

    val videos = ArrayList<SpaceVideo>(first.items.size)
    val seen = HashSet<Long>(first.items.size)
    var page = first
    while (true) {
        val before = videos.size
        for (item in page.items) {
            if (item is SpaceVideo && item.queueAid > 0 && seen.add(item.queueAid)) videos.add(item)
        }
        if (videos.size == before) break
        page = page.loadNext?.invoke() ?: break
    }
    videos.sortWith { a, b -> b.publishTimeSec.coerceAtLeast(0).compareTo(a.publishTimeSec.coerceAtLeast(0)) }
    val dated = videos.indexOfLast { it.publishTimeSec > 0 } + 1
    return VideoQueuePage(TimedCollection(videos, dated, oldestFirst))
}

// Reverse only the dated prefix. Both orders share one snapshot and never wrap another view.
private class TimedCollection(
    private val newest: List<SpaceVideo>,
    private val dated: Int,
    private val oldestFirst: Boolean
) : AbstractList<SpaceVideo>(), RandomAccess {
    override val size get() = newest.size
    override fun get(index: Int) = newest[if (oldestFirst && index in 0 until dated) dated - 1 - index else index]

    fun inOrder(oldest: Boolean) = if (oldest == oldestFirst) this else TimedCollection(newest, dated, oldest)
}

internal fun parseMediaPage(data: JSONObject, after: Long?, load: suspend (Long) -> VideoQueuePage): VideoQueuePage {
    val list = data.optJSONArray("media_list")
    val items = parseSpaceVideos(list, mediaList = true)
    val last = list?.optJSONObject(list.length() - 1)?.optLong("id") ?: 0L
    if (!data.optBoolean("has_more") || items.isEmpty() || last <= 0 || last == after) return VideoQueuePage(items)
    return VideoQueuePage(items) { load(last) }
}

private val keywordTag = Regex("""</?em(?:\s+class=["']keyword["'])?>""")

internal fun SearchArchiveReply.toSpaceVideos(page: Int, pageSize: Int): SpaceListPage<SpaceVideo> {
    val date by lazy { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT) }
    val videos = archivesList.mapNotNull { result ->
        val arc = result.archive
        val aid = arc.aid.takeIf { it > 0 } ?: VideoTargetTool.aid(result.uri)?.takeIf { it > 0 }
            ?: return@mapNotNull null
        val cid = arc.firstCid.takeIf { it > 0 } ?: VideoTargetTool.cid(result.uri) ?: 0L
        val title = arc.title.replace(keywordTag, "").trim().ifEmpty { return@mapNotNull null }
        val cover = arc.pic.httpsImageUrl()
        val author = arc.author.name.takeIf { it.isNotBlank() }
        val published = arc.pubdate.takeIf { it > 0 } ?: arc.ctime
        SpaceVideo(
            aid = aid, cid = cid,
            target = spaceTarget(aid, cid, VideoTargetTool.bvid(result.uri), title, author, cover),
            title = title, cover = cover, author = author, categoryName = arc.typeName.takeIf { it.isNotBlank() },
            durationSec = arc.duration.coerceAtLeast(0),
            viewText = result.viewContent.ifBlank { arc.stat.view.toString() },
            danmakuText = arc.stat.danmaku.takeIf { it > 0 }?.toString(),
            publishTimeText = result.publishTimeText.takeIf { it.isNotBlank() }
                ?: published.takeIf { it > 0 }?.let { date.format(it * 1000) },
            publishTimeSec = published
        )
    }
    return SpaceListPage(videos, videos.isNotEmpty() && page.toLong() * pageSize < total)
}

private fun spaceTarget(aid: Long, cid: Long, bvid: String?, title: String, author: String?, cover: String) =
    VideoTarget.Ugc(
        aid, cid, bvid,
        src = VideoTargetTool.space().copy(titleHint = title, ownerNameHint = author, coverHint = cover)
    )

internal fun parseSpaceVideos(items: JSONArray?, mediaList: Boolean = false): List<SpaceVideo> = buildList {
    val date by lazy { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT) }
    items.forEachObject { item ->
        val uri = item.optString("uri")
        if (mediaList && item.optInt("type") != 2) return@forEachObject
        val id = if (mediaList) item.optLong("id") else item.optLong("param", item.optLong("aid"))
        val aid = id.takeIf { it > 0 }
            ?: VideoTargetTool.aid(uri)?.takeIf { it > 0 } ?: return@forEachObject
        // The video detail loader can resolve a missing CID from the AID.
        val firstCid = if (mediaList) item.optJSONArray("pages")?.optJSONObject(0)?.optLong("id")
            else item.optLong("first_cid", item.optLong("cid"))
        val cid = firstCid?.takeIf { it > 0 } ?: VideoTargetTool.cid(uri) ?: 0L
        val title = item.text("title") ?: return@forEachObject
        val cover = (item.text("cover") ?: item.text("pic"))?.httpsImageUrl() ?: return@forEachObject
        val author = item.text("author") ?: item.optJSONObject("upper")?.text("name")
        val stat = item.optJSONObject(if (mediaList) "cnt_info" else "stat")
        val published = if (mediaList) item.optLong("pubtime") else item.optLong("pubdate", item.optLong("ctime"))
        val target = spaceTarget(
            aid, cid, item.text(if (mediaList) "bv_id" else "bvid") ?: VideoTargetTool.bvid(uri),
            title, author, cover
        )
        add(SpaceVideo(
            aid = aid, cid = cid, target = target, title = title, cover = cover, author = author,
            categoryName = item.text("tname"),
            durationSec = item.optLong("duration").coerceAtLeast(0L),
            viewText = item.text("view_content") ?: (stat?.optLong(if (mediaList) "play" else "view") ?: item.optLong("play")).toString(),
            danmakuText = (stat?.optLong("danmaku") ?: item.optLong("danmaku")).takeIf { it > 0 }?.toString(),
            publishTimeText = item.text("publish_time_text") ?: published.takeIf { it > 0 }?.let { date.format(it * 1000) },
            publishTimeSec = published
        ))
    }
}
