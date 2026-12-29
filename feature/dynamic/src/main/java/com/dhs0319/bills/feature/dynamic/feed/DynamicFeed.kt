package com.dhs0319.bills.feature.dynamic.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Person_remove
import com.composables.icons.materialsymbols.outlined.Schedule
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.UpListRow
import com.dhs0319.bills.core.designsystem.theme.LocalTopLevelNavSpace
import com.dhs0319.bills.core.model.DynamicAuthor
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.dynamic.DynamicUiState
import com.dhs0319.bills.feature.dynamic.card.dynamicCards
import com.dhs0319.bills.feature.dynamic.card.dynamicGridLayout
import kotlinx.coroutines.flow.first

@Composable
fun DynamicFeed(
    state: DynamicUiState,
    gridState: LazyStaggeredGridState,
    onRetryRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onVisitUp: (Long) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenDynamic: (String) -> Unit,
    onAddToWatchLater: (Long) -> Unit,
    onUnfollow: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentMid = state.currentMid
    val upList = state.upList
    val items = state.items
    if (state.canLoadMore && state.loadMoreError == null) {
        val loadMore by rememberUpdatedState(onLoadMore)
        val count = items.size + if (upList == null) 0 else 1
        LaunchedEffect(gridState, currentMid, count) {
            // 等新一页完成测量，接近末尾时只触发一次，不在页面组合时读取滚动位置。
            snapshotFlow {
                val layout = gridState.layoutInfo
                val last = layout.visibleItemsInfo.lastOrNull()?.index
                layout.totalItemsCount == count && last != null && last >= count - 4
            }.first { it }
            loadMore()
        }
    }

    var pendingUnfollow by remember(currentMid) { mutableStateOf<DynamicAuthor?>(null) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = dynamicGridLayout(maxWidth)
        val innerPadding = layout.edge - layout.postInset
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Fixed(layout.columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(
                start = layout.postInset, end = layout.postInset,
                top = 12.dp, bottom = 12.dp + LocalTopLevelNavSpace.current
            )
        ) {
            upList?.let { data ->
                item(
                    key = "dynamic_up_list",
                    span = StaggeredGridItemSpan.FullLine,
                    contentType = "dynamic_up_list"
                ) {
                    UpListRow(
                        modifier = Modifier
                            .padding(horizontal = innerPadding)
                            .padding(bottom = if (layout.columns == 1) 6.dp else 0.dp),
                        title = data.title,
                        items = data.items,
                        key = { it.uid },
                        name = { it.name },
                        face = { it.face },
                        hasUpdate = { it.hasUpdate },
                        onClick = { item ->
                            onVisitUp(item.uid)
                            onOpenSpace(SpaceRoute(mid = item.uid, name = item.name))
                        }
                    )
                }
            }

            dynamicCards(
                posts = items,
                layout = layout,
                onOpenVideo = onOpenVideo,
                onOpenSpace = onOpenSpace,
                onOpenLive = onOpenLive,
                onOpenDynamic = onOpenDynamic
            ) { item, dismiss ->
                item.videoTarget?.watchLaterAid()?.let { aid ->
                    DropdownMenuItem(
                        text = { Text("稍后再看") },
                        leadingIcon = { Icon(MaterialSymbols.Outlined.Schedule, contentDescription = null) },
                        onClick = {
                            dismiss()
                            onAddToWatchLater(aid)
                        }
                    )
                }
                item.author?.takeIf { it.mid > 0L && it.mid != currentMid }?.let { author ->
                    DropdownMenuItem(
                        text = { Text("取消关注") },
                        leadingIcon = { Icon(MaterialSymbols.Outlined.Person_remove, contentDescription = null) },
                        onClick = {
                            dismiss()
                            pendingUnfollow = author
                        }
                    )
                }
            }

            if (state.isLoadingMore) {
                item(
                    key = "dynamic_loading_more",
                    span = StaggeredGridItemSpan.FullLine,
                    contentType = "loading"
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            val failure = state.errorMessage ?: state.loadMoreError
            if (failure != null) {
                item(
                    key = "dynamic_error",
                    span = StaggeredGridItemSpan.FullLine,
                    contentType = "error"
                ) {
                    val refresh = state.errorMessage != null
                    StateMessageCard(
                        modifier = Modifier.padding(horizontal = innerPadding, vertical = 6.dp),
                        text = failure.ifBlank { "加载动态失败" },
                        isError = true,
                        actionText = if (refresh) "点击重试" else "点击重试加载更多",
                        onAction = if (refresh) onRetryRefresh else onLoadMore
                    )
                }
            }
        }
    }

    pendingUnfollow?.let { author ->
        AlertDialog(
            onDismissRequest = { pendingUnfollow = null },
            title = { Text("取消关注") },
            text = { Text("确定要取消关注${author.name.ifBlank { "该用户" }}吗？") },
            dismissButton = {
                TextButton(onClick = { pendingUnfollow = null }) {
                    Text("取消")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingUnfollow = null
                    onUnfollow(author.mid)
                }) {
                    Text("取消关注")
                }
            }
        )
    }
}

private fun VideoTarget.watchLaterAid(): Long? = when (this) {
    is VideoTarget.Ugc -> aid
    is VideoTarget.Pgc -> aid
    is VideoTarget.Pugv -> aid
}.takeIf { it > 0L }

