package com.dhs0319.bills.core.space

import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.core.model.SpaceCategory.Collection
import com.dhs0319.bills.core.model.SpaceListPage
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceOpusPage
import com.dhs0319.bills.core.model.SpaceVideo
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

private fun JSONObject.hasNextPage(): Boolean {
    val page = optJSONObject("page") ?: return false
    val number = page.optInt("page_num", page.optInt("num"))
    val size = page.optInt("page_size", page.optInt("size"))
    return number > 0 && size > 0 && number.toLong() * size < page.optLong("total")
}

internal fun parseCollections(data: JSONObject): SpaceListPage<Collection> {
    val items = buildList {
        fun append(key: String, kind: Collection.Kind, idKey: String) {
            data.optJSONArray(key).forEachObject { item ->
                val meta = item.optJSONObject("meta") ?: return@forEachObject
                val id = meta.optLong(idKey).takeIf { it > 0 } ?: return@forEachObject
                val title = meta.text("title") ?: meta.text("name")?.removePrefix("合集·")
                if (!title.isNullOrBlank()) add(Collection(kind, id, title))
            }
        }
        append("seasons_list", Collection.Kind.SEASON, "season_id")
        append("series_list", Collection.Kind.SERIES, "series_id")
    }
    return SpaceListPage(items, data.hasNextPage())
}

internal fun parseCollectionVideos(data: JSONObject) =
    SpaceListPage(parseSpaceVideos(data.optJSONArray("archives")), data.hasNextPage())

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

// The app archive and the web collection endpoints describe the same videos with different fields.
internal fun parseSpaceVideos(items: JSONArray?): List<SpaceVideo> = buildList {
    val date by lazy { SimpleDateFormat("yyyy-MM-dd", Locale.ROOT) }
    items.forEachObject { item ->
        val uri = item.optString("uri")
        val aid = item.optLong("param", item.optLong("aid")).takeIf { it > 0 }
            ?: VideoTargetTool.aid(uri)?.takeIf { it > 0 } ?: return@forEachObject
        // Collections omit the CID. The video detail loader resolves the first part from the AID.
        val cid = item.optLong("first_cid", item.optLong("cid")).takeIf { it > 0 } ?: VideoTargetTool.cid(uri) ?: 0L
        val title = item.text("title") ?: return@forEachObject
        val cover = (item.text("cover") ?: item.text("pic"))?.httpsImageUrl() ?: return@forEachObject
        val author = item.text("author")
        val stat = item.optJSONObject("stat")
        val target = VideoTarget.Ugc(
            aid, cid, item.text("bvid") ?: VideoTargetTool.bvid(uri),
            src = VideoTargetTool.space().copy(titleHint = title, ownerNameHint = author, coverHint = cover)
        )
        add(SpaceVideo(
            aid = aid, cid = cid, target = target, title = title, cover = cover, author = author,
            categoryName = item.text("tname"),
            durationSec = item.optLong("duration").coerceAtLeast(0L),
            viewText = item.text("view_content") ?: (stat?.optLong("view") ?: item.optLong("play")).toString(),
            danmakuText = (stat?.optLong("danmaku") ?: item.optLong("danmaku")).takeIf { it > 0 }?.toString(),
            publishTimeText = item.text("publish_time_text") ?: item.optLong("pubdate", item.optLong("ctime"))
                .takeIf { it > 0 }?.let { date.format(it * 1000) }
        ))
    }
}
