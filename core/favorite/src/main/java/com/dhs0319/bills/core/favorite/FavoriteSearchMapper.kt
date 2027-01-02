package com.dhs0319.bills.core.favorite

import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import org.json.JSONObject

data class FavoriteSearchPage(val items: List<FavoriteContentItem>, val hasMore: Boolean)

// 全部收藏搜索也需要一个有效的收藏夹完整 ID，搜索范围由 type 区分。
data class FavoriteSearchTarget(val mediaId: Long, val allFolders: Boolean)

internal fun FavoriteSearchTarget.params(keyword: String, page: Int): Map<String, String> = mapOf(
    "media_id" to mediaId.toString(),
    "type" to if (allFolders) "1" else "0",
    "keyword" to keyword.trim(),
    "order" to "mtime",
    "pn" to page.toString(),
    "ps" to "20"
)

internal fun mapFavoriteSearchPage(data: JSONObject): FavoriteSearchPage {
    val items = buildList {
        val medias = data.optJSONArray("medias") ?: return@buildList
        for (i in 0 until medias.length()) {
            val media = medias.optJSONObject(i) ?: continue
            val id = media.optLong("id").takeIf { it > 0 } ?: continue
            val type = media.optInt("type")
            val title = media.text("title")?.withoutHighlight() ?: continue
            val upper = media.optJSONObject("upper")
            val name = upper?.text("name")?.withoutHighlight()
            val cover = media.text("cover").httpsImageUrlOrNull()
            val counts = media.optJSONObject("cnt_info")
            val invalid = media.optInt("attr") and 1 != 0 || media.optBoolean("is_invalid")
            fun source() = VideoTargetTool.favorite().copy(
                titleHint = title,
                coverHint = cover,
                ownerNameHint = name,
                ownerMidHint = upper?.optLong("mid")?.takeIf { it > 0 }
            )
            val target = when {
                invalid -> null
                // 搜索结果可能只带稿件 ID，由视频详情补齐分 P。
                type == 2 -> FavoriteContentTarget.Video(
                    VideoTarget.Ugc(
                        aid = id,
                        cid = media.optLong("cid"),
                        bvid = media.text("bvid") ?: media.text("bv_id"),
                        src = source()
                    )
                )
                type == 42 -> FavoriteContentTarget.Video(VideoTarget.Pgc(aid = id, src = source()))
                type == 302 -> FavoriteContentTarget.DynamicDetail(id.toString())
                else -> null
            }
            add(
                FavoriteContentItem(
                    key = "$type:$id",
                    oid = id,
                    otype = type,
                    title = title,
                    cover = cover,
                    ownerName = name,
                    viewText = counts?.text("play"),
                    danmakuText = counts?.text("danmaku"),
                    playbackDesc = media.optLong("duration").takeIf { it > 0 }?.let(::durationText),
                    typeDesc = when (type) {
                        12 -> "音频"
                        21 -> "合集"
                        42 -> "番剧"
                        302 -> "动态"
                        else -> null
                    },
                    isInvalid = invalid,
                    target = target
                )
            )
        }
    }
    return FavoriteSearchPage(items, items.isNotEmpty() && data.optBoolean("has_more"))
}

private val highlightTag = Regex("</?em(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE)

private fun String.withoutHighlight() = if ('<' in this) replace(highlightTag, "") else this

private fun JSONObject.text(key: String) =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun durationText(seconds: Long): String = buildString(8) {
    val minutes = seconds / 60 % 60
    if (seconds >= 3600) append(seconds / 3600).append(':')
    if (minutes < 10) append('0')
    append(minutes).append(':')
    if (seconds % 60 < 10) append('0')
    append(seconds % 60)
}
