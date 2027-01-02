package com.dhs0319.bills.feature.video.player

import android.view.LayoutInflater
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.R as Media3UiR
import com.dhs0319.bills.core.designsystem.component.isLandscapeVideo
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.feature.video.R
import com.dhs0319.bills.infra.player.BindPlayerView

// 未知尺寸时等待解码结果，避免竖屏视频进全屏时先横过来再转回去。
internal val VideoPlaybackState.hasLandscapeVideo: Boolean
    get() {
        if (videoWidth > 0 && videoHeight > 0) return isLandscapeVideo(videoWidth, videoHeight)
        val stream = currentStream ?: return false
        return isLandscapeVideo(stream.width ?: 0, stream.height ?: 0)
    }

@UnstableApi
@Composable
internal fun VideoPlaybackSurface(
    player: Player,
    state: VideoPlaybackState,
    isFull: Boolean,
    mode: PlayerVideoResizeMode,
    overlay: @Composable (PlayerView) -> Unit
) {
    // 取流前不创建铺满外框的 Surface。渐进式视频可能没有宽高，仍需挂载才能出首帧。
    val stream = state.currentStream ?: return
    val context = LocalContext.current
    val root = LocalView.current
    val view = remember(context, root) {
        val playerView = LayoutInflater.from(context)
            .inflate(R.layout.video_playback_view, root as? ViewGroup, false) as PlayerView
        playerView.setEnableComposeSurfaceSyncWorkaround(true)
        // 只在首次测量前预设一次，后续换源、像素宽高比变化交给 Media3。
        val decoded = player.videoSize
        val width = stream.width ?: 0
        val height = stream.height ?: 0
        val aspect = when {
            decoded.width > 0 && decoded.height > 0 ->
                decoded.width * decoded.pixelWidthHeightRatio / decoded.height
            width > 0 && height > 0 -> width.toFloat() / height
            else -> 0f
        }
        if (aspect > 0f) {
            playerView.findViewById<AspectRatioFrameLayout>(Media3UiR.id.exo_content_frame).setAspectRatio(aspect)
        }
        playerView
    }
    val resizeMode = when (if (isFull) mode else PlayerVideoResizeMode.Fit) {
        PlayerVideoResizeMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        PlayerVideoResizeMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        PlayerVideoResizeMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }
    val keepScreenOn = state.playRequested
    BindPlayerView(view, player)
    AndroidView(
        factory = { view },
        update = {
            it.keepScreenOn = keepScreenOn
            it.resizeMode = resizeMode
        },
        modifier = Modifier.fillMaxSize()
    )

    DisposableEffect(view, player) {
        val surface = view.videoSurfaceView as? SurfaceView
        val sync = surface?.let { VideoSurfaceSync(view, it, player) }
        onDispose { sync?.dispose() }
    }
    overlay(view)
}
