package com.dhs0319.bills.feature.search.landing

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Refresh
import com.dhs0319.bills.core.designsystem.component.AnimatedLiveBadge
import com.dhs0319.bills.core.designsystem.component.SkeletonBlock
import com.dhs0319.bills.core.designsystem.component.StateMessageCard
import com.dhs0319.bills.core.model.SearchSuggestion
import com.dhs0319.bills.core.model.SearchSuggestionBadge
import com.dhs0319.bills.feature.search.history.SearchHistoryActions
import com.dhs0319.bills.feature.search.history.SearchHistoryPanel
import com.dhs0319.bills.feature.search.history.rememberSearchHistoryPanelState

private val SuggestionPadding = 8.dp

@Composable
internal fun SearchLandingPanel(
    state: SearchLandingUiState,
    histories: List<String>,
    onSearch: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onRetry: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val primaryListState = rememberLazyListState()
    val discoveryListState = rememberLazyListState()
    val historyState = rememberSearchHistoryPanelState()
    val rowHeight = suggestionRowHeight()
    val trendingRows = remember(state.trending) { state.trending.chunked(2) }
    val discoveryRows = remember(state.discovery) { state.discovery.chunked(2) }
    val panelModifier = modifier.fillMaxSize().navigationBarsPadding().imePadding()
    val contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
    val primaryItems: LazyListScope.() -> Unit = {
        trendingItems(state, trendingRows, rowHeight, onSearch, onRetry)
        item(key = "before_history", contentType = "section_gap") { Spacer(Modifier.height(20.dp)) }
        item(key = "history", contentType = "history") {
            SearchHistoryPanel(
                histories = histories,
                state = historyState,
                onSearch = onSearch,
                onDelete = onDeleteHistory
            )
        }
    }

    SearchHistoryActions(state = historyState, onClear = onClearHistory)

    if (isLandscape) {
        Row(modifier = panelModifier) {
            LazyColumn(
                state = primaryListState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = contentPadding,
                content = primaryItems
            )
            LazyColumn(
                state = discoveryListState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding = contentPadding
            ) {
                discoveryItems(state, discoveryRows, rowHeight, onSearch, onRefreshDiscovery)
            }
        }
    } else {
        LazyColumn(
            state = primaryListState,
            modifier = panelModifier,
            contentPadding = contentPadding
        ) {
            primaryItems()
            item(key = "before_discovery", contentType = "section_gap") { Spacer(Modifier.height(20.dp)) }
            discoveryItems(state, discoveryRows, rowHeight, onSearch, onRefreshDiscovery)
        }
    }
}

private fun LazyListScope.trendingItems(
    state: SearchLandingUiState,
    rows: List<List<SearchSuggestion>>,
    rowHeight: Dp,
    onSearch: (String) -> Unit,
    onRetry: () -> Unit
) {
    val error = state.trendingError
    item(key = "trending_header", contentType = "header") {
        SearchSectionHeader(title = "热搜榜")
    }
    when {
        state.isLoading && rows.isEmpty() -> items(
            count = 5,
            key = { "trending_placeholder_$it" },
            contentType = { "trending_placeholder" }
        ) { index ->
            SearchSuggestionRow(rowHeight) { column ->
                val width = if ((index + column) % 2 == 0) 0.72f else 0.52f
                Box(contentAlignment = Alignment.CenterStart) {
                    SuggestionPlaceholder(Modifier.fillMaxWidth(width).height(16.dp))
                }
            }
        }
        rows.isNotEmpty() -> items(
            items = rows,
            key = { "trending_${it.first().keyword}" },
            contentType = { "trending_row" }
        ) { row ->
            SearchSuggestionRow(rowHeight, row.size) { SearchTrendingWord(row[it], onSearch) }
        }
        else -> item(key = "trending_state", contentType = "state") {
            StateMessageCard(
                text = if (error == null) "暂无热搜" else error.inlineMessage,
                isError = error != null,
                actionText = "重试",
                onAction = onRetry,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun LazyListScope.discoveryItems(
    state: SearchLandingUiState,
    rows: List<List<SearchSuggestion>>,
    rowHeight: Dp,
    onSearch: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val isLoading = state.isLoading || state.isRefreshingDiscovery
    val error = state.discoveryError
    item(key = "discovery_header", contentType = "discovery_header") {
        SearchSectionHeader(title = "搜索发现") {
            IconButton(onClick = onRefresh, enabled = !isLoading) {
                if (state.isRefreshingDiscovery) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Refresh,
                        contentDescription = "换一批搜索发现",
                        tint = if (isLoading) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    when {
        isLoading && rows.isEmpty() -> items(
            count = 6,
            key = { "discovery_placeholder_$it" },
            contentType = { "discovery_placeholder" }
        ) { index ->
            SearchSuggestionRow(rowHeight, discoveryIndex = index) {
                SuggestionPlaceholder(Modifier.fillMaxWidth())
            }
        }
        rows.isNotEmpty() -> itemsIndexed(
            items = rows,
            key = { _, row -> "discovery_${row.first().keyword}" },
            contentType = { _, _ -> "discovery_row" }
        ) { index, row ->
            SearchSuggestionRow(rowHeight, row.size, discoveryIndex = index) { SearchDiscoveryChip(row[it], onSearch) }
        }
        error == null || error.inlineMessage != null -> item(key = "discovery_state", contentType = "state") {
            StateMessageCard(
                text = error?.inlineMessage ?: "暂无搜索发现",
                isError = error != null,
                actionText = "换一批",
                onAction = onRefresh,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
    val inlineMessage = error?.inlineMessage
    if (rows.isNotEmpty() && inlineMessage != null) {
        item(key = "discovery_error", contentType = "state") {
            StateMessageCard(
                text = inlineMessage,
                isError = true,
                actionText = "重试",
                onAction = onRefresh,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun SearchTrendingWord(suggestion: SearchSuggestion, onSearch: (String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(role = Role.Button) { onSearch(suggestion.keyword) }
            .padding(vertical = SuggestionPadding),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = suggestion.title,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        suggestion.badge?.let { SearchHotBadge(it) }
    }
}

@Composable
private fun SearchDiscoveryChip(suggestion: SearchSuggestion, onSearch: (String) -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .clickable(role = Role.Button) { onSearch(suggestion.keyword) },
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(SuggestionPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = suggestion.title,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            suggestion.subtitle?.let { subtitle ->
                Text(
                    text = " · $subtitle",
                    // Reserve title space during measurement, without subcomposing each chip.
                    modifier = Modifier.layout { measurable, constraints ->
                        val placeable = measurable.measure(
                            constraints.copy(
                                minWidth = 0,
                                maxWidth = (constraints.maxWidth - 40.dp.roundToPx()).coerceAtLeast(0)
                            )
                        )
                        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SearchHotBadge(badge: SearchSuggestionBadge) {
    if (badge == SearchSuggestionBadge.LIVE) {
        AnimatedLiveBadge()
    } else {
        val (label, color, contentColor) = when (badge) {
            SearchSuggestionBadge.NEW -> Triple(
                "新", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer
            )
            SearchSuggestionBadge.HOT -> {
                val colors = MaterialTheme.colorScheme
                val isDark = colors.surface.luminance() < colors.onSurface.luminance()
                Triple(
                    "热",
                    if (isDark) lerp(colors.surfaceContainer, colors.errorContainer, 0.25f) else colors.errorContainer,
                    if (isDark) lerp(colors.onSurfaceVariant, colors.onErrorContainer, 0.5f) else colors.onErrorContainer
                )
            }
            SearchSuggestionBadge.EXCLUSIVE -> Triple(
                "独家", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer
            )
            else -> Triple(
                "大促", MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
        Surface(shape = MaterialTheme.shapes.extraSmall, color = color, contentColor = contentColor) {
            Text(
                text = label,
                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun suggestionRowHeight(): Dp {
    val style = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val density = LocalDensity.current
    // 大字体下实际单行高度可能超过样式行高，内边距也要按布局的方式分别取整。
    return remember(measurer, style, density) {
        val lineHeight = measurer.measure("热搜", style = style, maxLines = 1).size.height
        with(density) { maxOf(40.dp, (lineHeight + SuggestionPadding.roundToPx() * 2).toDp()) }
    }
}

@Composable
private fun SearchSuggestionRow(
    rowHeight: Dp,
    count: Int = 2,
    discoveryIndex: Int = 0,
    content: @Composable (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (discoveryIndex > 0) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count) { column ->
            Box(
                modifier = Modifier.weight(1f).heightIn(min = rowHeight),
                propagateMinConstraints = true
            ) { content(column) }
        }
        if (count == 1) Spacer(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SuggestionPlaceholder(modifier: Modifier) {
    SkeletonBlock(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    )
}
