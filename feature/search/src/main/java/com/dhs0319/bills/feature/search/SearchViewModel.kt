package com.dhs0319.bills.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.common.network.isNetworkConnectionFailure
import com.dhs0319.bills.core.history.WatchLaterRepository
import com.dhs0319.bills.core.model.SearchCategory
import com.dhs0319.bills.core.model.SearchDefaultWord
import com.dhs0319.bills.core.model.SearchFilter
import com.dhs0319.bills.core.model.SearchOp
import com.dhs0319.bills.core.model.SearchOrder
import com.dhs0319.bills.core.model.SearchReq
import com.dhs0319.bills.core.model.SearchTime
import com.dhs0319.bills.core.model.SearchResult
import com.dhs0319.bills.core.search.SearchLandingRepository
import com.dhs0319.bills.core.search.SearchRepository
import com.dhs0319.bills.feature.search.landing.SearchLandingUiState
import com.dhs0319.bills.feature.search.navigation.SEARCH_DEFAULT_SHOW_ARG
import com.dhs0319.bills.feature.search.navigation.SEARCH_DEFAULT_WORD_ARG
import com.dhs0319.bills.feature.search.navigation.SEARCH_KEYWORD_ARG
import com.dhs0319.bills.feature.search.suggestion.SearchSuggestionsState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repo: SearchRepository,
    private val landingRepo: SearchLandingRepository,
    private val watchLaterRepository: WatchLaterRepository,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val initialKeyword = savedStateHandle.get<String>(SEARCH_KEYWORD_ARG).orEmpty()

    var defaultWord by mutableStateOf(
        SearchDefaultWord(
            show = savedStateHandle.get<String>(SEARCH_DEFAULT_SHOW_ARG).orEmpty(),
            word = savedStateHandle.get<String>(SEARCH_DEFAULT_WORD_ARG).orEmpty()
        ).takeIf { it.display.isNotBlank() }
    )
        private set

    var input by mutableStateOf("")
        private set

    var keyword by mutableStateOf("")
        private set

    internal var category by mutableStateOf(SearchCategory.ALL)
        private set

    internal val suggestions = SearchSuggestionsState(viewModelScope, repo::suggest)

    internal var landingState by mutableStateOf(SearchLandingUiState())
        private set
    private var landingInitialized = false

    val histories = repo.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val initialResults = SearchCategory.entries.associateWith { category ->
        SearchResultsState(filters = repo.filtersFor(category))
    }
    private val results = mutableStateMapOf<SearchCategory, SearchResultsState>()
    private val jobs = mutableMapOf<SearchCategory, Job>()
    private val seenResultKeys = mutableMapOf<SearchCategory, MutableSet<String>>()
    private val addingToWatchLater = mutableSetOf<Long>()
    private val watchLaterMessages = Channel<String>(Channel.BUFFERED)
    internal val watchLaterFeedback = watchLaterMessages.receiveAsFlow()
    private var searchId = ""

    init {
        if (initialKeyword.isBlank()) {
            initializeLanding()
        } else {
            submitSearch(initialKeyword)
        }
    }

    private fun initializeLanding() {
        if (landingInitialized) return
        landingInitialized = true
        if (defaultWord == null) loadDefaultWord()
        loadLanding()
    }

    private fun loadDefaultWord() {
        viewModelScope.launch {
            try {
                defaultWord = repo.defaultWord()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "搜索默认推荐词加载失败" }
            }
        }
    }

    fun loadLanding(forceRefresh: Boolean = false) {
        if (landingState.isLoading || landingState.isRefreshingDiscovery) return
        landingState = landingState.copy(
            isLoading = true,
            trendingError = null,
            discoveryError = null
        )
        viewModelScope.launch {
            try {
                val data = landingRepo.load(forceRefresh)
                landingState = landingState.copy(
                    trending = data.trending,
                    discovery = data.discovery,
                    discoveryError = null,
                    isLoading = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "搜索首页加载失败" }
                landingState = landingState.copy(
                    trendingError = e.toSearchLoadError("热搜加载失败，请重试"),
                    discoveryError = e.toSearchLoadError("搜索发现加载失败，请重试"),
                    isLoading = false
                )
            }
        }
    }

    fun refreshDiscovery() {
        if (landingState.isLoading || landingState.isRefreshingDiscovery) return
        landingState = landingState.copy(isRefreshingDiscovery = true, discoveryError = null)
        viewModelScope.launch {
            try {
                val discovery = landingRepo.refreshDiscovery()
                landingState = landingState.copy(
                    discovery = discovery,
                    isRefreshingDiscovery = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "搜索发现刷新失败" }
                landingState = landingState.copy(
                    discoveryError = e.toSearchLoadError("刷新失败，请重试"),
                    isRefreshingDiscovery = false
                )
            }
        }
    }

    internal fun stateFor(category: SearchCategory): SearchResultsState =
        results[category] ?: initialResults.getValue(category)

    internal fun selectCategory(category: SearchCategory) {
        if (keyword.isBlank()) return
        this.category = category
        if (category !in results) fetch(category)
    }

    fun updateInput(value: String) {
        input = value
        suggestions.update(value)
        if (value.isBlank()) {
            clearSearchState()
            initializeLanding()
        }
    }

    fun showInputSuggestions() {
        suggestions.update(input)
    }

    fun submitSearch(value: String = input) {
        val query = value.ifBlank { defaultWord?.keyword.orEmpty() }.trim()
        input = query
        suggestions.clear()
        if (query.isEmpty()) {
            clearSearchState()
            initializeLanding()
            return
        }
        if (query != keyword) {
            clearSearchState()
            keyword = query
        } else if (stateFor(category).isLoading) {
            return
        }
        fetch(category)
        viewModelScope.launch {
            try {
                repo.recordHistory(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "搜索历史保存失败" }
            }
        }
    }

    fun deleteHistory(keyword: String) {
        viewModelScope.launch {
            repo.deleteHistory(keyword)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repo.clearHistory()
        }
    }

    internal fun addToWatchLater(aid: Long) {
        if (!addingToWatchLater.add(aid)) return
        viewModelScope.launch {
            val message = try {
                watchLaterRepository.addVideo(aid)
                "已加入稍后再看"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, e) { "加入稍后再看失败" }
                e.message?.takeIf(String::isNotBlank) ?: "加入稍后再看失败"
            } finally {
                addingToWatchLater.remove(aid)
            }
            watchLaterMessages.send(message)
        }
    }

    internal fun selectFilterOption(
        category: SearchCategory,
        filterKey: String,
        optionParam: String,
        customTime: SearchTime?
    ) {
        if (keyword.isBlank() || this.category != category) return
        val current = stateFor(category)
        val filter = current.filters.firstOrNull { it.key == filterKey } ?: return
        val option = filter.ops.firstOrNull { it.param == optionParam } ?: return
        val customTimeOption = filter.customTimeOption
        val selectingCustomTime = option == customTimeOption
        if (selectingCustomTime && customTime?.isActive != true) return

        val picked = current.selected[filterKey].orEmpty()
        val next = when {
            selectingCustomTime -> setOf(optionParam)
            option.isDefault -> emptySet()
            filter.isSortFilter -> setOf(optionParam)
            optionParam in picked -> picked - optionParam
            filter.single || customTimeOption != null -> setOf(optionParam)
            else -> picked + optionParam
        }
        val selection = if (next.isEmpty()) current.selected - filterKey else current.selected + (filterKey to next)
        val selected = current.filters.validSelection(selection)
        val nextTime = if (selectingCustomTime) customTime else current.time
        val time = nextTime.takeIf { current.filters.hasCustomTime(selected) } ?: SearchTime()
        if (selected == current.selected && time == current.time) return
        fetch(category, current = current.copy(selected = selected, time = time))
    }

    fun consumeBack(): Boolean {
        if (suggestions.isVisible) {
            suggestions.clear()
            input = keyword
            return true
        }
        if (keyword.isBlank() || initialKeyword.isNotBlank()) return false
        clearSearchState()
        input = ""
        return true
    }

    internal fun retry(category: SearchCategory) {
        val current = stateFor(category)
        fetch(category, append = current.next.isNotBlank(), current = current)
    }

    internal fun loadMore(category: SearchCategory) {
        val current = stateFor(category)
        if (this.category != category || current.next.isBlank() || current.isLoading || current.isLoadingMore) return
        fetch(category, append = true, current = current)
    }

    private fun fetch(
        category: SearchCategory,
        append: Boolean = false,
        current: SearchResultsState = stateFor(category)
    ) {
        if (keyword.isBlank()) return
        jobs.remove(category)?.cancel()
        val loading = if (append) {
            current.copy(isLoadingMore = true, error = null)
        } else {
            seenResultKeys.remove(category)
            current.copy(
                items = emptyList(),
                next = "",
                consumedCursors = emptySet(),
                revision = current.revision + 1,
                isLoading = true,
                isLoadingMore = false,
                error = null
            )
        }
        results[category] = loading
        val request = SearchReq(
            keyword = keyword,
            next = loading.next,
            order = SearchOrder.fromParam(loading.selected[SEARCH_SORT_KEY]?.firstOrNull()),
            filterMap = loading.selected.mapValues { (_, params) -> params.joinToString(",") },
            time = loading.time,
            category = category,
            fromSearchId = searchId
        )
        jobs[category] = viewModelScope.launch {
            try {
                val page = repo.search(request)
                ensureActive()
                val filters = page.filters.takeIf { it.isNotEmpty() && it != loading.filters } ?: loading.filters
                val filtersChanged = filters !== loading.filters
                val selected = if (filtersChanged) filters.validSelection(loading.selected) else loading.selected
                val time = if (filtersChanged && !filters.hasCustomTime(selected)) SearchTime() else loading.time
                val consumed = loading.consumedCursors + request.next
                val keys = seenResultKeys.getOrPut(category) { hashSetOf() }
                val additions = page.results.filter { keys.add(it.key) }
                results[category] = loading.copy(
                    items = when {
                        loading.items.isEmpty() -> additions
                        additions.isEmpty() -> loading.items
                        else -> loading.items + additions
                    },
                    next = page.next.takeUnless { it in consumed }.orEmpty(),
                    consumedCursors = consumed,
                    filters = filters,
                    selected = selected,
                    time = time,
                    isLoading = false,
                    isLoadingMore = false
                )
                if (category == SearchCategory.ALL && !append) {
                    searchId = page.searchId
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                Logger.e(TAG, e) { "搜索结果加载失败" }
                results[category] = loading.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    error = e.toSearchLoadError(e.message.orEmpty().ifBlank { "搜索结果加载失败" })
                )
            }
        }
    }

    private fun clearSearchState() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        seenResultKeys.clear()
        results.clear()
        keyword = ""
        category = SearchCategory.ALL
        searchId = ""
    }

    private companion object {
        const val TAG = "SearchViewModel"
    }
}

internal const val SEARCH_SORT_KEY = "sort"

internal val SearchFilter.isSortFilter: Boolean
    get() = key == SEARCH_SORT_KEY || key == "category_sort" || key == "user_sort"

internal val SearchFilter.customTimeOption: SearchOp?
    get() = ops.firstOrNull { option ->
        option.param == "time_customized" || option.label == "time_customized" ||
            (key == "since" && option.param == "custom")
    }

internal data class SearchResultsState(
    val items: List<SearchResult> = emptyList(),
    val next: String = "",
    val consumedCursors: Set<String> = emptySet(),
    val filters: List<SearchFilter> = emptyList(),
    val selected: Map<String, Set<String>> = emptyMap(),
    val time: SearchTime = SearchTime(),
    val revision: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: SearchLoadError? = null
)

private fun List<SearchFilter>.validSelection(selection: Map<String, Set<String>>): Map<String, Set<String>> {
    if (selection.isEmpty()) return selection
    return buildMap {
        for (filter in this@validSelection) {
            val picked = selection[filter.key] ?: continue
            if (picked.isEmpty()) continue
            val customTimeOption = filter.customTimeOption
            val single = filter.single || filter.isSortFilter || customTimeOption != null
            val valid = buildSet {
                for (option in filter.ops) {
                    if (option.param !in picked || (option.isDefault && option != customTimeOption)) continue
                    add(option.param)
                    if (single || size == picked.size) break
                }
            }
            if (valid.isNotEmpty()) put(filter.key, valid)
        }
    }
}

private fun List<SearchFilter>.hasCustomTime(selection: Map<String, Set<String>>): Boolean =
    selection.isNotEmpty() && any { filter ->
        val picked = selection[filter.key]?.singleOrNull()
        picked != null && picked == filter.customTimeOption?.param
    }

internal data class SearchLoadError(val inlineMessage: String?)

private fun Exception.toSearchLoadError(message: String): SearchLoadError =
    SearchLoadError(message.takeUnless { isNetworkConnectionFailure() })
