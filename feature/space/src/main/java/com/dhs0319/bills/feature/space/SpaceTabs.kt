package com.dhs0319.bills.feature.space

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Play_circle
import com.composables.icons.materialsymbols.outlined.Sort
import com.dhs0319.bills.core.designsystem.component.SlidingTabLayout
import com.dhs0319.bills.core.designsystem.component.SlidingTabRow
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.designsystem.component.VideoOrderButton
import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOrderOption

private val tabs = SpaceSection.entries.map { it.label }
private val categoryPadding = 7.dp
private val categoryRowPadding = 6.dp

@Composable
private fun mainTabHeight(): Dp = with(LocalDensity.current) {
    maxOf(48.dp, MaterialTheme.typography.titleMedium.lineHeight.toDp() + 12.dp)
}

@Composable
private fun videoActionsHeight(): Dp = with(LocalDensity.current) {
    maxOf(48.dp, MaterialTheme.typography.bodyMedium.lineHeight.toDp() + 16.dp)
}

// The pinned overlay and its slot in the grid must agree before the first frame.
@Composable
internal fun spaceTabsHeight(section: SpaceSection, category: SpaceCategory, showVideoActions: Boolean): Dp = with(LocalDensity.current) {
    val main = mainTabHeight()
    if (section != SpaceSection.SUBMISSIONS) return@with main
    val label = MaterialTheme.typography.labelLarge
    val categories = maxOf(label.lineHeight.toDp(), label.fontSize.toDp()) + (categoryPadding + categoryRowPadding) * 2
    main + categories + if (category != SpaceCategory.Opuses && showVideoActions) videoActionsHeight() else 0.dp
}

@Composable
internal fun SpaceTabs(
    section: SpaceSection,
    category: SpaceCategory,
    collections: SpaceFeed<SpaceCategory.Collection>,
    videoCount: Int?,
    canPlay: Boolean,
    canResume: Boolean,
    onPlayAll: () -> Unit,
    orders: List<SpaceOrderOption>,
    selectedOrder: String,
    collectionAscending: Boolean,
    onToggleCollectionOrder: () -> Unit,
    edge: Dp,
    onSelect: (SpaceSection) -> Unit,
    onCategory: (SpaceCategory) -> Unit,
    onLoadCollections: () -> Unit,
    onOrder: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().height(mainTabHeight())
                .padding(start = edge - 8.dp, end = edge - 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SlidingTabRow(
                tabs = tabs,
                selectedIndex = section.ordinal,
                onSelect = { onSelect(SpaceSection.entries[it]) },
                modifier = Modifier.weight(1f),
                layout = SlidingTabLayout.Content
            )
        }
        if (section == SpaceSection.SUBMISSIONS) {
            val initialCategory = remember {
                if (category is SpaceCategory.Collection) {
                    collections.items.indexOfFirst { it.key == category.key }.let { if (it < 0) 0 else it + 2 }
                } else 0
            }
            val categories = rememberLazyListState(initialFirstVisibleItemIndex = initialCategory)
            LazyRow(
                state = categories,
                contentPadding = PaddingValues(horizontal = edge, vertical = categoryRowPadding),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().weight(1f).selectableGroup()
            ) {
                item(key = SpaceCategory.Videos.key) {
                    CategoryTab(SpaceCategory.Videos, category, onCategory)
                }
                item(key = SpaceCategory.Opuses.key) {
                    CategoryTab(SpaceCategory.Opuses, category, onCategory)
                }
                items(collections.items, key = { it.key }) { collection ->
                    CategoryTab(collection, category, onCategory)
                }
                when {
                    collections.error != null -> {
                        item(key = "retry") {
                            TextButton(onClick = onLoadCollections, contentPadding = PaddingValues(horizontal = 12.dp)) {
                                Text("重试加载分类")
                            }
                        }
                    }
                    collections.hasMore || collections.loading -> {
                        item(key = "more") {
                            if (collections.canAutoLoad) {
                                LaunchedEffect(collections.items.size) { onLoadCollections() }
                            }
                            Box(Modifier.size(1.dp))
                        }
                    }
                }
            }
            if (category != SpaceCategory.Opuses && (videoCount ?: 0) > 0) {
                VideoActions(videoCount, canPlay, canResume, onPlayAll, edge) { compact ->
                    if (category is SpaceCategory.Collection) {
                        VideoOrderButton(
                            ascending = !collectionAscending,
                            showIcon = !compact,
                            onClick = onToggleCollectionOrder
                        )
                    } else if (orders.size > 1) {
                        VideoOrderMenu(orders, selectedOrder, compact, onOrder)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTab(category: SpaceCategory, active: SpaceCategory, onSelect: (SpaceCategory) -> Unit) {
    val selected = category.key == active.key
    val colors = MaterialTheme.colorScheme
    Text(
        text = category.label,
        color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 240.dp).clip(CircleShape)
            .background(if (selected) colors.secondaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Tab) { onSelect(category) }
            .padding(horizontal = 14.dp, vertical = categoryPadding)
    )
}

@Composable
private fun VideoActions(
    count: Int?, canPlay: Boolean, canResume: Boolean, onPlayAll: () -> Unit, edge: Dp,
    orderMenu: @Composable (compact: Boolean) -> Unit
) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(videoActionsHeight()).padding(start = edge, end = edge - 4.dp)
    ) {
        val labelSize = with(LocalDensity.current) { MaterialTheme.typography.bodyMedium.fontSize.toDp() }
        val compact = maxWidth < labelSize * 16 + 72.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = count?.let { "共${it}视频" }.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).widthIn(min = labelSize * 5)
                )
                TextButton(
                    onClick = onPlayAll, enabled = canPlay,
                    contentPadding = PaddingValues(horizontal = if (compact) 6.dp else 12.dp)
                ) {
                    Icon(MaterialSymbols.Outlined.Play_circle, null, Modifier.size(18.dp))
                    Text(if (canResume) "继续播放" else "全部播放", Modifier.padding(start = 6.dp), maxLines = 1)
                }
            }
            orderMenu(compact)
        }
    }
}

@Composable
private fun VideoOrderMenu(
    orders: List<SpaceOrderOption>, selectedOrder: String, compact: Boolean, onOrder: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val title = orders.find { it.value == selectedOrder }?.title ?: "排序"
    Box(Modifier.widthIn(max = 140.dp)) {
        if (compact) {
            IconButton(onClick = { expanded = true }) {
                Icon(MaterialSymbols.Outlined.Sort, "排序，$title", Modifier.size(18.dp))
            }
        } else {
            VideoOrderButton(ascending = false, title = title) { expanded = true }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            orders.forEach { order ->
                val selected = order.value == selectedOrder
                DropdownMenuItem(
                    text = { Text(order.title, color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface) },
                    onClick = {
                        expanded = false
                        if (!selected) onOrder(order.value)
                    }
                )
            }
        }
    }
}

@Composable
internal fun FeedStatus(feed: SpaceFeed<*>, label: String, edge: Dp, onRetry: () -> Unit) {
    val topPadding = if (feed.items.isEmpty() && !feed.loading && feed.error == null) 64.dp else 20.dp
    Box(Modifier.fillMaxWidth().padding(start = edge, end = edge, top = topPadding, bottom = 20.dp), Alignment.Center) {
        when {
            feed.loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            feed.error != null -> StateMessageCard(feed.error, isError = true, actionText = "重试", onAction = onRetry)
            else -> Text(
                if (feed.items.isEmpty()) "这个空间还没有$label" else "没有更多${label}了",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
