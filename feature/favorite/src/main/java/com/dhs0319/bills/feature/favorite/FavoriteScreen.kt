package com.dhs0319.bills.feature.favorite

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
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
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Bookmarks
import com.composables.icons.materialsymbols.outlined.Folder_open
import com.composables.icons.materialsymbols.outlinedfilled.Add
import com.composables.icons.materialsymbols.outlinedfilled.Search
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.AdaptivePagerSlidingTabRow
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.LoadFailedState
import com.dhs0319.bills.core.designsystem.component.LoginRequiredState
import com.dhs0319.bills.core.designsystem.component.PageLoading
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.favorite.FavoriteFolderPreview
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.feature.favorite.folder.FavoriteFolderList
import com.dhs0319.bills.feature.favorite.item.FavoriteContentList

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FavoriteScreen(
    onBack: () -> Unit,
    onSearch: (FavoriteTab) -> Unit,
    onCreateFolder: () -> Unit,
    onOpenContent: (FavoriteContentTarget) -> Unit,
    onOpenFolder: (FavoriteFolder) -> Unit,
    onLogin: () -> Unit,
    viewModel: FavoriteViewModel = hiltViewModel()
) {
    val loginStateFlow = remember(viewModel) { viewModel.observeIsLoggedIn() }
    val isLoggedIn by loginStateFlow.collectAsStateWithLifecycle(
        initialValue = viewModel.uiState.value.isLoggedIn
    )
    val selectedTabFlow = remember(viewModel) { viewModel.observeSelectedTab() }
    val selectedTab by selectedTabFlow.collectAsStateWithLifecycle(
        initialValue = viewModel.uiState.value.tab
    )
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(actionMessage) {
        actionMessage?.let { message ->
            context.showAppToast(message)
            viewModel.consumeActionMessage()
        }
    }
    val tabs = remember { FavoriteTab.entries.map { it.title } }
    val onLoadMore = remember(viewModel) { viewModel::loadMore }
    val onRemoveContent = remember(viewModel) { viewModel::removeContent }
    val onLoadFolderPreview = remember(viewModel) { viewModel::loadFolderPreview }
    val contentGridState = rememberLazyStaggeredGridState()
    val folderGridState = rememberLazyStaggeredGridState()
    val pagerState = rememberPagerState(
        initialPage = selectedTab.ordinal,
        pageCount = { FavoriteTab.entries.size }
    )
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            viewModel.selectTab(FavoriteTab.entries[page])
        }
    }

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("收藏") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MirroredSymbols.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    if (pagerState.settledPage == FavoriteTab.FOLDER.ordinal) {
                        IconButton(onClick = if (isLoggedIn) onCreateFolder else onLogin) {
                            Icon(MaterialSymbols.OutlinedFilled.Add, contentDescription = "创建收藏夹")
                        }
                    }
                    IconButton(onClick = {
                        if (isLoggedIn) onSearch(FavoriteTab.entries[pagerState.settledPage]) else onLogin()
                    }) {
                        Icon(MaterialSymbols.OutlinedFilled.Search, contentDescription = "搜索收藏")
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
                tabs = tabs,
                pagerState = pagerState
            )

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                if (!isLoggedIn) {
                    LoginRequiredState(
                        description = "登录后，查看你的收藏内容和收藏夹",
                        onLogin = onLogin
                    )
                    return@HorizontalPager
                }

                val tab = FavoriteTab.entries[page]
                val isActive by remember(pagerState, selectedTab, tab) {
                    derivedStateOf { pagerState.isActiveTab(tab, selectedTab) }
                }
                val onRefresh = remember(viewModel, pagerState, tab) {
                    {
                        if (pagerState.isActiveTab(tab, viewModel.uiState.value.tab)) {
                            viewModel.refresh()
                        }
                    }
                }
                when (tab) {
                    FavoriteTab.CONTENT -> {
                        val states = remember(viewModel) { viewModel.observeContentState() }
                        val state by states.collectAsStateWithLifecycle(viewModel.uiState.value.content)
                        BiliPullToRefreshBox(
                            isRefreshing = state.isRefreshing,
                            onRefresh = onRefresh,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            FavoriteContentBody(
                                state = state,
                                isActive = isActive,
                                gridState = contentGridState,
                                onOpenContent = onOpenContent,
                                onRemoveContent = onRemoveContent,
                                onRetry = onRefresh,
                                onLoadMore = onLoadMore
                            )
                        }
                    }
                    FavoriteTab.FOLDER -> {
                        val states = remember(viewModel) { viewModel.observeFolderState() }
                        val state by states.collectAsStateWithLifecycle(viewModel.uiState.value.folder)
                        BiliPullToRefreshBox(
                            isRefreshing = state.isRefreshing,
                            onRefresh = onRefresh,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            FavoriteFolderBody(
                                state = state,
                                isActive = isActive,
                                gridState = folderGridState,
                                onOpenFolder = onOpenFolder,
                                previews = viewModel.folderPreviews,
                                onLoadPreview = onLoadFolderPreview,
                                onRetry = onRefresh
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun PagerState.isActiveTab(tab: FavoriteTab, selectedTab: FavoriteTab): Boolean =
    tab == selectedTab && !isScrollInProgress && settledPage == tab.ordinal

@Composable
private fun FavoriteContentBody(
    state: FavoriteContentUiState,
    isActive: Boolean,
    gridState: LazyStaggeredGridState,
    onOpenContent: (FavoriteContentTarget) -> Unit,
    onRemoveContent: (FavoriteContentItem) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit
) {
    when {
        state.items.isEmpty() && state.isRefreshing -> Unit

        state.items.isEmpty() && (state.isLoading || (!state.hasLoaded && state.errorMessage == null)) -> PageLoading()

        state.items.isEmpty() && state.errorMessage != null -> {
            LoadFailedState(onRetry, description = state.errorMessage.ifBlank { "加载收藏失败" })
        }

        state.items.isEmpty() -> {
            PageState(
                icon = MaterialSymbols.Outlined.Bookmarks,
                title = "暂无收藏内容",
                description = "收藏喜欢的内容，方便下次找到"
            )
        }

        else -> {
            FavoriteContentList(
                items = state.items,
                isLoadingMore = state.isLoadingMore,
                errorMessage = state.errorMessage,
                errorOnLoadMore = state.errorOnLoadMore,
                hasMore = state.hasMore,
                canLoadMore = state.canLoadMore && isActive,
                onLoadMore = onLoadMore,
                onRetry = if (state.errorOnLoadMore) onLoadMore else onRetry,
                onOpenContent = onOpenContent,
                onRemoveContent = onRemoveContent,
                gridState = gridState
            )
        }
    }
}

@Composable
private fun FavoriteFolderBody(
    state: FavoriteFolderUiState,
    isActive: Boolean,
    gridState: LazyStaggeredGridState,
    onOpenFolder: (FavoriteFolder) -> Unit,
    previews: Map<Long, List<FavoriteFolderPreview>>,
    onLoadPreview: suspend (Long, Int) -> Unit,
    onRetry: () -> Unit
) {
    when {
        state.folders.isEmpty() && state.isRefreshing -> Unit

        state.folders.isEmpty() && (state.isLoading || (!state.hasLoaded && state.errorMessage == null)) -> PageLoading()

        state.folders.isEmpty() && state.errorMessage != null -> {
            LoadFailedState(onRetry, description = state.errorMessage.ifBlank { "加载收藏失败" })
        }

        state.folders.isEmpty() -> {
            PageState(
                icon = MaterialSymbols.Outlined.Folder_open,
                title = "暂无收藏夹",
                description = "创建收藏夹，整理你喜欢的内容"
            )
        }

        else -> {
            FavoriteFolderList(
                folders = state.folders,
                previews = previews,
                previewGeneration = state.previewGeneration,
                isActive = isActive && !state.isRefreshing,
                gridState = gridState,
                onLoadPreview = onLoadPreview,
                onOpenFolder = onOpenFolder
            )
        }
    }
}
