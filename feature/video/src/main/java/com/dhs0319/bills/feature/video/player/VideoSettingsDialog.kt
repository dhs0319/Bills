package com.dhs0319.bills.feature.video.player

import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dhs0319.bills.core.designsystem.component.PlayerSettingsDialog

@Composable
internal fun VideoSettingsDialog(
    title: String,
    onDismiss: () -> Unit,
    supportingText: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    PlayerSettingsDialog(
        title = title,
        onDismiss = onDismiss,
        supportingText = supportingText,
        actions = actions,
        content = content
    )
}
