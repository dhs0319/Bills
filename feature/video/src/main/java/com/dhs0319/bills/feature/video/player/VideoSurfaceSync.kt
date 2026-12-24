package com.dhs0319.bills.feature.video.player

import android.os.Build
import android.view.SurfaceControl
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.window.SurfaceSyncGroup
import androidx.annotation.RequiresApi
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView

// 仅在首帧、布局或输出面变化时工作。同一帧的多个回调共用一次校验。
@UnstableApi
internal class VideoSurfaceSync(
    private val view: PlayerView,
    private val surface: SurfaceView,
    private val player: Player
) : View.OnLayoutChangeListener, SurfaceHolder.Callback, Player.Listener, Runnable {
    private var pending = false
    private var retrying = false
    private var syncLayers = false

    init {
        view.addOnLayoutChangeListener(this)
        surface.addOnLayoutChangeListener(this)
        surface.holder.addCallback(this)
        player.addListener(this)
        schedule()
    }

    fun dispose() {
        cancel()
        player.removeListener(this)
        surface.holder.removeCallback(this)
        surface.removeOnLayoutChangeListener(this)
        view.removeOnLayoutChangeListener(this)
    }

    override fun onLayoutChange(
        v: View, left: Int, top: Int, right: Int, bottom: Int,
        oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
    ) {
        if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) schedule()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = schedule()
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = schedule()
    override fun surfaceDestroyed(holder: SurfaceHolder) = cancel()

    // 拖动进度也会派发首帧。尺寸正常时不需要为每次跳转创建同步组。
    override fun onRenderedFirstFrame() = schedule(sync = false)

    private fun schedule(sync: Boolean = true) {
        if (!surface.isAttachedToWindow) return
        if (sync) syncLayers = true
        if (pending) return
        pending = true
        surface.postOnAnimation(this)
    }

    private fun cancel() {
        if (pending) surface.removeCallbacks(this)
        pending = false
        retrying = false
        syncLayers = false
    }

    override fun run() {
        pending = false
        val holder = surface.holder
        if (view.player !== player || !surface.isAttachedToWindow || !holder.surface.isValid ||
            surface.width <= 0 || surface.height <= 0
        ) {
            cancel()
            return
        }
        val frame = holder.surfaceFrame
        val mismatch = frame.width() != surface.width || frame.height() != surface.height
        if (mismatch) {
            holder.setSizeFromLayout()
            surface.requestLayout()
        }
        // Android 14 已由 Media3 处理。Android 15 及以上即便尺寸一致也可能残留旧的图层变换。
        if ((syncLayers || mismatch) && Build.VERSION.SDK_INT >= 35 && surface.isHardwareAccelerated) {
            syncOnDraw()
        }
        syncLayers = false
        retrying = mismatch && !retrying
        if (retrying) schedule(sync = false)
    }

    @RequiresApi(35)
    private fun syncOnDraw() {
        val root = surface.rootSurfaceControl ?: return
        val group = SurfaceSyncGroup("BillsVideo")
        try {
            val added = group.add(root) {
                surface.invalidate()
                view.invalidate()
            }
            if (added) SurfaceControl.Transaction().use { root.applyTransactionOnDraw(it) }
        } finally {
            group.markSyncReady()
        }
    }
}
