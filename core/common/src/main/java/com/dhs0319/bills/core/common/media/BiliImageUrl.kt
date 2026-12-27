package com.dhs0319.bills.core.common.media

private val thumbReg = Regex(
    pattern = """(@(\d+[a-z]_?)*)(\..*)?$""",
    options = setOf(RegexOption.IGNORE_CASE)
)

const val BILI_IMAGE_DEFAULT_Q = 15
private const val PLAYER_COVER_MAX_WIDTH_PX = 1280
private const val AVATAR_IMAGE_SUFFIX = "@120w_120h_85q_!widget-layer-avatar.webp"
private const val COVER_IMAGE_SUFFIX = "@575w_360h_1e_1c_85q.webp"

fun String.httpsImageUrl(): String {
    return when {
        startsWith("https://") -> this
        startsWith("http://") -> "https://${removePrefix("http://")}"
        else -> this
    }
}

fun String?.httpsImageUrlOrNull(): String? {
    return this?.httpsImageUrl()
}

fun coverThumbnailUrl(
    src: String?,
    displayWidthPx: Int = 0,
    displayHeightPx: Int = 0
): String? {
    if (src.isNullOrBlank()) return src
    val url = src.httpsImageUrl()
    val suffix = when {
        displayWidthPx <= 0 || displayHeightPx <= 0 -> COVER_IMAGE_SUFFIX
        !url.substringAfter("://", "").substringBefore('/').endsWith(".hdslb.com", ignoreCase = true) -> {
            COVER_IMAGE_SUFFIX
        }
        displayWidthPx <= 240 && displayHeightPx <= 150 -> "@240w_150h_1e_1c_85q.webp"
        displayWidthPx <= 320 && displayHeightPx <= 200 -> "@320w_200h_1e_1c_85q.webp"
        displayWidthPx <= 400 && displayHeightPx <= 250 -> "@400w_250h_1e_1c_85q.webp"
        displayWidthPx <= 480 && displayHeightPx <= 300 -> "@480w_300h_1e_1c_85q.webp"
        else -> COVER_IMAGE_SUFFIX
    }
    return url.replaceImageBody { body ->
        body.substringBefore('@') + suffix
    }
}

// 多图使用方形裁剪，单图仅限制宽度，保留原始比例。
fun gridThumbnailUrl(src: String, sidePx: Int, square: Boolean = true): String? {
    val side = when (sidePx) {
        in 1..240 -> 240
        in 241..360 -> 360
        in 361..480 -> 480
        in 481..640 -> 640
        in 641..960 -> 960
        in 961..1280 -> if (square) return thumbnailUrl(src) else 1280
        else -> return thumbnailUrl(src)
    }
    val url = src.httpsImageUrl()
    if (!url.substringAfter("://", "").substringBefore('/').endsWith(".hdslb.com", ignoreCase = true)) {
        return thumbnailUrl(src)
    }
    return url.replaceImageBody { body ->
        val original = body.substringBefore('@')
        if (original.endsWith(".gif", ignoreCase = true)) return thumbnailUrl(src)
        if (square) "$original@${side}w_${side}h_1e_1c_${BILI_IMAGE_DEFAULT_Q}q.webp"
        else "$original@${side}w_${BILI_IMAGE_DEFAULT_Q}q.webp"
    }
}

fun playerCoverUrl(src: String?, displayWidthPx: Int = PLAYER_COVER_MAX_WIDTH_PX): String? {
    if (src.isNullOrBlank()) return src
    val width = when (displayWidthPx) {
        in 1..640 -> 640
        in 641..960 -> 960
        in 961..1080 -> 1080
        else -> PLAYER_COVER_MAX_WIDTH_PX
    }
    return src.httpsImageUrl().replaceImageBody { body ->
        "${body.replace(thumbReg, "")}@${width}w_85q.webp"
    }
}

fun thumbnailUrl(src: String?, q: Int = BILI_IMAGE_DEFAULT_Q): String? {
    if (src.isNullOrBlank()) return src
    var matched = false
    val url = src.httpsImageUrl().replace(thumbReg) { match ->
        matched = true
        val suffix = match.groupValues[3].ifEmpty { ".webp" }
        "${match.groupValues[1]}_${q}q$suffix"
    }
    return if (matched) {
        url
    } else {
        "${url}@${q}q.webp"
    }
}

fun avatarThumbnailUrl(src: String?): String? {
    if (src.isNullOrBlank()) return src
    return src.httpsImageUrl().replaceImageBody { body ->
        body.substringBefore('@') + AVATAR_IMAGE_SUFFIX
    }
}

fun originImageUrl(src: String?): String? {
    if (src.isNullOrBlank()) return src
    return src.httpsImageUrl().replaceImageBody { body ->
        body.replace(thumbReg, "")
    }
}

private inline fun String.replaceImageBody(transform: (String) -> String): String {
    val queryIdx = indexOf('?')
    val body = if (queryIdx >= 0) substring(0, queryIdx) else this
    val query = if (queryIdx >= 0) substring(queryIdx) else ""
    return transform(body) + query
}
