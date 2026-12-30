package com.dhs0319.bills.feature.auth.login

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

internal class LoginCountdown(startMillis: Long, val durationSeconds: Long) {
    private val expiresAt = startMillis + durationSeconds * 1_000L

    fun remainingMillis(now: Long) = (expiresAt - now).coerceIn(0L, durationSeconds * 1_000L)

    fun remainingSeconds(now: Long) = (remainingMillis(now) + 999L) / 1_000L
}

// 只在对应登录方式可见且页面位于前台时更新，恢复时按截止时间重新计算。
@Composable
internal fun LoginCountdown.secondsLeft(): Long {
    var seconds by remember(this) { mutableLongStateOf(remainingSeconds(SystemClock.elapsedRealtime())) }
    if (seconds == 0L) return 0L
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(this, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                seconds = remainingSeconds(now)
                val remaining = remainingMillis(now)
                if (remaining == 0L) break
                delay((remaining - 1L) % 1_000L + 1L)
            }
        }
    }
    return seconds
}
