package com.dhs0319.bills.feature.space

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.LocalAppFontScale
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.dynamic.card.DynamicPostCard
import com.dhs0319.bills.feature.space.archive.SpaceOpusCard
import com.dhs0319.bills.feature.space.archive.SpaceVideoCard
import kotlinx.coroutines.flow.first

@Immutable
internal data class SpaceGridLayout(
    val columns: Int, val wide: Boolean, val tablet: Boolean,
    val side: Dp, val edge: Dp, val cardWidth: Dp
) {
    fun rows(size: Int) = (size + columns - 1) / columns
}

@Composable
internal fun spaceGridLayout(width: Dp, side: Dp): SpaceGridLayout {
    val configuration = LocalConfiguration.current
    val fontScale = LocalAppFontScale.current
    val smallestWidth = configuration.smallestScreenWidthDp
    val orientation = configuration.orientation
    return remember(width, side, fontScale, smallestWidth, orientation) {
        val usable = width - side * 2
        val wide = usable >= 720.dp * fontScale.coerceAtLeast(1f)
        val tabletOrLandscape = smallestWidth >= 600 ||
            orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val columns = if (usable >= 640.dp && tabletOrLandscape) 2 else 1
        val edge = side + if (wide) 24.dp else 12.dp
        val cardWidth = (width - edge * 2 - 12.dp * (columns - 1)) / columns
        SpaceGridLayout(columns, wide, smallestWidth >= 600, side, edge, cardWidth)
    }
}

@Composable
internal fun SpaceFeedGrid(
    grid: LazyStaggeredGridState,
    layout: SpaceGridLayout,
    feed: SpaceFeed<*>?,
    dynamic: Boolean,
    label: String,
    bottom: Dp,
    onLoadMore: (() -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    headerItems: Int = 0,
    emptyHeight: Dp = 0.dp,
    emptyMessage: String = "这个空间还没有$label",
    content: LazyStaggeredGridScope.() -> Unit
) {
    val columns = layout.columns
    val inset = if (dynamic && columns == 1) layout.side else layout.edge
    if (onLoadMore != null && feed?.canAutoLoad == true) {
        val count = if (dynamic) feed.items.size else layout.rows(feed.items.size)
        LoadNextPage(grid, count, if (dynamic) columns else 1, headerItems, onLoadMore)
    }
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Fixed(columns),
        state = grid,
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = inset, end = inset, bottom = bottom + 16.dp),
        overscrollEffect = null
    ) {
        content()
        if (feed != null && !feed.canAutoLoad) {
            item(key = "status", span = StaggeredGridItemSpan.FullLine, contentType = "status") {
                Box(Modifier.heightIn(min = if (feed.items.isEmpty()) emptyHeight.coerceAtLeast(0.dp) else 0.dp)) {
                    FeedStatus(feed, label, layout.edge - inset, onRetry, emptyMessage)
                }
            }
        }
    }
}

internal fun LazyStaggeredGridScope.dynamicCards(
    posts: List<DynamicItem>,
    layout: SpaceGridLayout,
    host: SpaceRoute,
    hostAvatar: String?,
    onOpenDynamic: (String) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit
) {
    val wide = layout.columns > 1
    items(posts, key = { "d:${it.id}" }, contentType = { it.body::class }) { item ->
        DynamicPostCard(
            item, onOpenDynamic, onOpenLive, onOpenVideo, onOpenSpace,
            modifier = if (wide) Modifier.padding(top = 10.dp) else Modifier.padding(vertical = 4.dp),
            wide = wide, host = host, hostAvatar = hostAvatar
        )
    }
}

internal fun LazyStaggeredGridScope.submissionRows(
    layout: SpaceGridLayout,
    videos: List<SpaceVideo>,
    posts: List<SpaceOpus>?,
    onOpenDynamic: (String) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit
) {
    // 图文卡片高度差异很大，直接交给瀑布流分列，避免短卡片被同一行的长卡片撑出空白。
    if (posts != null) {
        items(
            items = posts,
            key = { "o:${it.id}" },
            contentType = { "opus" }
        ) { opus ->
            SpaceOpusCard(
                opus,
                layout.cardWidth,
                layout.tablet,
                onOpenDynamic,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
        return
    }

    val columns = layout.columns
    val size = videos.size
    items(
        count = layout.rows(size),
        span = { StaggeredGridItemSpan.FullLine },
        key = { row ->
            val index = row * columns
            videos[index].let { "v:${it.aid}:${it.cid}" }
        },
        contentType = { "video" }
    ) { row ->
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(columns) { column ->
                val index = row * columns + column
                Box(Modifier.weight(1f)) {
                    if (index < size) {
                        SpaceVideoCard(videos[index], layout.cardWidth, layout.tablet, onOpenVideo)
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadNextPage(
    grid: LazyStaggeredGridState, count: Int, columns: Int, headerItems: Int, onLoadMore: () -> Unit
) {
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(grid, count, columns, headerItems) {
        // 仅空间页需要跳过资料和标签占位，距末尾两行开始预取。
        val threshold = headerItems + (count - columns * 2).coerceAtLeast(0)
        snapshotFlow {
            val layout = grid.layoutInfo
            layout.totalItemsCount == count + headerItems && (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= threshold
        }.first { it }
        load()
    }
}
