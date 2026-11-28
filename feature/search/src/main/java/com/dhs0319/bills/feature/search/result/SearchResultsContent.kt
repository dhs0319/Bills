package com.dhs0319.bills.feature.search.result

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Search_off
import com.composables.icons.materialsymbols.outlinedfilled.Filter_list
import com.dhs0319.bills.core.designsystem.component.AdaptivePagerSlidingTabRow
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCardSkeleton
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.ProvideSharedLiveBadgeAnimation
import com.dhs0319.bills.core.designsystem.component.SlidingTabLayout
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.VideoListCardSkeleton
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SearchArticle
import com.dhs0319.bills.core.model.SearchAuthor
import com.dhs0319.bills.core.model.SearchCategory
import com.dhs0319.bills.core.model.SearchLive
import com.dhs0319.bills.core.model.SearchVideo
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.search.SearchResultsState
import com.dhs0319.bills.feature.search.SearchViewModel
import com.dhs0319.bills.feature.search.filter.SearchFiltersOverlay

private val SearchGridPadding = 12.dp
private val SearchGridColumnSpacing = 8.dp

@Composable
internal fun SearchResultsContent(
    viewModel: SearchViewModel,
    filtersExpanded: Boolean,
    onFiltersExpandedChange: (Boolean) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenArticle: (String, Int) -> Unit
) {
    val categories = SearchCategory.entries
    val pager = rememberPagerState(initialPage = viewModel.category.ordinal) { categories.size }
    val activeCategory = viewModel.category
    val activeResults = viewModel.stateFor(activeCategory)
    val filters = remember(activeResults.filters) { activeResults.filters.filter { it.ops.size > 1 } }
    val suggestionsVisible = viewModel.suggestions.isVisible
    val canExpandFilters = filters.isNotEmpty() && !pager.isScrollInProgress && !suggestionsVisible
    val showFilters = filtersExpanded && canExpandFilters

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { viewModel.selectCategory(categories[it]) }
    }
    LaunchedEffect(filtersExpanded, canExpandFilters) {
        if (filtersExpanded && !canExpandFilters) onFiltersExpandedChange(false)
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AdaptivePagerSlidingTabRow(
                tabs = searchTabLabels,
                pagerState = pager,
                modifier = Modifier.weight(1f),
                layout = SlidingTabLayout.Content
            )
            if (filters.isNotEmpty()) {
                val colors = MaterialTheme.colorScheme
                val filtersActive = showFilters || activeResults.selected.isNotEmpty()
                IconButton(
                    onClick = { onFiltersExpandedChange(!showFilters) },
                    enabled = canExpandFilters,
                    colors = if (filtersActive) {
                        IconButtonDefaults.iconButtonColors(
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer
                        )
                    } else {
                        IconButtonDefaults.iconButtonColors(contentColor = colors.primary)
                    }
                ) {
                    Icon(
                        imageVector = MaterialSymbols.OutlinedFilled.Filter_list,
                        contentDescription = if (showFilters) "收起筛选" else "筛选"
                    )
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val viewportWidth = maxWidth
            val resultsSemantics = if (showFilters) {
                Modifier.clearAndSetSemantics { hideFromAccessibility() }
            } else {
                Modifier
            }
            ProvideSharedLiveBadgeAnimation(enabled = !suggestionsVisible) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize().then(resultsSemantics),
                    key = { categories[it] },
                    userScrollEnabled = !suggestionsVisible && !showFilters
                ) { page ->
                    val category = categories[page]
                    val state = viewModel.stateFor(category)
                    key(state.revision) {
                        SearchResultList(
                            category = category,
                            state = state,
                            viewportWidth = viewportWidth,
                            isActive = category == activeCategory && !suggestionsVisible && !showFilters,
                            onLoadMore = { viewModel.loadMore(category) },
                            onRetry = { viewModel.retry(category) },
                            onAddToWatchLater = viewModel::addToWatchLater,
                            onOpenSpace = onOpenSpace,
                            onOpenVideo = onOpenVideo,
                            onOpenLive = onOpenLive,
                            onOpenArticle = onOpenArticle
                        )
                    }
                }
            }
            SearchFiltersOverlay(
                expanded = showFilters,
                filters = filters,
                selectedMap = activeResults.selected,
                time = activeResults.time,
                modifier = Modifier.matchParentSize(),
                onDismiss = { onFiltersExpandedChange(false) },
                onSelectOption = { filterKey, optionParam, time ->
                    if (showFilters) {
                        viewModel.selectFilterOption(activeCategory, filterKey, optionParam, time)
                    }
                }
            )
        }
    }
}

@Composable
private fun SearchResultList(
    category: SearchCategory,
    state: SearchResultsState,
    viewportWidth: Dp,
    isActive: Boolean,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onAddToWatchLater: (Long) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenArticle: (String, Int) -> Unit
) {
    val grid = rememberLazyGridState()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isTablet = configuration.smallestScreenWidthDp >= 600
    val columns = when {
        isLandscape -> 3
        isTablet -> 2
        else -> 1
    }
    val hasNextPage = state.next.isNotBlank()
    if (isActive && hasNextPage && !state.isLoadingMore && state.error == null && state.items.isNotEmpty()) {
        LaunchedEffect(grid, state.items.size, state.next) {
            val loadMoreIndex = state.items.lastIndex - 2
            snapshotFlow {
                grid.layoutInfo.visibleItemsInfo.any { it.index >= loadMoreIndex }
            }.collect { if (it) onLoadMore() }
        }
    }

    if (state.error == null && !state.isLoading && state.revision > 0 &&
        state.items.isEmpty() && !hasNextPage
    ) {
        PageState(
            icon = MaterialSymbols.Outlined.Search_off,
            title = if (category == SearchCategory.ALL) "没有找到结果" else "没有找到${category.label}"
        )
        return
    }

    val fullWidth = (viewportWidth - SearchGridPadding * 2).coerceAtLeast(0.dp)
    val columnWidth = (fullWidth - SearchGridColumnSpacing * (columns - 1)).coerceAtLeast(0.dp) / columns
    val mixedResults = category == SearchCategory.ALL
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = grid,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = SearchGridPadding, end = SearchGridPadding, top = 4.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(SearchGridColumnSpacing),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (state.items.isEmpty() && (state.isLoading || state.revision == 0)) {
            items(6, contentType = { "skeleton" }) { index ->
                val loadingSemantics = if (index == 0) {
                    Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }
                } else {
                    Modifier
                }
                SearchResultSkeleton(category, columnWidth, isTablet, isLandscape, modifier = loadingSemantics)
            }
        }
        items(
            items = state.items,
            key = { it.key },
            span = { result ->
                val spansRow = mixedResults && result is SearchAuthor
                GridItemSpan(if (spansRow) maxLineSpan else 1)
            },
            contentType = { it::class }
        ) { result ->
            when (result) {
                is SearchVideo -> SearchVideoRow(
                    video = result,
                    cardWidth = columnWidth,
                    onClick = { onOpenVideo(result.target) },
                    onAddToWatchLater = { onAddToWatchLater(result.aid) }
                )
                is SearchAuthor -> SearchAuthorCard(
                    author = result,
                    showPreviews = mixedResults,
                    onClick = { onOpenSpace(SpaceRoute(mid = result.mid, name = result.name)) },
                    onOpenVideo = onOpenVideo
                )
                is SearchLive -> SearchLiveRow(
                    live = result,
                    cardWidth = columnWidth,
                    alignWithVideo = mixedResults,
                    onClick = { onOpenLive(result.route) }
                )
                is SearchArticle -> SearchArticleRow(
                    article = result,
                    cardWidth = columnWidth,
                    alignWithVideo = mixedResults,
                    onClick = { onOpenArticle(result.id.toString(), result.opusType) }
                )
            }
        }
        if (state.isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) { SearchLoadingIndicator() }
        }
        val error = state.error
        if (error != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                StateMessageCard(
                    text = error.inlineMessage ?: "网络连接失败",
                    modifier = Modifier.padding(vertical = 12.dp),
                    isError = true,
                    actionText = "重试",
                    onAction = onRetry
                )
            }
        } else if (state.items.isEmpty() && hasNextPage && !state.isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onLoadMore) { Text("加载更多") }
                }
            }
        }
    }
}

@Composable
private fun SearchResultSkeleton(
    category: SearchCategory,
    cardWidth: Dp,
    isTablet: Boolean,
    isLandscape: Boolean,
    modifier: Modifier = Modifier
) {
    val videoResults = category == SearchCategory.ALL || category == SearchCategory.VIDEO
    Box(modifier) {
        when {
            category == SearchCategory.USER -> SearchAuthorCardSkeleton()
            !isTablet && !isLandscape && videoResults -> {
                VideoListCardSkeleton(Modifier.padding(vertical = 5.dp))
            }
            else -> {
                HorizontalVideoCardSkeleton(
                    cardWidth = cardWidth,
                    isTablet = isTablet,
                    compact = !isTablet && isLandscape,
                    alignCoverToContent = videoResults
                )
            }
        }
    }
}

@Composable
private fun SearchLoadingIndicator() {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

private val SearchCategory.label: String
    get() = when (this) {
        SearchCategory.ALL -> "综合"
        SearchCategory.VIDEO -> "视频"
        SearchCategory.LIVE -> "直播"
        SearchCategory.USER -> "用户"
        SearchCategory.ARTICLE -> "专栏"
    }

private val searchTabLabels = SearchCategory.entries.map { it.label }
