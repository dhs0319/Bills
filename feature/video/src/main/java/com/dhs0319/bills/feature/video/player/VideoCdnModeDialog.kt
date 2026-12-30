package com.dhs0319.bills.feature.video.player

import androidx.compose.runtime.Composable
import com.dhs0319.bills.core.designsystem.component.SettingsChoiceDialog
import com.dhs0319.bills.core.model.VideoCdnMode

@Composable
internal fun VideoCdnModeDialog(
    currentMode: VideoCdnMode,
    onDismiss: () -> Unit,
    onSelect: (VideoCdnMode) -> Unit
) {
    SettingsChoiceDialog(
        title = "选择 CDN",
        supportingText = "${VideoCdnMode.entries.size} 条线路",
        options = VideoCdnMode.entries,
        selectedKey = currentMode.name,
        optionKey = { it.name },
        label = VideoCdnMode::label,
        description = VideoCdnMode::description,
        onDismiss = onDismiss,
        onSelect = onSelect
    )
}
