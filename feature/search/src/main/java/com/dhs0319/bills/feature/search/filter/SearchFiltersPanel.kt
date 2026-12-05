package com.dhs0319.bills.feature.search.filter

import android.app.DatePickerDialog
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations
import com.dhs0319.bills.core.model.SearchFilter
import com.dhs0319.bills.core.model.SearchOp
import com.dhs0319.bills.core.model.SearchTime
import com.dhs0319.bills.feature.search.customTimeOption
import com.dhs0319.bills.feature.search.isSortFilter
import java.util.Calendar

@Composable
internal fun SearchFiltersOverlay(
    expanded: Boolean,
    filters: List<SearchFilter>,
    selectedMap: Map<String, Set<String>>,
    time: SearchTime,
    onDismiss: () -> Unit,
    onSelectOption: (String, String, SearchTime?) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = expanded,
        modifier = modifier,
        enter = EnterTransition.None,
        exit = ExitTransition.None
    ) {
        val animations = LocalAnimations.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val maxPanelHeight = minOf(480.dp, maxHeight * 0.85f)
            Box(
                Modifier
                    .matchParentSize()
                    .animateEnterExit(
                        enter = fadeIn(tween(animations.short)),
                        exit = fadeOut(tween(animations.medium))
                    )
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = "收起筛选",
                        onClick = onDismiss
                    )
            )
            SearchFiltersPanel(
                filters = filters,
                selectedMap = selectedMap,
                time = time,
                onSelectOption = onSelectOption,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 4.dp)
                    .animateEnterExit(
                        enter = expandVertically(
                            animationSpec = tween(animations.medium, easing = animations.standard),
                            expandFrom = Alignment.Top
                        ),
                        exit = shrinkVertically(
                            animationSpec = tween(animations.medium, easing = animations.standard),
                            shrinkTowards = Alignment.Top
                        )
                    )
                    .heightIn(max = maxPanelHeight)
            )
        }
    }
}

@Composable
private fun SearchFiltersPanel(
    filters: List<SearchFilter>,
    selectedMap: Map<String, Set<String>>,
    time: SearchTime,
    onSelectOption: (String, String, SearchTime?) -> Unit,
    modifier: Modifier
) {
    val orderedFilters = remember(filters) { filters.sortedBy { !it.isSortFilter } }
    val scrollState = rememberScrollState()
    val colors = MaterialTheme.colorScheme
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceContainerHighest,
        labelColor = colors.onSurfaceVariant,
        selectedContainerColor = colors.secondaryContainer,
        selectedLabelColor = colors.onSecondaryContainer
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
        color = colors.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    val maxScroll = scrollState.maxValue
                    val inset = 8.dp.toPx()
                    val trackHeight = size.height - inset * 2
                    if (maxScroll > 0 && trackHeight > 0f) {
                        val width = 3.dp.toPx()
                        val left = size.width - width - 4.dp.toPx()
                        val thumbHeight = (trackHeight * size.height / (size.height + maxScroll))
                            .coerceAtLeast(24.dp.toPx())
                            .coerceAtMost(trackHeight)
                        val thumbOffset = (trackHeight - thumbHeight) *
                            scrollState.value.coerceIn(0, maxScroll).toFloat() / maxScroll
                        val cornerRadius = CornerRadius(width / 2)
                        drawRoundRect(
                            color = colors.onSurfaceVariant.copy(alpha = 0.12f),
                            topLeft = Offset(left, inset),
                            size = Size(width, trackHeight),
                            cornerRadius = cornerRadius
                        )
                        drawRoundRect(
                            color = colors.onSurfaceVariant.copy(alpha = 0.5f),
                            topLeft = Offset(left, inset + thumbOffset),
                            size = Size(width, thumbHeight),
                            cornerRadius = cornerRadius
                        )
                    }
                }
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            orderedFilters.forEach { filter ->
                key(filter.key) {
                    SearchFilterSection(
                        filter = filter,
                        picked = selectedMap[filter.key].orEmpty(),
                        time = time,
                        chipColors = chipColors,
                        onSelect = { option, range -> onSelectOption(filter.key, option.param, range) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchFilterSection(
    filter: SearchFilter,
    picked: Set<String>,
    time: SearchTime,
    chipColors: SelectableChipColors,
    onSelect: (SearchOp, SearchTime?) -> Unit
) {
    val isSortFilter = filter.isSortFilter
    val customTimeOption = remember(filter) { filter.customTimeOption }
    val options = if (customTimeOption == null) {
        filter.ops
    } else {
        remember(filter) { filter.ops.filterNot { it == customTimeOption } }
    }
    val isSingleChoice = isSortFilter || filter.single || customTimeOption != null
    val defaultSort = if (isSortFilter && picked.isEmpty()) {
        filter.ops.firstOrNull { it.isDefault } ?: filter.ops.firstOrNull()
    } else {
        null
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = if (isSortFilter) "排序方式" else filter.title,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleSmall
        )
        // Measure spacing between the visible chip bounds.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            val optionSpacing = Arrangement.spacedBy(8.dp)
            FlowRow(
                modifier = Modifier.fillMaxWidth()
                    .then(if (isSingleChoice) Modifier.selectableGroup() else Modifier),
                horizontalArrangement = optionSpacing,
                verticalArrangement = optionSpacing
            ) {
                options.forEach { op ->
                    FilterChip(
                        selected = when {
                            defaultSort != null -> op == defaultSort
                            op.isDefault -> picked.isEmpty()
                            else -> op.param in picked
                        },
                        onClick = { onSelect(op, null) },
                        label = { Text(op.label) },
                        modifier = Modifier.semantics {
                            role = if (isSingleChoice) Role.RadioButton else Role.Checkbox
                        },
                        shape = MaterialTheme.shapes.extraSmall,
                        colors = chipColors,
                        border = null
                    )
                }
            }
        }
        if (customTimeOption != null) {
            CustomTimeRange(
                time = if (customTimeOption.param in picked) time else SearchTime()
            ) { range ->
                if (range.isActive) onSelect(customTimeOption, range)
            }
        }
    }
}

@Composable
private fun CustomTimeRange(
    time: SearchTime,
    onChange: (SearchTime) -> Unit
) {
    val selected = time.isActive
    val range = if (selected) {
        time
    } else {
        remember {
            val calendar = Calendar.getInstance()
            val endS = endOfDay(calendar.timeInMillis / 1000)
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            SearchTime(
                beginS = startOfDay(calendar.timeInMillis / 1000),
                endS = endS
            )
        }
    }
    Row(
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RangeDateField(
            label = "开始日期",
            timeS = range.beginS,
            selected = selected,
            end = false,
            modifier = Modifier.weight(1f)
        ) { picked ->
            val endS = if (range.endS < picked) endOfDay(picked) else range.endS
            onChange(SearchTime(beginS = picked, endS = endS))
        }
        Text(
            text = "至",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        RangeDateField(
            label = "结束日期",
            timeS = range.endS,
            selected = selected,
            end = true,
            modifier = Modifier.weight(1f)
        ) { picked ->
            val beginS = if (range.beginS > picked) startOfDay(picked) else range.beginS
            onChange(SearchTime(beginS = beginS, endS = picked))
        }
    }
}

@Composable
private fun RangeDateField(
    label: String,
    timeS: Long,
    selected: Boolean,
    end: Boolean,
    modifier: Modifier = Modifier,
    onPicked: (Long) -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val dateText = formatDay(timeS)
    val onDatePicked by rememberUpdatedState(onPicked)
    var datePicker by remember(context) { mutableStateOf<DatePickerDialog?>(null) }
    DisposableEffect(context) {
        onDispose { datePicker?.dismiss() }
    }
    Surface(
        onClick = {
            if (datePicker != null) return@Surface
            val cal = Calendar.getInstance().apply {
                timeInMillis = timeS * 1000
            }
            datePicker = DatePickerDialog(
                context,
                { _, year, month, day ->
                    val picked = Calendar.getInstance().apply {
                        set(Calendar.YEAR, year)
                        set(Calendar.MONTH, month)
                        set(Calendar.DAY_OF_MONTH, day)
                        set(Calendar.HOUR_OF_DAY, if (end) 23 else 0)
                        set(Calendar.MINUTE, if (end) 59 else 0)
                        set(Calendar.SECOND, if (end) 59 else 0)
                        set(Calendar.MILLISECOND, if (end) 999 else 0)
                    }
                    onDatePicked(picked.timeInMillis / 1000)
                },
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH),
                cal.get(Calendar.DAY_OF_MONTH)
            ).apply {
                setOnDismissListener { datePicker = null }
                show()
            }
        },
        modifier = modifier.semantics {
            role = Role.Button
            contentDescription = "$label，$dateText"
        },
        shape = MaterialTheme.shapes.extraSmall,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerHighest,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 32.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatDay(timeS: Long): String {
    return DateFormat.format("yyyy年M月d日", timeS * 1000).toString()
}

private fun startOfDay(timeS: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = timeS * 1000
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis / 1000
}

private fun endOfDay(timeS: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = timeS * 1000
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis / 1000
}
