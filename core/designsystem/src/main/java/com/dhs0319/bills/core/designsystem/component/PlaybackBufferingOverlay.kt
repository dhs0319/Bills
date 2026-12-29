package com.dhs0319.bills.core.designsystem.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.dhs0319.bills.core.designsystem.R
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

@Composable
fun PlaybackBufferingOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    var delayedVisible by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            delay(BUFFERING_INDICATOR_DELAY_MS)
            delayedVisible = true
        } else {
            delayedVisible = false
        }
    }

    if (!delayedVisible) return

    val context = LocalContext.current
    val imageRequest = remember(context) {
        ImageRequest.Builder(context)
            .data(R.drawable.loading)
            .crossfade(false)
            .build()
    }

    AsyncImage(
        model = imageRequest,
        contentDescription = "正在加载",
        modifier = modifier
            .padding(16.dp)
            .size(32.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        colorFilter = ColorFilter.tint(Color.White)
    )
}

fun formatPlaybackDownloadSpeed(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0L) return "0 KB/s"
    if (bytesPerSecond < 1024 * 1024) return "${bytesPerSecond / 1024} KB/s"
    val tenths = (bytesPerSecond * 10.0 / (1024 * 1024)).roundToLong()
    return "${tenths / 10}.${tenths % 10} MB/s"
}

private const val BUFFERING_INDICATOR_DELAY_MS = 300L
