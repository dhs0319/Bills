package com.dhs0319.bills.feature.home.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.History
import com.composables.icons.materialsymbols.outlined.Refresh
import com.composables.icons.materialsymbols.outlined.Undo
import com.composables.icons.materialsymbols.outlined.Visibility_off
import com.composables.icons.materialsymbols.outlinedfilled.More_vert
import com.dhs0319.bills.core.designsystem.component.CoverImage
import com.dhs0319.bills.core.designsystem.component.CoverVideoMetadata
import com.dhs0319.bills.core.designsystem.component.ProvideSharedLiveBadgeAnimation
import com.dhs0319.bills.core.designsystem.component.UploaderBadge
import com.dhs0319.bills.core.designsystem.component.VideoGridCardSkeleton
import com.dhs0319.bills.core.designsystem.component.rememberAdaptiveGridColumnCount
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.ThreePointReason
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.home.paging.HomeGridSpacing
import com.dhs0319.bills.feature.home.paging.HomeMediaGrid
import com.dhs0319.bills.feature.home.paging.homeCoverCrossfade
import com.dhs0319.bills.feature.home.paging.HomePagingState
import com.dhs0319.bills.feature.home.paging.homeGridCardWidth

private const val FEED_CARD_CONTENT_TYPE = "feed_card"
private const val HIDDEN_CARD_CONTENT_TYPE = "hidden_feed_card"
private val FeedVerticalPadding = 6.dp
private val FeedAuthorSpacing = 2.dp

private data class FeedCardSize(val cover: Dp, val title: Dp, val author: Dp) {
    val height = cover + FeedVerticalPadding * 2 + title + FeedAuthorSpacing + author
    val modifier = Modifier.fillMaxWidth().height(height)
}

@Composable
private fun feedCardSize(width: Dp): FeedCardSize = with(LocalDensity.current) {
    val title = MaterialTheme.typography.bodyMedium
    val author = MaterialTheme.typography.bodySmall
    // 应用字号可独立于主题行高放大，按实际字号为标题和作者栏留出空间。
    remember(width, this, title, author) {
        FeedCardSize(
            cover = width * (10f / 16f),
            title = maxOf(title.lineHeight.toDp(), title.fontSize.toDp() * 1.4f) * 2,
            author = maxOf(24.dp, author.lineHeight.toDp(), author.fontSize.toDp() * 1.4f)
        )
    }
}

@Composable
fun HomeVideoPage(
    paging: HomePagingState<FeedItem>,
    feedGeneration: Int,
    isActive: Boolean,
    onActivate: (Int) -> Unit,
    onRetryLoadMore: () -> Unit,
    toastMessage: String,
    dislikedReasons: Map<String, String>,
    refreshRequest: Int,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenDynamic: (String) -> Unit,
    onAddToWatchLater: (Long) -> Unit,
    onDislike: (FeedItem, ThreePointReason?) -> Unit,
    onToastShown: () -> Unit,
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState()
) {
    val context = LocalContext.current
    val selectedItem = remember(feedGeneration, isActive) { mutableStateOf<FeedItem?>(null) }
    LaunchedEffect(toastMessage, context) {
        if (toastMessage.isNotEmpty()) {
            context.showAppToast(toastMessage)
            onToastShown()
        }
    }
    LaunchedEffect(isActive, refreshRequest, feedGeneration) {
        if (isActive) onActivate(refreshRequest)
    }
    val firstItemKey = paging.items.firstOrNull()?.identityKey
    var shownFirstItemKey by rememberSaveable { mutableStateOf(firstItemKey) }
    var shownRemoved by rememberSaveable { mutableIntStateOf(paging.removedOnAppend) }
    var shownBoundary by rememberSaveable { mutableStateOf(paging.refreshBoundaryIndex) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (isActive) {
            // 与网格在同一次组合提交回顶请求，防止旧首项被保留到新数据的第一次测量。
            SideEffect {
                val removed = paging.removedOnAppend - shownRemoved
                val boundary = paging.refreshBoundaryIndex
                if (shownFirstItemKey != null && firstItemKey != shownFirstItemKey &&
                    (removed <= 0 || boundary != null)
                ) {
                    gridState.requestNewFeedStart()
                } else if (removed > 0) {
                    // 整页回收可能超出网格按 key 搜索的范围。只移动回收区之后的可见锚点。
                    val old = gridState.firstVisibleItemIndex
                    val index = old - removed - if (shownBoundary != null && boundary == null) 1 else 0
                    val itemIndex = if (boundary != null && index > boundary) index - 1 else index
                    val anchor = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == old }
                    if (index >= 0 && (anchor == null || paging.items.getOrNull(itemIndex)?.identityKey == anchor.key)) {
                        gridState.requestScrollToItem(index, gridState.firstVisibleItemScrollOffset)
                    }
                }
                shownFirstItemKey = firstItemKey
                shownRemoved = paging.removedOnAppend
                shownBoundary = boundary
            }
        }
        val columns = rememberAdaptiveGridColumnCount()
        // 同一网格共用一个高度，避免各列分配到的余数像素在滚动中累积成错位。
        val size = feedCardSize(homeGridCardWidth(maxWidth, columns))
        ProvideSharedLiveBadgeAnimation(enabled = isActive) {
            HomeMediaGrid(
                paging = paging,
                isActive = isActive,
                gridState = gridState,
                columns = columns,
                estimatedRowHeight = size.height + HomeGridSpacing,
                loadingContent = { VideoGridCardSkeleton(modifier = size.modifier) },
                scrollToTopOnRefresh = false,
                resumeAfterOfflineRefresh = true,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onRetryLoadMore = onRetryLoadMore,
                key = { _, item -> item.identityKey },
                contentType = { _, item ->
                    if (item.actionKey in dislikedReasons) HIDDEN_CARD_CONTENT_TYPE else FEED_CARD_CONTENT_TYPE
                },
                separatorIndex = paging.refreshBoundaryIndex,
                separatorContent = { refresh ->
                    LastSeenBoundaryCard(
                        modifier = size.modifier,
                        enabled = !paging.isRefreshing,
                        onClick = refresh
                    )
                }
            ) { item ->
                FeedCard(
                    item = item,
                    size = size,
                    dislikedReason = dislikedReasons[item.actionKey],
                    onMore = { selectedItem.value = item },
                    onUndo = { onDislike(item, null) },
                    onClick = {
                        if (item.cardGoto == "dynamic") {
                            onOpenDynamic(item.param)
                        } else {
                            item.liveRoute?.let(onOpenLive)
                                ?: item.target?.let(onOpenVideo)
                        }
                    }
                )
            }
        }
    }
    FeedActionDialog(
        selection = selectedItem,
        onDismiss = { selectedItem.value = null },
        onAddToWatchLater = onAddToWatchLater,
        onDislike = onDislike
    )
}

private fun LazyStaggeredGridState.requestNewFeedStart() {
    // Foundation 1.11.3 对仍可见的第 0 项优先只修正偏移，旧 key 还会跟随前插移动。
    // 此时先归零偏移，再解除旧 key 锚定。两步都在下次测量前完成，不触发中间布局。
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset != 0) {
        requestScrollToItem(0)
    }
    requestScrollToItem(0)
}

@Composable
private fun LastSeenBoundaryCard(modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = colors.surfaceContainerLow,
            disabledContainerColor = colors.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            FeedStatusHeader(MaterialSymbols.Outlined.History, "上次看到这里")
            Spacer(Modifier.height(12.dp))
            val actionColor = if (enabled) colors.onSecondaryContainer else colors.onSurfaceVariant
            Row(
                modifier = Modifier
                    .background(
                        if (enabled) colors.secondaryContainer else colors.surfaceContainerHighest,
                        CircleShape
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Refresh,
                    contentDescription = null,
                    tint = actionColor,
                    modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp).size(18.dp)
                )
                Text(
                    text = if (enabled) "刷新推荐" else "刷新中…",
                    style = MaterialTheme.typography.labelLarge,
                    color = actionColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FeedCard(
    item: FeedItem,
    size: FeedCardSize,
    dislikedReason: String?,
    onMore: () -> Unit,
    onUndo: () -> Unit,
    onClick: () -> Unit
) {
    if (dislikedReason != null) {
        DislikedCard(size.modifier, dislikedReason, onUndo)
        return
    }
    Card(
        onClick = onClick,
        enabled = item.target != null || item.liveRoute != null || item.cardGoto == "dynamic",
        modifier = size.modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        CoverImage(
            url = item.cover,
            crossfade = homeCoverCrossfade(),
            contentDescription = item.title,
            shape = null,
            modifier = Modifier.fillMaxWidth().height(size.cover)
        ) {
            FeedCoverMetadata(item, Modifier.align(Alignment.BottomCenter))
            val reason = item.recommendationReason
            if (!reason.isNullOrBlank()) {
                Text(
                    text = reason,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.68f), MaterialTheme.shapes.extraSmall)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = item.title,
            // 外层统一占位，文本只按行数截断，避免字体度量取整导致少显示一行。
            modifier = Modifier
                .padding(start = 10.dp, end = 10.dp, top = FeedVerticalPadding)
                .height(size.title)
                .wrapContentHeight(Alignment.Top, unbounded = true),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 1.4.em
        )
        val upName = item.ownerName?.takeIf(String::isNotBlank)
        val hasActions = item.hasActions
        if (upName == null && !hasActions) return@Card
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = FeedAuthorSpacing)
                .height(size.author),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (upName != null) {
                UploaderBadge()
                Text(
                    text = upName,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (hasActions) MoreButton(onMore)
        }
    }
}

@Composable
private fun FeedCoverMetadata(item: FeedItem, modifier: Modifier = Modifier) {
    val isLive = item.liveRoute != null
    CoverVideoMetadata(
        viewText = item.coverLeftText1,
        danmakuText = item.coverLeftText2,
        rightLabel = item.coverRightText?.takeIf(String::isNotBlank) ?: "直播".takeIf { isLive },
        modifier = modifier,
        isVideo = item.target != null,
        isLive = isLive
    )
}

@Composable
private fun MoreButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(24.dp)) {
        Icon(
            imageVector = MaterialSymbols.OutlinedFilled.More_vert,
            contentDescription = "更多操作",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ColumnScope.FeedStatusHeader(icon: ImageVector, title: String) {
    val colors = MaterialTheme.colorScheme
    // 窄屏大字号优先保留文字和操作，图标与圆形底色随剩余高度等比缩小。
    Box(
        modifier = Modifier.weight(1f, fill = false).padding(bottom = 8.dp)
            .size(44.dp).drawBehind { drawCircle(colors.surfaceContainerHighest) },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxSize(24f / 44f)
        )
    }
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = colors.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        lineHeight = 1.4.em
    )
}

@Composable
private fun DislikedCard(modifier: Modifier, reason: String, onUndo: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .background(colors.surfaceContainerLow, CardDefaults.shape)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        FeedStatusHeader(MaterialSymbols.Outlined.Visibility_off, "已隐藏此推荐")
        Spacer(Modifier.height(4.dp))
        Text(
            text = "反馈原因：$reason",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 1.4.em,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(
            onClick = onUndo,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Icon(
                imageVector = MaterialSymbols.Outlined.Undo,
                contentDescription = null,
                modifier = Modifier.padding(end = 6.dp).size(18.dp)
            )
            Text("撤回")
        }
    }
}
