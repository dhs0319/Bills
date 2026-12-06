package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.model.DanmakuConfig
import java.util.Locale
import kotlin.math.roundToInt

private val danmakuAreas = listOf(25, 50, 75, 100)
private val danmakuAreaLabels = danmakuAreas.map(::formatDanmakuArea)
private val danmakuDensityLabels = listOf(0, 1, 2).map(::formatDanmakuDensity)

@Composable
fun DanmakuSettingsSection(
    config: DanmakuConfig,
    onConfigChange: (DanmakuConfig) -> Unit,
    showTitle: Boolean = true
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showTitle) {
            Text(
                "弹幕设置",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        PlayerSettingGroup {
            PlayerSettingHeader(title = "显示区域", description = "仅影响滚动弹幕的显示范围")
            PlayerSettingOptions(
                options = danmakuAreaLabels,
                selectedIndex = danmakuAreas.indexOf(config.areaPercent),
                onSelect = { index ->
                    val areaPercent = danmakuAreas[index]
                    if (areaPercent != config.areaPercent) {
                        onConfigChange(config.copy(areaPercent = areaPercent))
                    }
                }
            )
        }

        PlayerSettingGroup(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            SliderSetting(
                title = "不透明度",
                value = config.opacity,
                valueRange = 0.1f..1f,
                steps = 8,
                valueLabel = ::formatPercent,
                onValueChangeCommitted = { onConfigChange(config.copy(opacity = it)) }
            )
            SettingDivider()
            SliderSetting(
                title = "字体大小",
                value = config.textScale,
                valueRange = 0.5f..2f,
                steps = 14,
                valueLabel = ::formatMultiple,
                onValueChangeCommitted = { onConfigChange(config.copy(textScale = it)) }
            )
            SettingDivider()
            SliderSetting(
                title = "字体粗细",
                value = config.fontWeight.coerceIn(300, 700).toFloat(),
                valueRange = 300f..700f,
                steps = 3,
                valueLabel = ::formatDanmakuFontWeight,
                onValueChangeCommitted = {
                    onConfigChange(config.copy(fontWeight = it.roundToInt()))
                }
            )
            SettingDivider()
            SliderSetting(
                title = "弹幕速度",
                value = config.speed,
                valueRange = 0.5f..2f,
                steps = 14,
                valueLabel = ::formatMultiple,
                onValueChangeCommitted = { onConfigChange(config.copy(speed = it)) }
            )
        }

        PlayerSettingGroup {
            PlayerSettingHeader(title = "弹幕密度", description = "控制同屏数量与防重叠策略")
            PlayerSettingOptions(
                options = danmakuDensityLabels,
                selectedIndex = config.densityLevel,
                onSelect = { densityLevel ->
                    if (densityLevel != config.densityLevel) {
                        onConfigChange(config.copy(densityLevel = densityLevel))
                    }
                }
            )
        }

        PlayerSettingGroup(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            SliderSetting(
                title = "智能云屏蔽",
                description = "等级越高，过滤越多低权重弹幕",
                value = config.weightFilterLevel.toFloat(),
                valueRange = 0f..10f,
                steps = 9,
                valueLabel = ::formatDanmakuWeightLevel,
                onValueChangeCommitted = {
                    onConfigChange(config.copy(weightFilterLevel = it.roundToInt()))
                }
            )
            SettingDivider()
            SwitchSetting(
                title = "重复弹幕合并",
                description = "短时间内的相同内容只显示一次",
                checked = config.mergeDuplicates,
                onCheckedChange = { onConfigChange(config.copy(mergeDuplicates = it)) }
            )
        }

        PlayerSettingGroup(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            SwitchSetting(
                title = "滚动弹幕",
                checked = config.showScrollRl,
                onCheckedChange = { onConfigChange(config.copy(showScrollRl = it)) }
            )
            SettingDivider()
            SwitchSetting(
                title = "顶部弹幕",
                checked = config.showTop,
                onCheckedChange = { onConfigChange(config.copy(showTop = it)) }
            )
            SettingDivider()
            SwitchSetting(
                title = "底部弹幕",
                checked = config.showBottom,
                onCheckedChange = { onConfigChange(config.copy(showBottom = it)) }
            )
        }
    }
}

@Composable
private fun SliderSetting(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: (Float) -> String,
    onValueChangeCommitted: (Float) -> Unit,
    description: String? = null
) {
    var sliderValue by remember(value) { mutableFloatStateOf(value) }
    val valueText = remember(sliderValue, valueLabel) { valueLabel(sliderValue) }

    Column(Modifier.padding(vertical = 6.dp)) {
        PlayerSettingHeader(title = title, description = description, value = valueText)
        PlayerSettingSlider(
            value = sliderValue,
            onValueChange = { sliderValue = it },
            onValueChangeFinished = {
                if (sliderValue != value) onValueChangeCommitted(sliderValue)
            },
            valueRange = valueRange,
            steps = steps,
            modifier = Modifier.fillMaxWidth().semantics {
                contentDescription = title
                stateDescription = valueText
            }
        )
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    description: String? = null
) {
    val controlColors = playerSettingControlColorScheme()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = controlColors.onPrimary,
                checkedTrackColor = controlColors.primary,
                uncheckedThumbColor = controlColors.outline,
                uncheckedTrackColor = controlColors.surfaceContainerHighest,
                uncheckedBorderColor = controlColors.outline
            )
        )
    }
}

@Composable
private fun SettingDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
}

private fun formatDanmakuArea(value: Int): String {
    return when (value) {
        25 -> "1/4屏"
        50 -> "半屏"
        75 -> "3/4屏"
        else -> "满屏"
    }
}

private fun formatDanmakuDensity(value: Int): String {
    return when (value) {
        0 -> "稀疏"
        2 -> "密集"
        else -> "标准"
    }
}

private fun formatDanmakuWeightLevel(value: Float): String {
    return "${value.roundToInt().coerceIn(0, 10)}级"
}

private fun formatDanmakuFontWeight(value: Float): String {
    return when ((value / 100f).roundToInt()) {
        3 -> "细体"
        5 -> "适中"
        6 -> "半粗"
        7 -> "粗体"
        else -> "普通"
    }
}

private fun formatPercent(value: Float): String {
    return "${(value * 100).toInt()}%"
}

private fun formatMultiple(value: Float): String {
    val normalized = if (value % 1f == 0f) {
        value.toInt().toString()
    } else {
        String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    }
    return "${normalized}x"
}
