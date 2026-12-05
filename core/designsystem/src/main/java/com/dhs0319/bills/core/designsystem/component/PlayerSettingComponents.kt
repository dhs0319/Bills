package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// Player panels can override text colors while keeping sliders on the app's palette.
internal val LocalPlayerSettingSliderColors = staticCompositionLocalOf<SliderColors?> { null }
internal val LocalPlayerSettingControlColorScheme = staticCompositionLocalOf<ColorScheme?> { null }

/** Controls share the app palette even when their player panel uses a dark overlay theme. */
@Composable
@ReadOnlyComposable
fun playerSettingControlColorScheme(): ColorScheme =
    LocalPlayerSettingControlColorScheme.current ?: MaterialTheme.colorScheme

@Composable
fun PlayerSettingGroup(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(12.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(6.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHighest
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = surfaceColor.copy(alpha = surfaceColor.alpha * 0.5f)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

@Composable
fun PlayerSettingHeader(
    title: String,
    description: String? = null,
    value: String? = null,
    modifier: Modifier = Modifier,
    valueContent: (@Composable () -> Unit)? = null
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (valueContent != null) {
                valueContent()
            } else if (value != null) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Equal-width options keep labels aligned and allow a second row in narrow panels. */
@Composable
fun PlayerSettingOptions(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = options.size
) {
    val columnCount = columns.coerceAtLeast(1)
    val optionRows = remember(options.size, columnCount) { options.indices.chunked(columnCount) }
    val colors = playerSettingControlColorScheme()
    Column(modifier.selectableGroup()) {
        optionRows.forEach { indices ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                indices.forEach { index ->
                    val selected = index == selectedIndex
                    Surface(
                        selected = selected,
                        onClick = { onSelect(index) },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) {
                            colors.primary
                        } else {
                            colors.surfaceContainerHighest
                        },
                        contentColor = if (selected) {
                            colors.onPrimary
                        } else {
                            colors.onSurfaceVariant
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 40.dp)
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = options[index],
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                repeat(columnCount - indices.size) {
                    Box(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Keep the standard Material slider, including ticks for discrete settings. */
@Composable
fun PlayerSettingSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    steps: Int = 0
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        valueRange = valueRange,
        steps = steps,
        colors = LocalPlayerSettingSliderColors.current ?: SliderDefaults.colors(),
        modifier = modifier.heightIn(min = 48.dp)
    )
}
