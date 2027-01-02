package com.dhs0319.bills.core.favorite

import org.json.JSONObject

data class FavoriteFolderInfo(
    val title: String = "",
    val intro: String = "",
    val isPublic: Boolean = true,
    val cover: String? = null,
    val isDefault: Boolean = false,
    val mediaId: Long? = null
)

// 列表有时只返回带数量的 attr_desc，不能把缺失的属性当作公开。
internal fun JSONObject.folderVisibility(): Boolean? {
    val attr = optInt("attr", -1)
    if (attr >= 0) return (attr and 1) == 0
    val desc = optString("attr_desc")
    return when {
        "私密" in desc || "不公开" in desc -> false
        "公开" in desc -> true
        else -> null
    }
}

internal fun mapFolderInfo(data: JSONObject, mediaId: Long, ownerMid: Long): FavoriteFolderInfo {
    // 该接口的 id 是完整收藏夹 ID，fid 是去掉末两位的原始 ID。
    check(data.optLong("id") == mediaId) { "收藏夹信息不匹配" }
    check(data.optLong("mid") == ownerMid) { "只能编辑自己的收藏夹" }
    val attr = data.optInt("attr", -1)
    val title = data.optString("title")
    check(attr >= 0 && !data.isNull("title") && title.isNotBlank()) { "收藏夹信息不完整" }
    return FavoriteFolderInfo(
        mediaId = mediaId,
        title = title,
        intro = if (data.isNull("intro")) "" else data.optString("intro"),
        isPublic = (attr and 1) == 0,
        isDefault = (attr and 2) == 0,
        cover = data.remoteFolderCover()
    )
}

internal fun FavoriteFolderInfo.withSavedData(data: JSONObject): FavoriteFolderInfo = copy(
    mediaId = mediaId ?: data.optLong("id").takeIf { it > 0L }
        ?: data.optLong("media_id").takeIf { it > 0L },
    title = data.optString("title").takeIf { !data.isNull("title") && it.isNotBlank() } ?: title,
    cover = data.remoteFolderCover() ?: cover
)

internal fun JSONObject.remoteFolderCover(): String? = favoriteCover()?.let { url ->
    when {
        url.startsWith("//") -> "https:$url"
        url.startsWith("https://") -> url
        else -> null
    }
}

internal fun deleteFolderParams(mediaId: Long): Map<String, String> {
    require(mediaId > 0L) { "收藏夹不存在" }
    return mapOf("media_ids" to mediaId.toString())
}

internal fun folderParams(mediaId: Long?, info: FavoriteFolderInfo): Map<String, String> = buildMap {
    if (mediaId != null) put("media_id", mediaId.toString())
    put("title", info.title)
    put("intro", info.intro)
    put("privacy", if (info.isPublic) "0" else "1")
    // 编辑时显式传空值，才能移除已有封面。
    if (mediaId != null || !info.cover.isNullOrBlank()) put("cover", info.cover.orEmpty())
}
