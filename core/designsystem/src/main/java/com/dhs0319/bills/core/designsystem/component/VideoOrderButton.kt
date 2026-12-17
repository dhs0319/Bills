package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Sort

@Composable
fun VideoOrderButton(
    ascending: Boolean,
    title: String = if (ascending) "正序" else "倒序",
    showIcon: Boolean = true,
    onClick: () -> Unit
) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 4.dp)) {
        if (showIcon) {
            Icon(
                MaterialSymbols.Outlined.Sort, "排序",
                Modifier.size(18.dp).scale(1f, if (ascending) -1f else 1f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (showIcon) 6.dp else 0.dp).weight(1f, fill = false)
        )
    }
}
