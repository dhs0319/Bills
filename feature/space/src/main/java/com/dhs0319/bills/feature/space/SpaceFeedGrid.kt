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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.dynamic.card.DynamicGridLayout
import com.dhs0319.bills.feature.space.archive.SpaceOpusCard
import com.dhs0319.bills.feature.space.archive.SpaceVideoCard
import kotlinx.coroutines.flow.first

@Composable
internal fun SpaceFeedGrid(
    grid: LazyStaggeredGridState,
    layout: DynamicGridLayout,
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
    val inset = if (dynamic) layout.postInset else layout.edge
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

internal fun LazyStaggeredGridScope.submissionRows(
    layout: DynamicGridLayout,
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
