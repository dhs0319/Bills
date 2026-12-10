package com.dhs0319.bills.feature.comment.component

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
import com.dhs0319.bills.core.model.CommentSort

@Composable
internal fun CommentSortSelector(
    sort: CommentSort,
    onSelectSort: (CommentSort) -> Unit,
    verticalPadding: Dp = 5.dp
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CommentSort.entries.forEachIndexed { index, option ->
            if (index > 0) {
                VerticalDivider(
                    modifier = Modifier.height(16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
            val selected = option == sort
            Text(
                text = commentSortText(option),
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier
                    .selectable(
                        selected = selected,
                        onClick = { onSelectSort(option) },
                        role = Role.RadioButton,
                        interactionSource = remember(option) { MutableInteractionSource() },
                        indication = null
                    )
                    .padding(horizontal = 10.dp, vertical = verticalPadding)
            )
        }
    }
}

internal fun commentSortText(sort: CommentSort): String = when (sort) {
    CommentSort.HOT -> "按热度"
    CommentSort.TIME -> "按时间"
}
