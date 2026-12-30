package com.dhs0319.bills.feature.settings.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Check

@Composable
internal fun SettingColorDialog(
    title: String,
    colors: List<Pair<Color, String>>,
    selected: Color,
    onDismiss: () -> Unit,
    onSelect: (Color) -> Unit,
    previewColor: (Color) -> Color = { it }
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FlowRow(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                maxItemsInEachRow = 5
            ) {
                colors.forEach { (color, label) ->
                    val preview = remember(color, previewColor) { previewColor(color) }
                    val checked = color == selected
                    Box(
                        modifier = Modifier.size(48.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = label }
                            .selectable(checked, role = Role.RadioButton) {
                                if (!checked) onSelect(color)
                                onDismiss()
                            }
                            .padding(1.dp)
                            .background(preview, CircleShape)
                            .then(if (checked) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center
                    ) {
                        if (checked) {
                            Icon(
                                MaterialSymbols.OutlinedFilled.Check,
                                contentDescription = null,
                                tint = if (preview.luminance() > 0.18f) Color.Black else Color.White
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {}
    )
}
