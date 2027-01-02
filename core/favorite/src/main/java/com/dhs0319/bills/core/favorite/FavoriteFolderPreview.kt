package com.dhs0319.bills.core.favorite

import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import org.json.JSONObject

const val FAVORITE_FOLDER_PREVIEW_COUNT = 3

data class FavoriteFolderPreview(val key: String, val title: String, val cover: String?)

internal fun JSONObject.favoriteTitle(): String? =
    optString("title").takeIf { it.isNotBlank() && !isNull("title") }
        ?: optString("intro").takeIf { it.isNotBlank() && !isNull("intro") }

internal fun JSONObject.favoriteCover(): String? =
    optString("cover").takeIf { it.isNotBlank() && !isNull("cover") }.httpsImageUrlOrNull()

internal fun mapFolderPreviews(data: JSONObject): List<FavoriteFolderPreview> {
    val list = data.optJSONArray("list") ?: return emptyList()
    return buildList(FAVORITE_FOLDER_PREVIEW_COUNT) {
        for (index in 0 until list.length()) {
            val entry = list.optJSONObject(index) ?: continue
            val title = entry.favoriteTitle() ?: continue
            val key = "${entry.optInt("otype")}:${entry.optLong("oid")}"
            add(FavoriteFolderPreview(key, title, entry.favoriteCover()))
            if (size == FAVORITE_FOLDER_PREVIEW_COUNT) break
        }
    }
}
