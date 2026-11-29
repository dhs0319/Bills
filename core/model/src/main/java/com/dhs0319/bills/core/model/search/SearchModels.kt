package com.dhs0319.bills.core.model

import androidx.compose.runtime.Immutable

enum class SearchOrder {
    DEFAULT,
    VIEW,
    PUBDATE,
    DANMAKU;

    companion object {
        fun fromParam(param: String?): SearchOrder {
            return when (param) {
                "click", "1" -> VIEW
                "pubdate", "2" -> PUBDATE
                "dm", "3" -> DANMAKU
                else -> DEFAULT
            }
        }
    }
}

enum class SearchCategory {
    ALL,
    VIDEO,
    LIVE,
    USER,
    ARTICLE
}

sealed interface SearchResult {
    val key: String
}

enum class SearchSuggestionBadge {
    NEW,
    HOT,
    EXCLUSIVE,
    PROMOTION,
    LIVE
}

@Immutable
data class SearchDefaultWord(
    val show: String,
    val word: String,
    val refreshIntervalMillis: Long = 0L
) {
    val display: String
        get() = show.ifBlank { word }

    val keyword: String
        get() = word.ifBlank { show }
}

@Immutable
data class SearchSuggestion(
    val keyword: String,
    val title: String,
    val subtitle: String? = null,
    val badge: SearchSuggestionBadge? = null
)

@Immutable
data class SearchLandingData(
    val trending: List<SearchSuggestion>,
    val discovery: List<SearchSuggestion>
)

@Immutable
data class SearchVideo(
    val aid: Long,
    val cid: Long,
    val target: VideoTarget.Ugc,
    val title: String,
    val cover: String,
    val author: String,
    val duration: String,
    val viewText: String,
    val danmakuText: String,
    val publishTimeText: String?,
    val reason: String?
) : SearchResult {
    override val key: String = "video_${aid}_$cid"
}

@Immutable
data class SearchVideoPreview(
    val target: VideoTarget.Ugc,
    val title: String,
    val cover: String,
    val duration: String,
    val viewText: String,
    val publishTimeText: String
)

@Immutable
data class SearchAuthor(
    val mid: Long,
    val name: String,
    val avatar: String?,
    val sign: String?,
    val fansText: String,
    val archivesText: String,
    val level: Int,
    val verification: String?,
    val videos: List<SearchVideoPreview>
) : SearchResult {
    override val key: String = "user_$mid"
}

@Immutable
data class SearchLive(
    val route: LiveRoute,
    val area: String?,
    val status: LiveStatus
) : SearchResult {
    override val key: String = "live_${route.roomId}"
}

@Immutable
data class SearchArticle(
    val id: Long,
    val opusType: Int,
    val title: String,
    val cover: String?,
    val author: String,
    val summary: String,
    val viewCount: Int,
    val publishTimeText: String
) : SearchResult {
    override val key: String = "article_${opusType}_$id"
}

@Immutable
data class SearchOp(
    val label: String,
    val param: String,
    val isDefault: Boolean
)

@Immutable
data class SearchFilter(
    val key: String,
    val title: String,
    val ops: List<SearchOp>,
    val single: Boolean
)

@Immutable
data class SearchTime(
    val beginS: Long = 0L,
    val endS: Long = 0L
) {
    val isActive: Boolean
        get() = beginS > 0L && endS >= beginS
}

data class SearchReq(
    val keyword: String,
    val next: String = "",
    val order: SearchOrder = SearchOrder.DEFAULT,
    val filterMap: Map<String, String> = emptyMap(),
    val time: SearchTime = SearchTime(),
    val category: SearchCategory = SearchCategory.ALL,
    val fromSearchId: String = ""
)

@Immutable
data class SearchPage(
    val results: List<SearchResult>,
    val next: String,
    val filters: List<SearchFilter>,
    val searchId: String = ""
)
