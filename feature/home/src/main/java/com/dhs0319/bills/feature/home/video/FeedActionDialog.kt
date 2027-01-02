package com.dhs0319.bills.feature.home.video

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.Dialog
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Schedule
import com.composables.icons.materialsymbols.outlined.Thumb_down
import com.dhs0319.bills.core.model.FeedItem
import com.dhs0319.bills.core.model.ThreePointReason

@Composable
internal fun FeedActionDialog(
    selection: State<FeedItem?>,
    onDismiss: () -> Unit,
    onAddToWatchLater: (Long) -> Unit,
    onDislike: (FeedItem, ThreePointReason) -> Unit
) {
    val item = selection.value ?: return
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth().heightIn(max = 560.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surface
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.title.ifBlank { "更多操作" },
                        style = MaterialTheme.typography.titleMedium,
                        lineHeight = 1.5.em,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() }
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(MaterialSymbols.Outlined.Close, contentDescription = "关闭")
                    }
                }
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item.watchLaterAid?.let { aid ->
                        Surface(
                            onClick = {
                                onDismiss()
                                onAddToWatchLater(aid)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer
                        ) {
                            Row(
                                modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(MaterialSymbols.Outlined.Schedule, contentDescription = null)
                                Text("添加至稍后再看", style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                    item.feedbackGroups.forEach { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    MaterialSymbols.Outlined.Thumb_down,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = group.title.ifBlank { "不感兴趣" },
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.semantics { heading() }
                                )
                            }
                            FeedbackOptions(group.options) { reason ->
                                onDismiss()
                                onDislike(item, reason)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedbackOptions(options: List<ThreePointReason>, onSelect: (ThreePointReason) -> Unit) {
    val style = MaterialTheme.typography.bodyMedium
    val gap = 8.dp
    val padding = 8.dp
    // 给每列预留约八个半全角字符，窄屏或大字号时整行展示。
    val minWidth = with(LocalDensity.current) { style.fontSize.toDp() * 8.5f + padding * 2 }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = if (maxWidth >= minWidth * 2 + gap) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            options.forEach { reason ->
                Surface(
                    onClick = { onSelect(reason) },
                    modifier = Modifier.weight(1f),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Box(
                        modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = padding, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(reason.name, style = style, lineHeight = 1.45.em, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
