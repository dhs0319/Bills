package com.dhs0319.bills.feature.video

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoDetailResult
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.isSameEntry
import com.dhs0319.bills.core.playback.VideoPlaybackRestore
import com.dhs0319.bills.core.video.PlaybackDetailVersion
import com.dhs0319.bills.core.video.VideoFavoriteFolder
import com.dhs0319.bills.core.video.WebVideoDetails
import com.dhs0319.bills.feature.video.action.VideoActionUiState
import com.dhs0319.bills.feature.video.detail.FavoriteFolderSelection
import com.dhs0319.bills.feature.video.detail.VideoExtras

/** Passive state owned by one navigation entry. Playback and its jobs stay in the shared session. */
class VideoPageViewModel : ViewModel() {
    private var pendingTarget by mutableStateOf<VideoTarget?>(null)
    private var hasBoundPlayback = false
    private var presentation: VideoPagePresentation? = null
    private var extras: VideoExtras? = null
    private var extrasViewer = 0L
    private var departure: VideoPageDeparture? = null
    internal var actions = VideoActionUiState()
        private set
    internal var favoritePicker by mutableStateOf<FavoriteFolderSelection?>(null)

    fun onFavoriteFolderCreated(
        id: Long?,
        title: String,
        reload: ((List<VideoFavoriteFolder>) -> Unit) -> Unit
    ) {
        val picker = favoritePicker ?: return
        if (id != null) {
            picker.addCreated(VideoFavoriteFolder(id, title, mediaCount = 0, selected = false))
            return
        }
        // 创建接口缺少完整 ID 时，只勾选列表中唯一新增的同名收藏夹。
        reload { folders ->
            if (favoritePicker === picker) {
                picker.findCreated(title, folders)?.let(picker::addCreated)
            }
        }
    }

    internal fun canShowPlayback(routeTarget: VideoTarget, state: VideoPlaybackState): Boolean {
        val target = state.target ?: return false
        val expected = pendingTarget ?: if (hasBoundPlayback) return true else routeTarget
        return expected.matchesPlaybackTarget(target, state.ids)
    }

    internal fun bindPlayback() {
        hasBoundPlayback = true
        pendingTarget = null
    }

    internal fun rememberDetail(state: VideoPlaybackState, version: (Long) -> PlaybackDetailVersion) {
        val target = state.target ?: return
        val detail = state.detail ?: return
        if (state.detailLoading || state.detailError != null) return
        val previous = presentation
        if (previous?.detail?.detail === detail && previous.detail.ids == state.ids &&
            previous.detail.biz == state.biz && previous.target == target
        ) return
        // A part switch can reuse the same detail, including its original interaction version.
        val detailVersion = if (previous?.detail?.detail === detail && previous.detail.ids.aid == state.ids.aid) {
            previous.version
        } else version(state.ids.aid)
        presentation = VideoPagePresentation(target, VideoDetailResult(detail, state.ids, state.biz), detailVersion)
        if (!detail.needsWebExtras || extras?.aid != state.ids.aid) extras = null
    }

    internal fun rememberActions(state: VideoActionUiState, aid: Long) {
        if (state.initialized && state.aid == aid) actions = state
    }

    internal fun presentationFor(viewer: Long): VideoPagePresentation? =
        presentation?.takeIf { it.version.viewer == viewer }

    internal fun wasAudioOnly(viewer: Long): Boolean = departure?.let { it.viewer == viewer && it.audioOnly } == true

    internal fun extrasFor(aid: Long, viewer: Long, web: WebVideoDetails): VideoExtras {
        return extras?.takeIf { it.aid == aid && extrasViewer == viewer } ?: VideoExtras(web, aid).also {
            extras = it
            extrasViewer = viewer
        }
    }

    internal fun rememberDeparture(state: VideoPlaybackState, positionMs: Long, viewer: Long) {
        val target = state.target ?: return
        // Leaving during an episode change must not preview the previous video's metadata.
        if (presentation?.target != target) {
            presentation = null
            if (extras?.aid != state.ids.aid) extras = null
        }
        departure = VideoPageDeparture(
            target, viewer, state.isAudioOnly,
            positionMs.takeIf { state.playbackSource != null && state.playbackState != PlaybackState.Ended },
        )
    }

    internal fun restore(
        routeTarget: VideoTarget,
        viewer: Long,
        versionFor: (Long) -> PlaybackDetailVersion,
    ): VideoPlaybackRestore {
        val lastPage = presentationFor(viewer)
        val lastPlayback = departure?.takeIf { it.viewer == viewer }
        val target = lastPlayback?.target ?: lastPage?.target ?: routeTarget
        pendingTarget = target
        val detail = lastPage?.takeIf {
            it.target == target && it.version === versionFor(it.detail.ids.aid)
        }?.detail
        return VideoPlaybackRestore(target, detail, lastPlayback?.positionMs, lastPlayback?.audioOnly == true)
    }
}

internal class VideoPagePresentation(
    val target: VideoTarget,
    val detail: VideoDetailResult,
    val version: PlaybackDetailVersion,
)

private class VideoPageDeparture(
    val target: VideoTarget,
    val viewer: Long,
    val audioOnly: Boolean,
    val positionMs: Long?,
)

private fun VideoTarget.matchesPlaybackTarget(target: VideoTarget, ids: ResolvedVideoIds): Boolean {
    if (this == target) return true
    if (!isSameEntry(target)) return false
    return when (this) {
        is VideoTarget.Ugc -> cid <= 0 || cid == (target as VideoTarget.Ugc).cid || cid == ids.cid
        is VideoTarget.Pgc -> {
            target as VideoTarget.Pgc
            (epId <= 0 || epId == target.epId || epId == ids.epId) &&
                (cid <= 0 || cid == target.cid || cid == ids.cid)
        }
        is VideoTarget.Pugv -> epId <= 0 || epId == (target as VideoTarget.Pugv).epId || epId == ids.epId
    }
}

internal fun VideoPlaybackState.canDismissReturnCover(previousFrameCount: Long): Boolean =
    isAudioOnly || !waitingForPlay &&
        ((hasRenderedFirstFrame && renderedFrameCount != previousFrameCount) || error != null || playerError != null)
