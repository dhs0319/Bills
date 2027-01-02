package com.dhs0319.bills.core.designsystem.component

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

// 尺寸未知时先在当前窗口全屏，等播放器给出有效尺寸再决定是否旋转。
fun isLandscapeVideo(width: Int, height: Int): Boolean = height > 0 && width >= height

@Composable
fun fullscreenRotationActivity(): Activity? {
    val activity = LocalActivity.current ?: return null
    // 分屏切换会更新窗口配置，同一 Activity 也需要重新判断。
    return remember(activity, LocalConfiguration.current) {
        activity.takeUnless { it.isInMultiWindowMode }
    }
}

@Composable
fun PlayerFullscreenOrientationEffect(activity: Activity? = fullscreenRotationActivity()) {
    if (activity == null) return
    DisposableEffect(activity) {
        val previous = activity.requestedOrientation
        val target = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (previous != target) activity.requestedOrientation = target
        onDispose {
            if (previous != target && activity.requestedOrientation == target) {
                activity.requestedOrientation = previous
            }
        }
    }
}

@Composable
fun PlayerFullscreenSystemBarsEffect() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        val previous = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.systemBarsBehavior = previous
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
