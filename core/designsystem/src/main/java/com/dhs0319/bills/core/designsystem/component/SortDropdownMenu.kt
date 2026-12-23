package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Sort

@Composable
fun <T : Any> SortDropdownMenu(
    options: List<T>,
    selectedOption: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    actionLabel: String = "排序",
    title: String = selectedOption?.let(optionLabel) ?: actionLabel
) {
    var expanded by remember(enabled) { mutableStateOf(false) }
    Box(modifier.widthIn(max = 140.dp)) {
        if (compact) {
            IconButton(onClick = { expanded = true }, enabled = enabled) {
                Icon(MaterialSymbols.Outlined.Sort, "$actionLabel，$title", Modifier.size(18.dp))
            }
        } else {
            VideoOrderButton(
                ascending = false,
                title = title,
                enabled = enabled,
                iconDescription = actionLabel,
                onClick = { expanded = true }
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val isSelected = option == selectedOption
                // 让弹窗按最长选项测量，避开 DropdownMenuItem 的 112.dp 最小宽度。
                Box(
                    modifier = Modifier.fillMaxWidth().widthIn(min = 48.dp, max = 280.dp)
                        .heightIn(min = 48.dp)
                        .selectable(selected = isSelected, role = Role.RadioButton) {
                            expanded = false
                            if (!isSelected) onSelect(option)
                        }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = optionLabel(option),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
