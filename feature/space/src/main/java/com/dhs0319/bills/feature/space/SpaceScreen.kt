package com.dhs0319.bills.feature.space

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.rememberHorizontalVideoCardColumnCount
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations
import com.dhs0319.bills.core.designsystem.theme.LocalAppFontScale
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpacePlaylist
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.space.archive.SpaceOpusCard
import com.dhs0319.bills.feature.space.archive.SpaceVideoCard
import com.dhs0319.bills.feature.space.dynamic.SpaceDynamicCard
import com.dhs0319.bills.feature.space.header.AvatarOverlap
import com.dhs0319.bills.feature.space.header.BannerGap
import com.dhs0319.bills.feature.space.header.SpaceBanner
import com.dhs0319.bills.feature.space.header.SpaceBannerScrim
import com.dhs0319.bills.feature.space.header.SpaceProfilePanel
import com.dhs0319.bills.feature.space.header.SpaceTopBar
import com.dhs0319.bills.feature.space.header.ToolbarHeight
import com.dhs0319.bills.feature.space.header.rememberBannerScroll
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TabsIndex = 1
private const val InstantReturnScreens = 3
private const val LoadingDelayMs = 150L

@Composable
fun SpaceScreen(
    onBack: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onPlayAll: (SpacePlaylist) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onOpenDynamic: (String) -> Unit = {},
    onOpenLive: (LiveRoute) -> Unit = {},
    onOpenIm: ((Long, String, String?) -> Unit)? = null,
    onOpenRelation: (Long, Int) -> Unit = { _, _ -> },
    viewModel: SpaceViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.cancelPlaylist() }
    val context = LocalContext.current
    LaunchedEffect(state.actionMessage) {
        state.actionMessage?.let {
            context.showAppToast(it)
            viewModel.consumeMessage()
        }
    }
    SpaceContent(
        state, onBack, onOpenVideo, onOpenDynamic, onOpenLive, onOpenIm, onOpenRelation,
        onPlayAll = { viewModel.playAll(onPlayAll) },
        onOpenSpace = onOpenSpace,
        onSelectSection = viewModel::selectSection,
        onSelectOrder = viewModel::selectOrder,
        onToggleCollectionOrder = viewModel::toggleCollectionOrder,
        onSelectCategory = viewModel::selectCategory,
        onLoadCollections = viewModel::loadCollections,
        onToggleFollow = viewModel::toggleFollow,
        onToggleBlock = viewModel::toggleBlock,
        onRetry = viewModel::retry,
        onLoadMore = viewModel::loadMore
    )
}

@Composable
internal fun SpaceContent(
    state: SpaceUiState,
    onBack: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenDynamic: (String) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenIm: ((Long, String, String?) -> Unit)?,
    onOpenRelation: (Long, Int) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onPlayAll: () -> Unit,
    onSelectSection: (SpaceSection) -> Unit,
    onSelectOrder: (String) -> Unit,
    onToggleCollectionOrder: () -> Unit,
    onSelectCategory: (SpaceCategory) -> Unit,
    onLoadCollections: () -> Unit,
    onToggleFollow: () -> Unit,
    onToggleBlock: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit
) {
    val grid = rememberLazyStaggeredGridState()
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val side = maxOf(safe.calculateLeftPadding(direction), safe.calculateRightPadding(direction))
    val bar = safe.calculateTopPadding() + ToolbarHeight
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val preferredColumns = rememberHorizontalVideoCardColumnCount()
    val header = state.header
    val profileEntry = rememberProfileEntry(header != null)
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val usableWidth = maxWidth - side * 2
        val wide = usableWidth >= 720.dp * LocalAppFontScale.current.coerceAtLeast(1f)
        val columns = if (usableWidth >= 640.dp) preferredColumns else 1
        val edge = side + if (wide) 24.dp else 12.dp
        val cardWidth = (maxWidth - edge * 2 - 12.dp * (columns - 1)) / columns
        val collapsed = (maxWidth * 0.38f).coerceAtMost(minOf(246.dp, maxHeight * 0.34f))
            .coerceAtLeast(bar + AvatarOverlap + 24.dp)
        val dark = MaterialTheme.colorScheme.background.luminance() <= 0.5f
        val dayUrl = header?.bannerUrl
        val nightUrl = header?.nightBannerUrl?.takeIf { dark && it != dayUrl }
        var nightFailed by remember(dayUrl, nightUrl) { mutableStateOf(false) }
        val useNight = nightUrl != null && !nightFailed
        val bannerUrl = if (useNight) nightUrl else dayUrl
        var aspect by remember(bannerUrl) { mutableFloatStateOf(0f) }
        val photoHeight = if (aspect > 0) maxWidth / aspect else maxWidth * 0.86f
        val expanded = minOf(photoHeight.coerceAtLeast(collapsed + 72.dp), maxHeight * 0.70f)
            .coerceAtLeast(collapsed)
        val gap = collapsed - bar - AvatarOverlap
        val scroll = rememberBannerScroll(grid, gap, expanded - collapsed)
        if (header == null) {
            if (!dark) SpaceBannerScrim()
            Box(Modifier.fillMaxSize().padding(safe).padding(horizontal = 12.dp), Alignment.Center) {
                if (state.homeError == null) DelayedSpaceLoading()
                else StateMessageCard(state.homeError, isError = true, actionText = "重试", onAction = onRetry)
            }
        } else {
            val feed = state.activeFeed
            val pageWidth = maxWidth
            val inset = if (state.showingDynamics && columns == 1) side else edge
            val size = feed?.items?.size ?: 0
            val rows = (size + columns - 1) / columns
            val viewport = (maxHeight - bar - safe.calculateBottomPadding()).coerceAtLeast(0.dp)
            if (feed?.canAutoLoad == true) {
                LoadNextPage(grid, state.selectedSection, if (state.showingDynamics) size else rows,
                    if (state.showingDynamics) columns else 1, onLoadMore)
            }
            SpaceBanner(
                url = bannerUrl,
                expandedHeight = expanded,
                scroll = scroll,
                aspectRatio = aspect,
                dimDayImage = dark && !useNight,
                onLoadError = { if (useNight) nightFailed = true },
                onAspectRatio = { aspect = it }
            )
            var profileHeight by remember { mutableIntStateOf(0) }
            val showVideoActions = (state.videoCount ?: 0) > 0
            val tabsHeight = spaceTabsHeight(state.selectedSection, state.category, showVideoActions)
            val tabsHeightPx = with(LocalDensity.current) { tabsHeight.roundToPx() }
            var returnJob by remember { mutableStateOf<Job?>(null) }
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Fixed(columns),
                state = grid,
                modifier = Modifier.fillMaxSize().padding(top = bar).nestedScroll(scroll),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(start = inset, end = inset, bottom = safe.calculateBottomPadding() + 16.dp),
                overscrollEffect = null
            ) {
                item(key = "profile", span = StaggeredGridItemSpan.FullLine, contentType = "profile") {
                    Column(Modifier.requiredWidth(pageWidth).onSizeChanged { profileHeight = it.height }) {
                        BannerGap(gap, scroll)
                        SpaceProfilePanel(header, wide, PaddingValues(horizontal = edge + 4.dp),
                            onOpenRelation, onToggleFollow, onToggleBlock, contentModifier = profileEntry.value)
                    }
                }
                item(key = "tabs", span = StaggeredGridItemSpan.FullLine, contentType = "tabs") {
                    Spacer(Modifier.fillMaxWidth().height(tabsHeight))
                }
                if (state.selectedSection == SpaceSection.HOME) {
                    homeSections(
                        profile = header.profile,
                        videos = state.homeVideos,
                        opuses = state.opuses,
                        columns = if (wide) 4 else 2,
                        onOpenVideo = onOpenVideo,
                        onOpenOpus = onOpenDynamic,
                        onLoadOpuses = onLoadMore,
                        onRetry = onRetry,
                        onMore = {
                            returnJob?.cancel()
                            onSelectCategory(it)
                            grid.requestScrollToItem(TabsIndex)
                        }
                    )
                } else if (state.showingDynamics) {
                    items(
                        state.dynamics?.items.orEmpty(),
                        key = { "d:${it.id}" },
                        contentType = { it.body::class }
                    ) { item ->
                        SpaceDynamicCard(
                            item, header.profile, onOpenDynamic, onOpenLive, onOpenVideo, onOpenSpace,
                            modifier = if (columns == 1) Modifier.padding(vertical = 4.dp) else Modifier.padding(top = 10.dp),
                            wide = columns > 1
                        )
                    }
                } else {
                    // Submissions stay in aligned rows, even when some cards have no cover.
                    val opuses = state.category == SpaceCategory.Opuses
                    val posts = state.opuses?.items.orEmpty()
                    val videos = state.activeVideos.items
                    items(
                        count = rows,
                        span = { StaggeredGridItemSpan.FullLine },
                        key = { row ->
                            val index = row * columns
                            if (opuses) "o:${posts[index].id}" else videos[index].let { "v:${it.aid}:${it.cid}" }
                        },
                        contentType = { if (opuses) "opus" else "video" }
                    ) { row ->
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(columns) { column ->
                                val index = row * columns + column
                                Box(Modifier.weight(1f)) {
                                    if (index < size) {
                                        if (opuses) SpaceOpusCard(posts[index], cardWidth, tablet, onOpenDynamic)
                                        else SpaceVideoCard(videos[index], cardWidth, tablet, onOpenVideo)
                                    }
                                }
                            }
                        }
                    }
                }
                if (feed != null && !feed.canAutoLoad) {
                    item(key = "status", span = StaggeredGridItemSpan.FullLine, contentType = "status") {
                        val minHeight = if (feed.loading && feed.items.isEmpty()) viewport else 0.dp
                        Box(Modifier.heightIn(min = minHeight)) {
                            FeedStatus(feed, state.feedLabel, edge - inset, onRetry)
                        }
                    }
                }
            }
            Box(
                Modifier.padding(top = bar).offset {
                    // Once pinned, avoid subscribing to per-pixel layout changes.
                    if (!scroll.profileVisible) return@offset IntOffset.Zero
                    val profile = grid.layoutInfo.visibleItemsInfo.firstOrNull()
                    if (profile?.index == 0) IntOffset(0, (profile.offset.y + profile.size.height).coerceAtLeast(0))
                    else IntOffset.Zero
                }.height(tabsHeight)
                    .nestedScroll(scroll)
                    .scrollable(grid, Orientation.Vertical, reverseDirection = true)
            ) {
                val scope = rememberCoroutineScope()
                val animationsEnabled = LocalAnimations.current.medium > 1
                val section = state.selectedSection
                val category = state.category
                fun returnTo(target: Int) {
                    returnJob?.cancel()
                    if (grid.firstVisibleItemIndex < target || !grid.canScrollBackward) return
                    val lanes = if (section == SpaceSection.DYNAMIC) columns else 1
                    if (!animationsEnabled || grid.isFarFromTop(target, lanes, profileHeight, tabsHeightPx)) {
                        grid.requestScrollToItem(target)
                    } else {
                        returnJob = scope.launch { grid.animateScrollToItem(target) }
                    }
                }
                fun resetIfPinned() {
                    returnJob?.cancel()
                    if (grid.firstVisibleItemIndex >= TabsIndex) grid.requestScrollToItem(TabsIndex)
                }
                SpaceTabs(
                    section = section,
                    category = category,
                    collections = state.collections,
                    videoCount = state.videoCount,
                    canPlay = state.activeVideos.items.isNotEmpty() && !state.preparingPlaylist,
                    canResume = state.canResume,
                    onPlayAll = onPlayAll,
                    orders = state.orders,
                    selectedOrder = state.selectedOrder,
                    collectionAscending = state.collectionAscending,
                    onToggleCollectionOrder = { resetIfPinned(); onToggleCollectionOrder() },
                    edge = edge,
                    onSelect = {
                        if (it == section) returnTo(0)
                        else {
                            resetIfPinned()
                            onSelectSection(it)
                        }
                    },
                    onCategory = {
                        if (it.key == category.key) returnTo(TabsIndex)
                        else {
                            resetIfPinned()
                            onSelectCategory(it)
                        }
                    },
                    onLoadCollections = onLoadCollections,
                    onOrder = { resetIfPinned(); onSelectOrder(it) }
                )
            }
        }
        SpaceTopBar(header, scroll, onBack, onOpenIm, onToggleBlock)
    }
}

@Composable
private fun rememberProfileEntry(ready: Boolean): State<Modifier> {
    val motion = LocalAnimations.current
    // Only the profile item observes removal of the temporary layer.
    val opacity = remember { if (!ready && motion.medium > 1) mutableFloatStateOf(0f) else null }
    val entry = remember {
        mutableStateOf(if (opacity == null) Modifier else Modifier.graphicsLayer { alpha = opacity.floatValue })
    }
    if (ready && opacity != null) {
        LaunchedEffect(Unit) {
            if (motion.medium > 1) {
                animate(0f, 1f, animationSpec = tween(motion.medium, easing = motion.standard)) { value, _ ->
                    opacity.floatValue = value
                }
            }
            entry.value = Modifier
        }
    }
    return entry
}

@Composable
private fun DelayedSpaceLoading() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LoadingDelayMs)
        visible = true
    }
    if (visible) CircularProgressIndicator()
}

// Estimate only on tap. Submissions use full-width rows, while dynamic cards occupy individual lanes.
private fun LazyStaggeredGridState.isFarFromTop(
    target: Int, lanes: Int, profileHeight: Int, tabsHeight: Int
): Boolean {
    val first = firstVisibleItemIndex
    val layout = layoutInfo
    var distance = firstVisibleItemScrollOffset.toLong()
    if (first >= TabsIndex && target == 0) distance += profileHeight
    if (first > TabsIndex) {
        distance += tabsHeight
        val visible = layout.visibleItemsInfo
        val rows = (first - TabsIndex - 1) / lanes
        if (rows > 0 && visible.isNotEmpty()) {
            distance += rows.toLong() * visible.sumOf { it.size.height } / visible.size
        }
    }
    return distance >= layout.viewportSize.height * InstantReturnScreens
}

@Composable
private fun LoadNextPage(
    grid: LazyStaggeredGridState, section: SpaceSection, count: Int, columns: Int, onLoadMore: () -> Unit
) {
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(grid, section, count, columns) {
        // Skip the profile and tab slot, then prefetch within two rows of the end.
        val threshold = 2 + (count - columns * 2).coerceAtLeast(0)
        snapshotFlow {
            val layout = grid.layoutInfo
            layout.totalItemsCount == count + 2 && (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= threshold
        }.first { it }
        load()
    }
}
