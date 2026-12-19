package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun <T, K> InlineOptionSelector(
    options: List<T>,
    selectedOption: K,
    optionValue: (T) -> K,
    optionLabel: (T) -> String,
    onOptionSelected: (K) -> Unit,
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 3.dp
) {
    val labelStyle = MaterialTheme.typography.labelMedium
    val optionTextStyle = remember(labelStyle) {
        labelStyle.copy(fontSize = labelStyle.fontSize * (13f / 12f))
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, option ->
            if (index > 0) {
                VerticalDivider(
                    modifier = Modifier.height(16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
            val value = optionValue(option)
            val selected = value == selectedOption
            Text(
                text = optionLabel(option),
                style = optionTextStyle,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier
                    .selectable(
                        selected = selected,
                        onClick = { onOptionSelected(value) },
                        role = Role.RadioButton,
                        interactionSource = remember(option) { MutableInteractionSource() },
                        indication = null
                    )
                    .padding(horizontal = 10.dp, vertical = verticalPadding)
            )
        }
    }
}
