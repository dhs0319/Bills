package com.dhs0319.bills.feature.history.watchlater

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Cloud_off
import com.composables.icons.materialsymbols.outlined.Delete
import com.composables.icons.materialsymbols.outlined.Play_circle
import com.composables.icons.materialsymbols.outlined.Playlist_play
import com.composables.icons.materialsymbols.outlined.Schedule
import com.composables.icons.materialsymbols.outlined.Subtitles
import com.composables.icons.materialsymbols.outlinedfilled.More_vert
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.component.AdaptiveMediaGrid
import com.dhs0319.bills.core.designsystem.component.AdaptivePagerSlidingTabRow
import com.dhs0319.bills.core.designsystem.component.BiliPullToRefreshBox
import com.dhs0319.bills.core.designsystem.component.CollapsingTopBarScaffold
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCard
import com.dhs0319.bills.core.designsystem.component.HorizontalVideoCardSkeleton
import com.dhs0319.bills.core.designsystem.component.SortDropdownMenu
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.LoginRequiredState
import com.dhs0319.bills.core.designsystem.component.PageState
import com.dhs0319.bills.core.designsystem.component.UploaderBadge
import com.dhs0319.bills.core.designsystem.component.pageBackgroundTopBarColors
import com.dhs0319.bills.core.designsystem.component.rememberHorizontalVideoCardColumnCount
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.WatchLaterItem
import com.dhs0319.bills.core.model.WatchLaterPage
import com.dhs0319.bills.core.model.WatchLaterTab
import com.dhs0319.bills.feature.history.component.HistoryGridSpacing
import com.dhs0319.bills.feature.history.component.LOAD_MORE_SKELETON_COUNT
import com.dhs0319.bills.feature.history.component.formatVideoDuration
import com.dhs0319.bills.feature.history.component.historyCardWidth

private val PendingPage = WatchLaterPageState(isLoading = true)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun WatchLaterScreen(
    onBack: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onPlayAll: (WatchLaterTab, Boolean, WatchLaterPage) -> Unit,
    onLogin: () -> Unit,
    viewModel: WatchLaterViewModel = hiltViewModel()
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle()
    val asc by remember(state) { derivedStateOf { state.value.key.asc } }
    val loggedIn by remember(state) { derivedStateOf { state.value.isLoggedIn } }
    val selectedTab by remember(state) { derivedStateOf { state.value.key.tab } }
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(actionMessage) {
        actionMessage?.let { message ->
            context.showAppToast(message)
            viewModel.consumeActionMessage()
        }
    }
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val columns = rememberHorizontalVideoCardColumnCount()
    val tabs = remember { WatchLaterTab.entries.map { it.title } }
    val pagerState = rememberPagerState(
        initialPage = remember(viewModel) { state.value.key.tab.ordinal },
        pageCount = { WatchLaterTab.entries.size }
    )
    val gridStates = key(asc) {
        WatchLaterTab.entries.map { rememberLazyStaggeredGridState() }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage to pagerState.settledPage }.collect { (current, settled) ->
            if (current != settled) viewModel.prepareTab(WatchLaterTab.entries[current])
            else viewModel.selectTab(WatchLaterTab.entries[settled])
        }
    }

    CollapsingTopBarScaffold(
        topBar = { scrollBehavior ->
            TopAppBar(
                title = { Text("稍后再看") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = MirroredSymbols.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                actions = {
                    SortDropdownMenu(
                        options = remember { listOf(false, true) },
                        selectedOption = asc,
                        optionLabel = { if (it) "最早添加" else "最新添加" },
                        title = if (asc) "最早添加" else "最近添加",
                        onSelect = { ascending ->
                            if (pagerState.isSettledOn(state.value.key.tab)) viewModel.selectSort(ascending)
                        },
                        modifier = Modifier.padding(end = 4.dp),
                        enabled = loggedIn
                    )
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
                pagerState = pagerState,
                onPageRequested = { viewModel.prepareTab(WatchLaterTab.entries[it]) }
            )

            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                val cardWidth = historyCardWidth(maxWidth, columns)
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                    val tab = WatchLaterTab.entries[page]
                    val pageKey = remember(tab, asc) { WatchLaterKey(tab, asc) }
                    val pageState by remember(state, pageKey) {
                        derivedStateOf { state.value.pages[pageKey] ?: PendingPage }
                    }
                    WatchLaterPage(
                        tab = tab,
                        pageState = pageState,
                        isLoggedIn = loggedIn,
                        selected = selectedTab == tab,
                        pagerState = pagerState,
                        gridState = gridStates[page],
                        columns = columns,
                        cardWidth = cardWidth,
                        isTablet = isTablet,
                        viewModel = viewModel,
                        onLogin = onLogin,
                        onOpenVideo = onOpenVideo
                    )
                }
                WatchLaterPlayAllButton(state, pagerState, onPlayAll)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun PagerState.isSettledOn(tab: WatchLaterTab): Boolean =
    !isScrollInProgress && settledPage == tab.ordinal

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxScope.WatchLaterPlayAllButton(
    state: State<WatchLaterUiState>,
    pagerState: PagerState,
    onPlayAll: (WatchLaterTab, Boolean, WatchLaterPage) -> Unit
) {
    val visible by remember(state) { derivedStateOf { state.value.playablePage != null } }
    if (!visible) return
    ExtendedFloatingActionButton(
        onClick = {
            // 仅在点击时检查切页状态，避免边缘回弹时反复移除和创建按钮。
            val current = state.value
            val page = current.playablePage
            if (page != null && pagerState.isSettledOn(current.key.tab)) {
                onPlayAll(current.key.tab, current.key.asc, page)
            }
        },
        modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp),
        icon = { Icon(MaterialSymbols.Outlined.Playlist_play, contentDescription = "播放全部") },
        text = { Text("播放全部") }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchLaterPage(
    tab: WatchLaterTab,
    pageState: WatchLaterPageState,
    isLoggedIn: Boolean,
    selected: Boolean,
    pagerState: PagerState,
    gridState: LazyStaggeredGridState,
    columns: Int,
    cardWidth: Dp,
    isTablet: Boolean,
    viewModel: WatchLaterViewModel,
    onLogin: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit
) {
    val isActivePage = selected && pagerState.isSettledOn(tab)
    val onRefresh = remember(viewModel, pagerState, tab) {
        {
            if (pagerState.isSettledOn(tab) && viewModel.uiState.value.key.tab == tab) {
                viewModel.refresh()
            }
        }
    }
    val onLoadMore = remember(viewModel, tab) { { viewModel.loadMore(tab) } }
    val onRemoveItem = remember(viewModel) { viewModel::removeItem }

    if (!isLoggedIn) {
        LoginRequiredState(
            description = "登录后，查看你保存的待看视频",
            onLogin = onLogin
        )
        return
    }

    if (pageState.items.isEmpty() && !pageState.isLoading) {
        BiliPullToRefreshBox(
            isRefreshing = false,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            val hasError = pageState.errorMessage != null
            PageState(
                icon = if (hasError) MaterialSymbols.Outlined.Cloud_off else MaterialSymbols.Outlined.Schedule,
                title = when {
                    hasError -> "加载失败"
                    tab == WatchLaterTab.UNFINISHED -> "暂无未看完的内容"
                    else -> "暂无稍后再看内容"
                },
                description = if (hasError) {
                    pageState.errorMessage.orEmpty().ifBlank { "加载稍后再看失败" }
                } else {
                    "将感兴趣的视频加入稍后再看，留待有空时观看"
                },
                actionText = if (hasError) "重新加载" else null,
                onAction = if (hasError) onRefresh else null
            )
        }
        return
    }

    AdaptiveMediaGrid(
        items = pageState.items,
        isRefreshing = pageState.isLoading,
        isLoadingMore = pageState.isLoadingMore,
        onRefresh = onRefresh,
        onLoadMore = onLoadMore,
        modifier = Modifier.fillMaxSize(),
        state = gridState,
        columns = columns,
        horizontalSpacing = HistoryGridSpacing,
        contentPadding = PaddingValues(start = HistoryGridSpacing, end = HistoryGridSpacing, bottom = 88.dp),
        loadMoreEnabled = pageState.canLoadMore &&
            pageState.errorMessage == null && isActivePage,
        prefetchRows = 2,
        loadMoreError = pageState.errorMessage
            ?.takeIf { pageState.errorOnLoadMore }
            ?.ifBlank { "加载稍后再看失败" },
        onRetryLoadMore = onLoadMore,
        errorMessage = pageState.errorMessage
            ?.takeIf { !pageState.errorOnLoadMore }
            ?.ifBlank { "加载稍后再看失败" },
        errorContent = { message ->
            StateMessageCard(
                text = message.ifBlank { "加载稍后再看失败" },
                isError = true,
                actionText = "重试",
                onAction = onRefresh
            )
        },
        endReached = pageState.items.isNotEmpty() && !pageState.hasMore &&
            !pageState.isLoading && pageState.errorMessage == null,
        key = { _, item -> item.key },
        contentType = { _, item -> item.cardType },
        isFullLine = WatchLaterItem::isSectionDivider,
        loadingPlaceholderCount = columns * 8,
        loadingContent = {
            HorizontalVideoCardSkeleton(isTablet = isTablet, cardWidth = cardWidth)
        },
        loadMoreContent = {
            WatchLaterLoadingRows(columns, isTablet, cardWidth)
        }
    ) { item ->
        if (item.isSectionDivider) {
            WatchLaterSectionDivider(item.title)
            return@AdaptiveMediaGrid
        }
        WatchLaterItemCard(
            item = item,
            isTablet = isTablet,
            cardWidth = cardWidth,
            onDelete = if (item.aid > 0L) {
                { onRemoveItem(item) }
            } else null,
            onClick = {
                item.target?.let(onOpenVideo)
            }
        )
    }
}

@Composable
private fun WatchLaterSectionDivider(title: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(Modifier.weight(1f))
        Text(
            text = title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(Modifier.weight(1f))
    }
}

@Composable
private fun WatchLaterLoadingRows(columns: Int, isTablet: Boolean, cardWidth: Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(HistoryGridSpacing)) {
        repeat(LOAD_MORE_SKELETON_COUNT) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HistoryGridSpacing)
            ) {
                repeat(columns) {
                    HorizontalVideoCardSkeleton(
                        modifier = Modifier.weight(1f),
                        cardWidth = cardWidth,
                        isTablet = isTablet
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchLaterItemCard(
    item: WatchLaterItem,
    isTablet: Boolean,
    cardWidth: Dp,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (!item.isOpenable) {
        Card(
            modifier = modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                onDelete?.let { WatchLaterMoreMenu(onDelete = it) }
            }
        }
        return
    }

    val viewText = item.viewText
    val danmakuText = item.danmakuText
    val progress = remember(item.progressSec, item.durationSec) {
        watchLaterProgress(item.progressSec, item.durationSec)
    }
    val duration = progress?.timeText ?: remember(item.durationSec) {
        item.durationSec?.takeIf { it > 0L }?.let(::formatVideoDuration)
    }

    HorizontalVideoCard(
        title = item.title,
        coverUrl = item.cover,
        coverCrossfade = false,
        durationText = duration,
        onClick = onClick,
        cardWidth = cardWidth,
        modifier = modifier,
        isTablet = isTablet,
        coverOverlay = { _ ->
            item.badge?.let { label ->
                Text(
                    text = label,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(5.dp)
                        .background(Color.Black.copy(alpha = 0.68f), MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        coverBottomContent = progress?.fraction?.let { fraction ->
            {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                )
            }
        }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            item.ownerName?.let { name ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    UploaderBadge()
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (viewText != null || danmakuText != null || onDelete != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (viewText != null || danmakuText != null) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            viewText?.let { text ->
                                Icon(
                                    imageVector = MaterialSymbols.Outlined.Play_circle,
                                    contentDescription = "播放量",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = text,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .padding(start = 3.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            danmakuText?.let { text ->
                                Icon(
                                    imageVector = MaterialSymbols.Outlined.Subtitles,
                                    contentDescription = "弹幕数",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = if (viewText != null) 8.dp else 0.dp)
                                        .size(15.dp)
                                )
                                Text(
                                    text = text,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .padding(start = 3.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    onDelete?.let { WatchLaterMoreMenu(onDelete = it) }
                }
            }
        }
    }
}

@Composable
private fun WatchLaterMoreMenu(onDelete: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(24.dp)
        ) {
            Icon(
                imageVector = MaterialSymbols.OutlinedFilled.More_vert,
                contentDescription = "更多操作",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("删除") },
                leadingIcon = { Icon(MaterialSymbols.Outlined.Delete, contentDescription = null) },
                onClick = {
                    expanded = false
                    onDelete()
                }
            )
        }
    }
}
