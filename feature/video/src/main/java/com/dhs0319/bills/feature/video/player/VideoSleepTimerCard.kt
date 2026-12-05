package com.dhs0319.bills.feature.video.player

import android.os.Build
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.ViewGroup
import android.widget.NumberPicker
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.dhs0319.bills.core.designsystem.component.PlayerSettingGroup
import com.dhs0319.bills.core.designsystem.component.PlayerSettingHeader
import com.dhs0319.bills.core.designsystem.component.PlayerSettingOptions
import com.dhs0319.bills.core.designsystem.component.playerSettingControlColorScheme
import com.dhs0319.bills.core.model.VideoSleepTimerState
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.feature.video.formatDuration
import kotlinx.coroutines.delay

private val sleepTimerPresets = listOf(15, 30, 45, 60)
private val sleepTimerOptionLabels = listOf("关闭") + sleepTimerPresets.map { "$it 分钟" } + "自定义"

@Composable
internal fun VideoSleepTimerCard(viewModel: VideoViewModel) {
    val state by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    var showCustomDialog by rememberSaveable { mutableStateOf(false) }

    PlayerSettingGroup {
        PlayerSettingHeader(
            title = "定时播放",
            description = if (state.isCustom) {
                "自定义 ${state.durationMinutes} 分钟，到时自动暂停"
            } else {
                "到时自动暂停播放"
            },
            valueContent = { SleepTimerStatus(state) }
        )
        PlayerSettingOptions(
            options = sleepTimerOptionLabels,
            selectedIndex = when {
                state.durationMinutes == 0 -> 0
                state.isCustom -> 5
                else -> sleepTimerPresets.indexOf(state.durationMinutes) + 1
            },
            onSelect = { index ->
                when (index) {
                    0 -> viewModel.setSleepTimer(0)
                    5 -> showCustomDialog = true
                    else -> viewModel.setSleepTimer(sleepTimerPresets[index - 1])
                }
            },
            columns = 3
        )
    }

    if (showCustomDialog) {
        CustomSleepTimerDialog(
            initialMinutes = state.durationMinutes.takeIf { it > 0 },
            onDismiss = { showCustomDialog = false },
            onConfirm = { minutes ->
                viewModel.setSleepTimer(minutes, isCustom = true)
                showCustomDialog = false
            }
        )
    }
}

/** Only this label ticks; the timer card, its options and dialogs keep their existing composition. */
@Composable
private fun SleepTimerStatus(state: VideoSleepTimerState) {
    val text = when {
        state.durationMinutes > 0 -> {
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            val remainingSeconds by produceState(
                initialValue = state.remainingSeconds(SystemClock.elapsedRealtime()),
                key1 = state.deadlineElapsedRealtimeMs,
                key2 = lifecycle
            ) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        val nowMs = SystemClock.elapsedRealtime()
                        value = state.remainingSeconds(nowMs)
                        val remainingMs = state.deadlineElapsedRealtimeMs - nowMs
                        if (remainingMs <= 0L) break
                        delay(minOf(remainingMs, 1_000L))
                    }
                }
            }
            "剩余 ${formatDuration(remainingSeconds * 1_000L)}"
        }
        state.hasExpired -> "已结束"
        else -> "已关闭"
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun CustomSleepTimerDialog(
    initialMinutes: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initialDuration = (initialMinutes ?: 15).coerceIn(1, 23 * 60 + 59)
    var hours by rememberSaveable { mutableIntStateOf(initialDuration / 60) }
    var minutes by rememberSaveable { mutableIntStateOf(initialDuration % 60) }
    val durationMinutes = hours * 60 + minutes
    val controlColors = playerSettingControlColorScheme()

    VideoSettingsDialog(
        title = "自定义定时",
        onDismiss = onDismiss,
        actions = {
            Button(
                onClick = { if (durationMinutes > 0) onConfirm(durationMinutes) },
                enabled = durationMinutes > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = controlColors.primary,
                    contentColor = controlColors.onPrimary,
                    disabledContainerColor = controlColors.onSurface.copy(alpha = 0.12f),
                    disabledContentColor = controlColors.onSurface.copy(alpha = 0.38f)
                ),
                shape = RoundedCornerShape(percent = 50)
            ) {
                Text("开始计时")
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "到时自动暂停播放",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DurationNumberPicker(
                    value = hours,
                    range = 0..23,
                    label = "小时",
                    onValueChange = { hours = it },
                    modifier = Modifier.weight(1f)
                )
                DurationNumberPicker(
                    value = minutes,
                    range = 0..59,
                    label = "分钟",
                    onValueChange = { minutes = it },
                    modifier = Modifier.weight(1f)
                )
            }
            if (durationMinutes == 0) {
                Text(
                    text = "请选择大于 0 的时长",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun DurationNumberPicker(
    value: Int,
    range: IntRange,
    label: String,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val pickerTheme = if (MaterialTheme.colorScheme.surfaceContainerHigh.luminance() < 0.5f) {
        android.R.style.Theme_Material
    } else {
        android.R.style.Theme_Material_Light
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box(Modifier.fillMaxWidth().height(144.dp)) {
            key(pickerTheme) {
                AndroidView(
                    factory = { context ->
                        NumberPicker(ContextThemeWrapper(context, pickerTheme)).apply {
                            minValue = range.first
                            maxValue = range.last
                            wrapSelectorWheel = true
                            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            contentDescription = label
                            setFormatter { it.toString().padStart(2, '0') }
                            setOnValueChangedListener { _, _, newValue ->
                                currentOnValueChange(newValue)
                            }
                        }
                    },
                    update = { picker ->
                        if (picker.value != value) picker.value = value
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && picker.textColor != textColor) {
                            picker.textColor = textColor
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
