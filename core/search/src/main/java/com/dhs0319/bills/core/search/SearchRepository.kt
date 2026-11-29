package com.dhs0319.bills.core.search

import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import com.bapis.bilibili.app.interfaces.v1.DefaultWordsReply
import com.bapis.bilibili.app.interfaces.v1.DefaultWordsReq
import com.bapis.bilibili.app.interfaces.v1.SuggestionResult3Reply
import com.bapis.bilibili.app.interfaces.v1.SuggestionResult3Req
import com.bapis.bilibili.pagination.Pagination
import com.bapis.bilibili.polymer.app.search.v1.CategorySort
import com.bapis.bilibili.polymer.app.search.v1.FilterEntries
import com.bapis.bilibili.polymer.app.search.v1.FilterValue
import com.bapis.bilibili.polymer.app.search.v1.SearchAllRequest
import com.bapis.bilibili.polymer.app.search.v1.SearchAllResponse
import com.bapis.bilibili.polymer.app.search.v1.SearchByTypeRequest
import com.bapis.bilibili.polymer.app.search.v1.SearchByTypeResponse
import com.bapis.bilibili.polymer.app.search.v1.Sort
import com.bapis.bilibili.polymer.app.search.v1.UserSort
import com.bapis.bilibili.polymer.app.search.v1.UserType
import com.dhs0319.bills.core.model.SearchCategory
import com.dhs0319.bills.core.model.SearchFilter
import com.dhs0319.bills.core.model.SearchDefaultWord
import com.dhs0319.bills.core.model.SearchOp
import com.dhs0319.bills.core.model.SearchOrder
import com.dhs0319.bills.core.model.SearchPage
import com.dhs0319.bills.core.model.SearchReq
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class SearchRepository @Inject constructor(
    private val grpcClient: BiliGrpcClient,
    private val searchHistoryDao: SearchHistoryDao
) {

    private val defaultWordCache = SearchDefaultWordCache(clock = SystemClock::elapsedRealtime)
    private val suggestionCache = SearchSuggestionCache(clock = SystemClock::elapsedRealtime)

    private val userFilters = listOf(
        singleChoiceFilter(
            USER_SORT_KEY,
            "排序",
            UserSort.USER_SORT_DEFAULT_VALUE to "默认排序",
            UserSort.USER_SORT_FANS_DESCEND_VALUE to "粉丝数从高到低",
            UserSort.USER_SORT_FANS_ASCEND_VALUE to "粉丝数从低到高",
            UserSort.USER_SORT_LEVEL_DESCEND_VALUE to "等级从高到低",
            UserSort.USER_SORT_LEVEL_ASCEND_VALUE to "等级从低到高"
        ),
        singleChoiceFilter(
            USER_TYPE_KEY,
            "用户类型",
            UserType.ALL_VALUE to "全部用户",
            UserType.UP_VALUE to "UP 主",
            UserType.NORMAL_USER_VALUE to "普通用户",
            UserType.AUTHENTICATED_USER_VALUE to "认证用户"
        )
    )

    private val articleFilters = listOf(
        singleChoiceFilter(
            CATEGORY_SORT_KEY,
            "排序",
            CategorySort.CATEGORY_SORT_DEFAULT_VALUE to "默认排序",
            CategorySort.CATEGORY_SORT_PUBLISH_TIME_VALUE to "最新发布",
            CategorySort.CATEGORY_SORT_CLICK_COUNT_VALUE to "点击最多",
            CategorySort.CATEGORY_SORT_COMMENT_COUNT_VALUE to "评论最多",
            CategorySort.CATEGORY_SORT_LIKE_COUNT_VALUE to "点赞最多"
        ),
        singleChoiceFilter(
            CATEGORY_KEY,
            "分区",
            0 to "全部分区",
            2 to "动画",
            1 to "游戏",
            28 to "影视",
            3 to "生活",
            29 to "兴趣",
            16 to "轻小说",
            17 to "科技",
            41 to "笔记"
        )
    )

    fun filtersFor(category: SearchCategory): List<SearchFilter> = when (category) {
        SearchCategory.USER -> userFilters
        SearchCategory.ARTICLE -> articleFilters
        else -> emptyList()
    }

    suspend fun defaultWord(): SearchDefaultWord? = defaultWordCache.load {
        withContext(Dispatchers.Default) {
            val request = DefaultWordsReq.newBuilder()
                .setUserAct(USER_ACT)
                .build()
            grpcClient.call(
                endpoint = DEFAULT_WORD_ENDPOINT,
                requestBytes = request.toByteArray(),
                parser = DefaultWordsReply.parser()
            ).toSearchDefaultWord()
        }
    }

    suspend fun suggest(keyword: String): List<String> = withContext(Dispatchers.Default) {
        val query = keyword.trim()
        if (query.isEmpty()) {
            emptyList()
        } else {
            suggestionCache.get(query) ?: run {
                val request = SuggestionResult3Req.newBuilder()
                    .setKeyword(query)
                    .setHighlight(0)
                    .setUserAct(USER_ACT)
                    .build()
                val response = grpcClient.call(
                    endpoint = SUGGEST_ENDPOINT,
                    requestBytes = request.toByteArray(),
                    parser = SuggestionResult3Reply.parser(),
                    cancelWithCaller = true
                )
                response.listList
                    .map { it.keyword.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                    .take(SUGGEST_LIMIT)
                    .also { suggestionCache.put(query, it) }
            }
        }
    }

    suspend fun search(req: SearchReq): SearchPage = withContext(Dispatchers.Default) {
        when (req.category) {
            SearchCategory.ALL -> searchAll(req)
            SearchCategory.VIDEO -> {
                if (req.next.startsWith(VIDEO_ALL_CURSOR)) {
                    searchVideoViaAll(req.copy(next = req.next.removePrefix(VIDEO_ALL_CURSOR)))
                } else {
                    val page = searchByType(req)
                    if (req.next.isBlank() && page.results.isEmpty() && page.next.isBlank()) {
                        searchVideoViaAll(req)
                    } else {
                        page
                    }
                }
            }
            else -> searchByType(req)
        }
    }

    private suspend fun searchVideoViaAll(req: SearchReq): SearchPage {
        val page = searchAll(req)
        return page.copy(
            results = page.results.filter { it.category == SearchCategory.VIDEO },
            next = if (page.next.isBlank()) "" else VIDEO_ALL_CURSOR + page.next
        )
    }

    private suspend fun searchAll(req: SearchReq): SearchPage {
        val reqBody = SearchAllRequest.newBuilder()
            .setKeyword(req.keyword)
            .setOrder(req.order.toProto())
            .setTidList(req.filterMap[CATEGORY_KEY].orEmpty())
            .setDurationList(req.filterMap[DURATION_KEY].orEmpty())
            .setFromSource(FROM_SOURCE)
            .setLocalTime(localTime())
            .setPagination(req.pagination())
            .setUserAct(USER_ACT)
            .setPubTimeBeginS(req.time.beginS)
            .setPubTimeEndS(req.time.endS)
            .putAllFilterMap(req.filterMap)

        val resp = grpcClient.call(
            endpoint = ALL_ENDPOINT,
            requestBytes = reqBody.build().toByteArray(),
            parser = SearchAllResponse.parser(),
            cancelWithCaller = true
        )

        val includeAuthorVideos = req.category == SearchCategory.ALL
        return SearchPage(
            results = resp.itemList.mapNotNull { it.toSearchResult(resp.trackid, includeAuthorVideos) },
            next = resp.pagination.next,
            filters = resp.searchFilter.filterEntriesList.mapNotNull(::mapFilter),
            searchId = resp.trackid
        )
    }

    private suspend fun searchByType(req: SearchReq): SearchPage {
        val filterMap = if (req.time.isActive) {
            req.filterMap.toMutableMap().apply {
                put("pubtime_begin_s", req.time.beginS.toString())
                put("pubtime_end_s", req.time.endS.toString())
            }
        } else {
            req.filterMap
        }
        val request = SearchByTypeRequest.newBuilder()
            .setType(req.category.typeId)
            .setKeyword(req.keyword)
            .setPagination(req.pagination())
            .setFromSeid(req.fromSearchId)
            .setFromSource(FROM_SOURCE)
            .setUserAct(USER_ACT)
            .putAllFilterMap(filterMap)
        when (req.category) {
            SearchCategory.USER -> {
                filterMap[USER_SORT_KEY]?.toIntOrNull()?.let(UserSort::forNumber)?.let(request::setUserSort)
                filterMap[USER_TYPE_KEY]?.toIntOrNull()?.let(UserType::forNumber)?.let(request::setUserType)
            }
            SearchCategory.LIVE, SearchCategory.ARTICLE -> {
                val sort = filterMap[CATEGORY_SORT_KEY] ?: filterMap["sort"]
                sort?.toIntOrNull()?.let(CategorySort::forNumber)?.let(request::setCategorySort)
                filterMap[CATEGORY_KEY]?.toLongOrNull()?.let(request::setCategoryId)
            }
            else -> Unit
        }
        val resp = grpcClient.call(
            endpoint = TYPE_ENDPOINT,
            requestBytes = request.build().toByteArray(),
            parser = SearchByTypeResponse.parser(),
            cancelWithCaller = true
        )
        val filters = when (req.category) {
            SearchCategory.USER, SearchCategory.ARTICLE -> filtersFor(req.category)
            else -> resp.searchFilter.filterEntriesList.mapNotNull(::mapFilter)
        }
        return SearchPage(
            results = resp.itemsList.mapNotNull { item ->
                item.toSearchResult(resp.trackid, includeAuthorVideos = false)
                    ?.takeIf { it.category == req.category }
            },
            next = resp.pagination.next,
            filters = filters
        )
    }

    private fun SearchReq.pagination() = Pagination.newBuilder()
        .setPageSize(PAGE_SIZE)
        .setNext(next)
        .build()

    suspend fun recordHistory(keyword: String) {
        val query = keyword.trim()
        if (query.isBlank()) return
        searchHistoryDao.record(
            keyword = query,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun deleteHistory(keyword: String) {
        val query = keyword.trim()
        if (query.isBlank()) return
        searchHistoryDao.deleteByKeyword(query)
    }

    suspend fun clearHistory() {
        searchHistoryDao.clear()
    }

    fun observeHistory(): Flow<List<String>> {
        return searchHistoryDao.observeTopKeywordsByTime()
            .map { list -> list.filter { it.isNotBlank() } }
    }

    private fun mapFilter(entry: FilterEntries): SearchFilter? {
        val key = entry.filterType.ifBlank { return null }
        val ops = entry.valuesList.mapNotNull(::mapOp)
        if (ops.isEmpty()) return null
        return SearchFilter(
            key = key,
            title = entry.title.ifBlank { key },
            ops = ops,
            single = entry.singleSelect
        )
    }

    private fun singleChoiceFilter(key: String, title: String, vararg options: Pair<Int, String>) =
        SearchFilter(
            key = key,
            title = title,
            ops = options.map { (value, label) -> SearchOp(label, value.toString(), isDefault = value == 0) },
            single = true
        )

    private fun mapOp(value: FilterValue): SearchOp? {
        val param = when (value.filterParamCase) {
            FilterValue.FilterParamCase.PARAM -> value.param
            FilterValue.FilterParamCase.SORT -> value.sort.toString()
            FilterValue.FilterParamCase.USER_SORT -> value.userSort.toString()
            FilterValue.FilterParamCase.CATEGORY_SORT -> value.categorySort.toString()
            FilterValue.FilterParamCase.USER_TYPE -> value.userType.toString()
            else -> ""
        }
        if (param.isBlank()) return null
        return SearchOp(
            label = value.value.ifBlank { param },
            param = param,
            isDefault = value.subModuleForNeuron.equals(DEFAULT_SUB, ignoreCase = true) ||
                (param == "0" && value.filterParamCase != FilterValue.FilterParamCase.PARAM)
        )
    }

    private fun SearchOrder.toProto(): Sort {
        return when (this) {
            SearchOrder.DEFAULT -> Sort.SORT_DEFAULT
            SearchOrder.VIEW -> Sort.SORT_VIEW_COUNT
            SearchOrder.PUBDATE -> Sort.SORT_PUBLISH_TIME
            SearchOrder.DANMAKU -> Sort.SORT_DANMAKU_COUNT
        }
    }

    private fun localTime(): Int {
        return TimeZone.getDefault().rawOffset / 3_600_000
    }

    private companion object {
        const val ALL_ENDPOINT = "bilibili.polymer.app.search.v1.Search/SearchAll"
        const val TYPE_ENDPOINT = "bilibili.polymer.app.search.v1.Search/SearchByType"
        const val VIDEO_ALL_CURSOR = "all:"
        const val DEFAULT_WORD_ENDPOINT = "bilibili.app.interface.v1.Search/DefaultWords"
        const val SUGGEST_ENDPOINT = "bilibili.app.interface.v1.Search/Suggest3"
        const val SUGGEST_LIMIT = 10
        const val FROM_SOURCE = "app_search"
        const val PAGE_SIZE = 20
        const val USER_ACT = "{\"act_seq\":[]}"
        const val DEFAULT_SUB = "default"
        const val CATEGORY_KEY = "category"
        const val CATEGORY_SORT_KEY = "category_sort"
        const val DURATION_KEY = "duration"
        const val USER_SORT_KEY = "user_sort"
        const val USER_TYPE_KEY = "user_type"
    }
}

private val SearchCategory.typeId: Int
    get() = when (this) {
        SearchCategory.ALL -> 0
        SearchCategory.VIDEO -> 1
        SearchCategory.USER -> 2
        SearchCategory.LIVE -> 4
        SearchCategory.ARTICLE -> 6
    }

@Module
@InstallIn(SingletonComponent::class)
object SearchModule {
    @Provides
    @Singleton
    fun provideSearchHistoryDb(
        @ApplicationContext context: Context
    ): SearchHistoryDb {
        return Room.databaseBuilder(
            context,
            SearchHistoryDb::class.java,
            "search_history.db"
        ).build()
    }

    @Provides
    fun provideSearchHistoryDao(db: SearchHistoryDb): SearchHistoryDao {
        return db.dao()
    }
}
