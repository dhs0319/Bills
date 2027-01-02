package com.dhs0319.bills.feature.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Cloud_off
import com.composables.icons.materialsymbols.outlined.History
import com.composables.icons.materialsymbols.outlinedfilled.Search
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.AdaptivePagerSlidingTabRow
import com.dhs0319.bills.core.designsystem.component.SlidingTabLayout
import com.dhs0319.bills.core.designsystem.component.AdaptiveMediaGrid
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.LoginRequiredState
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCardSkeleton
import com.dhs0319.bills.core.designsystem.component.ProvideSharedLiveBadgeAnimation
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.designsystem.component.rememberHorizontalVideoCardColumnCount
import com.dhs0319.bills.core.model.HistoryTab
import com.dhs0319.bills.core.model.HistoryTarget
import com.dhs0319.bills.feature.history.component.HistoryGridPadding
import com.dhs0319.bills.feature.history.component.HistoryGridSpacing
import com.dhs0319.bills.feature.history.component.HistoryItemCard
import com.dhs0319.bills.feature.history.component.historyCardWidth

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onSearch: (HistoryTab) -> Unit,
    onOpenHistoryTarget: (HistoryTarget?) -> Unit,
    onLogin: () -> Unit,
    viewModel: HistoryViewModel = hiltViewModel()
) {
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(actionMessage) {
        actionMessage?.let { message ->
            context.showAppToast(message)
            viewModel.consumeActionMessage()
        }
    }

    val pagerState = rememberPagerState(
        initialPage = HistoryTab.ALL.ordinal,
        pageCount = { HistoryTab.entries.size }
    )
    val tabTitles = remember { HistoryTab.entries.map { it.title } }
    val gridStates = HistoryTab.entries.map {
        rememberLazyStaggeredGridState()
    }
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val columns = rememberHorizontalVideoCardColumnCount()
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            viewModel.selectTab(HistoryTab.entries[page])
        }
    }
    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("历史记录") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MirroredSymbols.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (viewModel.uiState.value.isLoggedIn) {
                            onSearch(HistoryTab.entries[pagerState.settledPage])
                        } else {
                            onLogin()
                        }
                    }) {
                        Icon(
                            imageVector = MaterialSymbols.OutlinedFilled.Search,
                            contentDescription = "搜索历史记录"
                        )
                    }
                },
                colors = pageBackgroundTopBarColors(),
                scrollBehavior = scrollBehavior
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AdaptivePagerSlidingTabRow(
                tabs = tabTitles,
                pagerState = pagerState,
                layout = SlidingTabLayout.Equal
            )

            BoxWithConstraints(Modifier.weight(1f).fillMaxSize()) {
                val cardWidth = historyCardWidth(maxWidth, columns)
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                    HistoryPage(
                        tab = HistoryTab.entries[page],
                        pagerState = pagerState,
                        gridState = gridStates[page],
                        columns = columns,
                        cardWidth = cardWidth,
                        isTablet = isTablet,
                        viewModel = viewModel,
                        onLogin = onLogin,
                        onOpenHistoryTarget = onOpenHistoryTarget
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryPage(
    tab: HistoryTab,
    pagerState: PagerState,
    gridState: LazyStaggeredGridState,
    columns: Int,
    cardWidth: Dp,
    isTablet: Boolean,
    viewModel: HistoryViewModel,
    onLogin: () -> Unit,
    onOpenHistoryTarget: (HistoryTarget?) -> Unit
) {
    val pageStates = remember(viewModel, tab) { viewModel.observeTab(tab) }
    val pageState by pageStates.collectAsStateWithLifecycle(
        initialValue = viewModel.previewState(tab)
    )
    val isActivePage by remember(pagerState, tab) {
        derivedStateOf {
            !pagerState.isScrollInProgress && tab.ordinal == pagerState.settledPage
        }
    }

    if (!pageState.isLoggedIn) {
        LoginRequiredState(
            description = "登录后，查看你的观看历史",
            onLogin = onLogin
        )
        return
    }

    if (pageState.items.isEmpty() && !pageState.isLoading && !pageState.isRefreshing) {
        BiliPullToRefreshBox(
            isRefreshing = false,
            onRefresh = { if (isActivePage) viewModel.refresh() },
            modifier = Modifier.fillMaxSize()
        ) {
            val hasError = pageState.errorMessage != null
            PageState(
                icon = if (hasError) MaterialSymbols.Outlined.Cloud_off else MaterialSymbols.Outlined.History,
                title = when {
                    hasError -> "加载失败"
                    tab == HistoryTab.ALL -> "暂无观看历史"
                    else -> "暂无${tab.title}历史"
                },
                description = if (hasError) {
                    pageState.errorMessage.orEmpty().ifBlank { "加载历史记录失败" }
                } else {
                    "你看过的内容会显示在这里"
                },
                actionText = if (hasError) "重新加载" else null,
                onAction = if (hasError) ({ if (isActivePage) viewModel.refresh() }) else null
            )
        }
        return
    }

    ProvideSharedLiveBadgeAnimation {
        AdaptiveMediaGrid(
            items = pageState.items,
            isRefreshing = pageState.isRefreshing || pageState.isLoading,
            isLoadingMore = pageState.isLoadingMore,
            onRefresh = {
                if (isActivePage) viewModel.refresh()
            },
            onLoadMore = viewModel::loadMore,
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            columns = columns,
            horizontalSpacing = HistoryGridSpacing,
            contentPadding = HistoryGridPadding,
            loadMoreEnabled = pageState.canLoadMore &&
                pageState.errorMessage == null && isActivePage,
            prefetchScreens = 1,
            loadMoreError = pageState.errorMessage?.takeIf { pageState.errorOnLoadMore },
            onRetryLoadMore = viewModel::loadMore,
            errorMessage = pageState.errorMessage?.takeIf { !pageState.errorOnLoadMore },
            errorContent = { message ->
                StateMessageCard(
                    text = message,
                    isError = true,
                    actionText = "重试",
                    onAction = viewModel::refresh,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
            },
            endReached = pageState.items.isNotEmpty() && !pageState.hasMore,
            key = { _, item -> item.key },
            contentType = { _, item -> item.type },
            loadingPlaceholderCount = columns * 8,
            loadingContent = {
                HorizontalVideoCardSkeleton(isTablet = isTablet, cardWidth = cardWidth)
            }
        ) { item ->
            HistoryItemCard(
                item = item,
                cardWidth = cardWidth,
                isTablet = isTablet,
                onClick = { onOpenHistoryTarget(item.target) },
                onDelete = { viewModel.deleteItem(item) }
            )
        }
    }
}
