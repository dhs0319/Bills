package com.dhs0319.bills.feature.video.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.model.VideoCdnMode
import com.dhs0319.bills.core.designsystem.component.playerSettingControlColorScheme

@Composable
internal fun VideoCdnModeDialog(
    currentMode: VideoCdnMode,
    onDismiss: () -> Unit,
    onSelect: (VideoCdnMode) -> Unit
) {
    val modes = VideoCdnMode.entries
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentMode.ordinal - 1).coerceAtLeast(0)
    )
    VideoSettingsDialog(
        title = "选择 CDN",
        onDismiss = onDismiss,
        supportingText = "${modes.size} 条线路"
    ) {
        Box(Modifier.fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().selectableGroup(),
                contentPadding = PaddingValues(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 4.dp)
            ) {
                items(modes, key = { it.name }) { mode ->
                    CdnModeRow(mode = mode, selected = mode == currentMode, onClick = { onSelect(mode) })
                }
            }
            CdnListScrollbar(
                state = listState,
                modifier = Modifier.matchParentSize().padding(end = 5.dp, top = 6.dp, bottom = 6.dp)
            )
        }
    }
}

@Composable
private fun CdnModeRow(mode: VideoCdnMode, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val controlColors = playerSettingControlColorScheme()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) controlColors.primary else Color.Transparent)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = mode.label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) controlColors.onPrimary else colors.onSurface
        )
        Text(
            text = mode.description,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) controlColors.onPrimary else colors.onSurfaceVariant
        )
    }
}

/** Always visible when the list overflows; reading layout here only invalidates drawing. */
@Composable
private fun CdnListScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val thumbColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
    val layoutDirection = LocalLayoutDirection.current
    Canvas(modifier) {
        if ((!state.canScrollForward && !state.canScrollBackward) || size.height <= 0f) return@Canvas
        val layout = state.layoutInfo
        val first = layout.visibleItemsInfo.firstOrNull() ?: return@Canvas
        val last = layout.visibleItemsInfo.lastOrNull() ?: return@Canvas
        val total = layout.totalItemsCount.toFloat()
        if (total <= 0f) return@Canvas

        val start = first.index +
            ((layout.viewportStartOffset - first.offset).toFloat() / first.size.coerceAtLeast(1)).coerceIn(0f, 1f)
        val end = last.index +
            ((layout.viewportEndOffset - last.offset).toFloat() / last.size.coerceAtLeast(1)).coerceIn(0f, 1f)
        val visibleCount = (end - start).coerceIn(0f, total)
        val thumbHeight = (size.height * visibleCount / total).coerceIn(32.dp.toPx().coerceAtMost(size.height), size.height)
        val progress = (start / (total - visibleCount).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val width = 3.dp.toPx()
        val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - width
        val cornerRadius = CornerRadius(width / 2f)
        drawRoundRect(trackColor, Offset(x, 0f), Size(width, size.height), cornerRadius)
        drawRoundRect(thumbColor, Offset(x, (size.height - thumbHeight) * progress), Size(width, thumbHeight), cornerRadius)
    }
}
