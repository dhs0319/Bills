package com.dhs0319.bills.infra.player.danmaku

import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.media3.ui.R as Media3UiR
import com.dhs0319.bills.core.model.DanmakuCanvasMode
import com.dhs0319.bills.core.model.DanmakuConfig
import com.dhs0319.bills.core.model.DanmakuSessionState
import com.dhs0319.bills.core.model.toDanmakuWindowId
import master.flame.danmaku.controller.IDanmakuView

enum class DanmakuRenderMode {
    Segmented,
    LiveAppend
}

// initial* 参数仅在首次创建时生效，后续状态通过 sync/syncLive 更新
@Composable
fun rememberDanmakuOverlayState(
    initialConfig: DanmakuConfig,
    initialPositionMs: Long,
    initialIsPlaying: Boolean,
    initialSpeed: Float,
    canvasMode: DanmakuCanvasMode = DanmakuCanvasMode.Hardware
): DanmakuOverlayState {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val supportedMode = canvasMode.supportedOn(Build.VERSION.SDK_INT)
    var hardwareFailed by remember(context, supportedMode) { mutableStateOf(false) }
    val hardware = supportedMode == DanmakuCanvasMode.Hardware && !hardwareFailed
    return remember(context, hardware, density) {
        val view = CanvasDanmakuView(context, hardware).apply {
            enableDanmakuDrawingCache(true)
            setDrawingThreadType(IDanmakuView.THREAD_TYPE_LOW_PRIORITY)
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            if (hardware) setHardwareFailureListener { hardwareFailed = true }
        }
        val danmakuContext = createDanmakuContext(density).apply {
            applyConfig(initialConfig, context)
        }
        val clock = DanmakuPlayerTimeProvider(initialPositionMs, initialIsPlaying, initialSpeed)
        DanmakuOverlayState(
            danmakuView = view,
            danmakuContext = danmakuContext,
            timeProvider = clock,
            session = DanmakuRenderSession(view, danmakuContext, clock),
            initialConfig = initialConfig
        )
    }
}

@Suppress("UnsafeOptInUsageError")
@UnstableApi
@Composable
fun DanmakuLayer(
    playerView: PlayerView,
    overlayState: DanmakuOverlayState,
    danmakuState: DanmakuSessionState,
    danmakuConfig: DanmakuConfig,
    positionMs: Long,
    isPlaying: Boolean,
    speed: Float,
    seekEventId: Long,
    hasSource: Boolean,
    renderMode: DanmakuRenderMode = DanmakuRenderMode.Segmented,
    manageLifecycle: Boolean = true
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    if (manageLifecycle) {
        DisposableEffect(overlayState) {
            onDispose {
                overlayState.release()
            }
        }
    }

    DisposableEffect(playerView, overlayState) {
        val view = overlayState.danmakuView
        val host = playerView.overlayFrameLayout ?: playerView
        val parent = view.parent as? ViewGroup
        if (parent !== host) {
            parent?.removeView(view)
            host.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        } else {
            val lp = view.layoutParams as? FrameLayout.LayoutParams
            if (
                lp == null ||
                lp.width != ViewGroup.LayoutParams.MATCH_PARENT ||
                lp.height != ViewGroup.LayoutParams.MATCH_PARENT
            ) {
                view.layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        }
        // Media3 centers the video frame inside the full-size player overlay.
        val frame = playerView.findViewById<View>(Media3UiR.id.exo_content_frame)
        fun updateBounds() {
            if (frame == null || frame.width == 0 || frame.height == 0) return
            view.setVideoBounds(frame.left, frame.top, frame.right, frame.bottom, playerView.width, playerView.height)
        }
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBounds() }
        frame?.addOnLayoutChangeListener(listener)
        updateBounds()
        onDispose {
            frame?.removeOnLayoutChangeListener(listener)
            (view.parent as? ViewGroup)?.removeView(view)
        }
    }

    when (renderMode) {
        DanmakuRenderMode.Segmented -> {
            val targetWindowId = positionMs.toDanmakuWindowId()
            LaunchedEffect(
                overlayState,
                danmakuState.sourceKey,
                targetWindowId,
                // The progress snapshot can lag a seek while sync reads the actual
                // player position. Never mask a newly published target window.
                danmakuState.window,
                danmakuState.prefetchWindow,
                danmakuConfig,
                isPlaying,
                speed,
                seekEventId,
                hasSource,
                visible
            ) {
                overlayState.sync(
                    danmakuState = danmakuState,
                    config = danmakuConfig,
                    positionMs = playerView.player?.currentPosition?.coerceAtLeast(0L) ?: positionMs,
                    isPlaying = isPlaying && visible,
                    speed = speed,
                    seekEventId = seekEventId,
                    hasSource = hasSource,
                    foreground = visible
                )
            }
        }

        DanmakuRenderMode.LiveAppend -> {
            LaunchedEffect(overlayState, danmakuConfig, isPlaying, speed, hasSource, visible) {
                overlayState.syncLive(
                    config = danmakuConfig,
                    isPlaying = isPlaying && visible,
                    speed = speed,
                    hasSource = hasSource,
                    foreground = visible
                )
            }
        }
    }
}
