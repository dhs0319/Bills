package com.dhs0319.bills.feature.space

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
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
        onPreviewDynamics = viewModel::ensureDynamics,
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
    onLoadMore: () -> Unit,
    onPreviewDynamics: () -> Unit = {}
) {
    val pager = rememberPagerState(initialPage = state.selectedSection.ordinal) { SpaceSection.entries.size }
    val grids = rememberSaveable(saver = remember(pager) { SpaceGrids.saver(pager) }) { SpaceGrids() }
    val grid = grids[pager.settledPage]
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val side = maxOf(safe.calculateLeftPadding(direction), safe.calculateRightPadding(direction))
    val bar = safe.calculateTopPadding() + ToolbarHeight
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val preferredColumns = rememberHorizontalVideoCardColumnCount()
    val header = state.header
    val animateProfile = remember { header == null }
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
            val viewport = (maxHeight - bar - safe.calculateBottomPadding()).coerceAtLeast(0.dp)
            SpaceBanner(
                url = bannerUrl,
                expandedHeight = expanded,
                scroll = scroll,
                aspectRatio = aspect,
                dimDayImage = dark && !useNight,
                onLoadError = { if (useNight) nightFailed = true },
                onAspectRatio = { aspect = it }
            )
            val scope = rememberCoroutineScope()
            val animationsEnabled = LocalAnimations.current.enabled
            var profileHeight by remember { mutableIntStateOf(0) }
            var returnJob by remember { mutableStateOf<Job?>(null) }
            val mainHeight = mainTabHeight()
            val density = LocalDensity.current
            val mainHeightPx = with(density) { mainHeight.roundToPx() }
            val category = state.category
            val section = state.selectedSection
            val videoCount = state.submissionVideoCount?.takeIf { it > 0 }
            val submissionHeight = submissionTabsHeight(videoCount != null)
            fun tabsHeightFor(tab: SpaceSection) =
                if (tab == SpaceSection.SUBMISSIONS) mainHeight + submissionHeight else mainHeight
            fun returnTo(target: Int) {
                returnJob?.cancel()
                if (grid.firstVisibleItemIndex < target || !grid.canScrollBackward) return
                val lanes = if (section == SpaceSection.DYNAMIC) columns else 1
                val tabsHeightPx = with(density) { tabsHeightFor(section).roundToPx() }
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

            val selectSection by rememberUpdatedState(onSelectSection)
            val selected by rememberUpdatedState(section)
            LaunchedEffect(pager) {
                snapshotFlow { if (pager.isScrollInProgress) null else pager.settledPage }.collect { page ->
                    if (page == null) {
                        returnJob?.cancel()
                        grids.alignWith(pager.settledPage)
                    } else {
                        val target = SpaceSection.entries[page]
                        if (target != selected) selectSection(target)
                    }
                }
            }
            if (state.dynamics == null) {
                LaunchedEffect(pager) {
                    snapshotFlow { pager.targetPage }.first { it == SpaceSection.DYNAMIC.ordinal }
                    onPreviewDynamics()
                }
            }

            Box(Modifier.fillMaxSize().padding(top = bar).clipToBounds()) {
                // One profile and main tab row stay in place as the page contents scroll horizontally.
                Column(
                    Modifier.zIndex(1f).wrapContentHeight(Alignment.Top, unbounded = true)
                        .offset { IntOffset(0, scroll.visibleProfileHeight(profileHeight) - profileHeight) }
                        .nestedScroll(scroll).scrollable(grid, Orientation.Vertical, reverseDirection = true)
                ) {
                    Column(Modifier.onSizeChanged { profileHeight = it.height }) {
                        BannerGap(gap, scroll)
                        SpaceProfilePanel(header, wide, PaddingValues(horizontal = edge + 4.dp),
                            onOpenRelation, onToggleFollow, onToggleBlock, animateEntry = animateProfile)
                    }
                    SpaceTabs(pager, mainHeight, edge, onReselect = { returnTo(0) })
                }
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    overscrollEffect = null
                ) { page ->
                    val target = SpaceSection.entries[page]
                    val active = target == section
                    val dynamic = target == SpaceSection.DYNAMIC
                    val pageGrid = grids[page]
                    val tabsHeight = tabsHeightFor(target)
                    val feed = state.feedFor(target)
                    val inset = if (dynamic && columns == 1) side else edge
                    val size = feed?.items?.size ?: 0
                    val count = if (dynamic) size else (size + columns - 1) / columns
                    if (active && feed?.canAutoLoad == true) {
                        LoadNextPage(pageGrid, count, if (dynamic) columns else 1, onLoadMore)
                    }
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(columns),
                            state = pageGrid,
                            modifier = Modifier.fillMaxSize().nestedScroll(scroll),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(start = inset, end = inset, bottom = safe.calculateBottomPadding() + 16.dp),
                            overscrollEffect = null
                        ) {
                            item(key = "profile", span = StaggeredGridItemSpan.FullLine, contentType = "profile") {
                                Spacer(Modifier.fillMaxWidth().layout { _, constraints ->
                                    layout(constraints.maxWidth, profileHeight) {}
                                })
                            }
                            item(key = "tabs", span = StaggeredGridItemSpan.FullLine, contentType = "tabs") {
                                Spacer(Modifier.fillMaxWidth().height(tabsHeight))
                            }
                            if (target == SpaceSection.HOME) {
                                homeSections(
                                    profile = header.profile,
                                    videos = state.homeVideos,
                                    opuses = state.opuses,
                                    columns = if (wide) 4 else 2,
                                    onOpenVideo = onOpenVideo,
                                    onOpenOpus = onOpenDynamic,
                                    onLoadOpuses = if (active) onLoadMore else null,
                                    onRetry = onRetry,
                                    onMore = {
                                        returnJob?.cancel()
                                        onSelectCategory(it)
                                        val submissions = SpaceSection.SUBMISSIONS.ordinal
                                        grids[submissions].requestScrollToItem(TabsIndex)
                                        pager.requestScrollToPage(submissions)
                                    }
                                )
                            } else if (dynamic) {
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
                                submissionRows(state, count, columns, cardWidth, tablet, onOpenDynamic, onOpenVideo)
                            }
                            if (feed != null && !feed.canAutoLoad) {
                                item(key = "status", span = StaggeredGridItemSpan.FullLine, contentType = "status") {
                                    val minHeight = if (feed.items.isEmpty()) viewport - tabsHeight else 0.dp
                                    Box(Modifier.heightIn(min = minHeight)) {
                                        val label = when {
                                            dynamic -> "动态"
                                            category == SpaceCategory.Opuses -> "图文"
                                            else -> "视频"
                                        }
                                        FeedStatus(feed, label, edge - inset, onRetry)
                                    }
                                }
                            }
                        }
                        if (target == SpaceSection.SUBMISSIONS) {
                            Box(Modifier.offset {
                                IntOffset(0, scroll.visibleProfileHeight(profileHeight) + mainHeightPx)
                            }.height(submissionHeight).nestedScroll(scroll)
                                .scrollable(pageGrid, Orientation.Vertical, reverseDirection = true)) {
                                SubmissionTabs(
                                    state = state,
                                    videoCount = videoCount,
                                    onPlayAll = onPlayAll,
                                    onToggleCollectionOrder = { resetIfPinned(); onToggleCollectionOrder() },
                                    edge = edge,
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
                    }
                }
            }
        }
        SpaceTopBar(header, scroll, onBack, onOpenIm, onToggleBlock)
    }
}

// Save the same page as PagerState. Other pages inherit the shared header position on demand.
private class SpaceGrids {
    private val pages = arrayOfNulls<LazyStaggeredGridState>(SpaceSection.entries.size)
    private var index = 0
    private var offset = 0

    operator fun get(page: Int): LazyStaggeredGridState =
        pages[page] ?: LazyStaggeredGridState(index, offset).also { pages[page] = it }

    fun alignWith(page: Int) {
        val current = get(page)
        index = minOf(current.firstVisibleItemIndex, TabsIndex)
        offset = if (index == 0) current.firstVisibleItemScrollOffset else 0
        for (other in pages) {
            if (other == null || other === current) continue
            if (other.firstVisibleItemIndex != index || other.firstVisibleItemScrollOffset != offset) {
                other.requestScrollToItem(index, offset)
            }
        }
    }

    companion object {
        fun saver(pager: PagerState) = Saver<SpaceGrids, Any>(
            save = { grids -> with(LazyStaggeredGridState.Saver) { save(grids[pager.currentPage]) } },
            restore = { saved ->
                SpaceGrids().apply { pages[pager.currentPage] = LazyStaggeredGridState.Saver.restore(saved) }
            }
        )
    }
}

private fun LazyStaggeredGridScope.submissionRows(
    state: SpaceUiState,
    rows: Int,
    columns: Int,
    cardWidth: Dp,
    tablet: Boolean,
    onOpenDynamic: (String) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit
) {
    // Submissions stay in aligned rows, even when some cards have no cover.
    val opuses = state.category == SpaceCategory.Opuses
    val posts = state.opuses?.items.orEmpty()
    val videos = state.activeVideos.items
    val size = if (opuses) posts.size else videos.size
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
    grid: LazyStaggeredGridState, count: Int, columns: Int, onLoadMore: () -> Unit
) {
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(grid, count, columns) {
        // Skip the profile and tab slot, then prefetch within two rows of the end.
        val threshold = 2 + (count - columns * 2).coerceAtLeast(0)
        snapshotFlow {
            val layout = grid.layoutInfo
            layout.totalItemsCount == count + 2 && (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= threshold
        }.first { it }
        load()
    }
}
