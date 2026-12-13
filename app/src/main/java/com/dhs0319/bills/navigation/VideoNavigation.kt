package com.dhs0319.bills.navigation

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoDownloadRequest
import com.dhs0319.bills.core.model.VideoResumePosition
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.isSameEntry
import com.dhs0319.bills.feature.video.VideoScreen
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.playback.PlaybackHostViewModel

const val VIDEO_ROUTE = "video"

private const val VIDEO_KIND_ARG = "kind"
private const val VIDEO_AID_ARG = "aid"
private const val VIDEO_CID_ARG = "cid"
private const val VIDEO_BVID_ARG = "bvid"
private const val VIDEO_EP_ID_ARG = "epId"
private const val VIDEO_SEASON_ID_ARG = "seasonId"
private const val VIDEO_SUB_TYPE_ARG = "subType"
private const val VIDEO_FROM_ARG = "from"
private const val VIDEO_FROM_SPMID_ARG = "fromSpmid"
private const val VIDEO_TRACK_ID_ARG = "trackId"
private const val VIDEO_REPORT_FLOW_DATA_ARG = "reportFlowData"
private const val VIDEO_TITLE_HINT_ARG = "titleHint"
private const val VIDEO_OWNER_NAME_HINT_ARG = "ownerNameHint"
private const val VIDEO_OWNER_MID_HINT_ARG = "ownerMidHint"
private const val VIDEO_COVER_HINT_ARG = "coverHint"
private const val VIDEO_OWNER_FACE_HINT_ARG = "ownerFaceHint"
private const val VIDEO_RESUME_POSITION_ARG = "resumePositionMs"
private const val VIDEO_RESUME_UPDATED_AT_ARG = "resumeUpdatedAtSec"

private const val VIDEO_ROUTE_PATTERN =
    "$VIDEO_ROUTE?$VIDEO_KIND_ARG={$VIDEO_KIND_ARG}" +
        "&$VIDEO_AID_ARG={$VIDEO_AID_ARG}" +
        "&$VIDEO_CID_ARG={$VIDEO_CID_ARG}" +
        "&$VIDEO_BVID_ARG={$VIDEO_BVID_ARG}" +
        "&$VIDEO_EP_ID_ARG={$VIDEO_EP_ID_ARG}" +
        "&$VIDEO_SEASON_ID_ARG={$VIDEO_SEASON_ID_ARG}" +
        "&$VIDEO_SUB_TYPE_ARG={$VIDEO_SUB_TYPE_ARG}" +
        "&$VIDEO_FROM_ARG={$VIDEO_FROM_ARG}" +
        "&$VIDEO_FROM_SPMID_ARG={$VIDEO_FROM_SPMID_ARG}" +
        "&$VIDEO_TRACK_ID_ARG={$VIDEO_TRACK_ID_ARG}" +
        "&$VIDEO_REPORT_FLOW_DATA_ARG={$VIDEO_REPORT_FLOW_DATA_ARG}" +
        "&$VIDEO_TITLE_HINT_ARG={$VIDEO_TITLE_HINT_ARG}" +
        "&$VIDEO_OWNER_NAME_HINT_ARG={$VIDEO_OWNER_NAME_HINT_ARG}" +
        "&$VIDEO_OWNER_MID_HINT_ARG={$VIDEO_OWNER_MID_HINT_ARG}" +
        "&$VIDEO_COVER_HINT_ARG={$VIDEO_COVER_HINT_ARG}" +
        "&$VIDEO_OWNER_FACE_HINT_ARG={$VIDEO_OWNER_FACE_HINT_ARG}" +
        "&$VIDEO_RESUME_POSITION_ARG={$VIDEO_RESUME_POSITION_ARG}" +
        "&$VIDEO_RESUME_UPDATED_AT_ARG={$VIDEO_RESUME_UPDATED_AT_ARG}"

fun NavController.navigateToVideo(
    target: VideoTarget,
    expandWatchLater: Boolean = false,
    resumeSession: Boolean = false
) {
    navigate(target.toRoute())
    // The session may already have advanced to another part by the time the page is composed.
    if (resumeSession) currentBackStackEntry?.savedStateHandle?.set(VIDEO_INITIALIZED_KEY, true)
    if (expandWatchLater) currentBackStackEntry?.savedStateHandle?.set(VIDEO_EXPAND_WATCH_LATER_KEY, true)
}

@OptIn(UnstableApi::class)
fun NavGraphBuilder.videoScreen(
    exitFade: State<FiniteAnimationSpec<Float>>,
    navController: NavController,
    videoViewModel: VideoViewModel,
    playbackHostViewModel: PlaybackHostViewModel,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenDownloadCache: () -> Unit,
    onStartDownload: (VideoDownloadRequest) -> Unit,
) {
    composable(
        route = VIDEO_ROUTE_PATTERN,
        arguments = videoNavArguments,
    ) { entry ->
        val target = entry.toVideoTarget()
        val currentTarget by playbackHostViewModel.currentTarget.collectAsStateWithLifecycle()
        val initialized = entry.savedStateHandle[VIDEO_INITIALIZED_KEY] ?: false

        DisposableEffect(entry) {
            val observer = LifecycleEventObserver { _, event ->
                if (
                    event == Lifecycle.Event.ON_RESUME &&
                    entry.savedStateHandle.remove<Boolean>(VIDEO_RESUME_PLAYBACK_KEY) == true
                ) {
                    videoViewModel.resume()
                }
            }
            entry.lifecycle.addObserver(observer)
            onDispose {
                entry.lifecycle.removeObserver(observer)
            }
        }

        LaunchedEffect(target, currentTarget, initialized) {
            // Closing a mini player during the page's exit animation must not reopen its stream.
            if (navController.currentBackStackEntry !== entry) return@LaunchedEffect
            val playingTarget = (currentTarget as? StreamPlaybackTarget.Video)?.target
            if (!initialized || playingTarget == null) {
                val playingState = videoViewModel.videoState.value
                val playingIds = playingState.ids
                val samePart = when (target) {
                    is VideoTarget.Ugc -> target.cid <= 0L || target.cid == playingIds.cid
                    is VideoTarget.Pgc -> target.epId <= 0L || target.epId == playingIds.epId
                    is VideoTarget.Pugv -> target.epId <= 0L || target.epId == playingIds.epId
                }
                val resumeChangedBeforePlayback = playingState.playbackSource == null &&
                    target.resumePosition != null && target.resumePosition != playingTarget?.resumePosition
                if (!target.isSameEntry(playingTarget) || !samePart || resumeChangedBeforePlayback) {
                    videoViewModel.openRoot(target)
                } else {
                    videoViewModel.onVideoOpened()
                }
                entry.savedStateHandle[VIDEO_INITIALIZED_KEY] = true
            }
        }

        VideoScreen(
            playbackSurfaceVisible = rememberPlaybackSurfaceVisible(exitFade.value),
            expandWatchLaterOnOpen = entry.savedStateHandle[VIDEO_EXPAND_WATCH_LATER_KEY] ?: false,
            onBack = onBack,
            onGoHome = onGoHome,
            onOpenSpace = { route ->
                entry.savedStateHandle[VIDEO_RESUME_PLAYBACK_KEY] = videoViewModel.pause()
                onOpenSpace(route)
            },
            onSearchTag = { tag ->
                if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                    entry.savedStateHandle[VIDEO_RESUME_PLAYBACK_KEY] = videoViewModel.pause()
                    onSearchTag(tag)
                }
            },
            onOpenDownloadCache = onOpenDownloadCache,
            onStartDownload = onStartDownload,
            viewModel = videoViewModel,
        )
    }
}

// SurfaceViews cannot follow the page alpha. Keep the frame while the previous page is
// being composed, then remove both surfaces when the detail page is halfway faded out.
@Composable
internal fun AnimatedVisibilityScope.rememberPlaybackSurfaceVisible(
    exitFade: FiniteAnimationSpec<Float>
): State<Boolean> {
    val pageAlpha = transition.animateFloat(
        transitionSpec = { if (targetState == EnterExitState.PostExit) exitFade else snap() },
        label = "Video detail exit opacity"
    ) { if (it == EnterExitState.PostExit) 0f else 1f }
    return remember(pageAlpha) { derivedStateOf { pageAlpha.value > 0.5f } }
}

private const val VIDEO_INITIALIZED_KEY = "video_initialized"
private const val VIDEO_EXPAND_WATCH_LATER_KEY = "video_expand_watch_later"
private const val VIDEO_RESUME_PLAYBACK_KEY = "video_resume_playback"

private val videoNavArguments = listOf(
    navArgument(VIDEO_KIND_ARG) { type = NavType.StringType },
    navArgument(VIDEO_AID_ARG) { type = NavType.LongType; defaultValue = 0L },
    navArgument(VIDEO_CID_ARG) { type = NavType.LongType; defaultValue = 0L },
    navArgument(VIDEO_BVID_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_EP_ID_ARG) { type = NavType.LongType; defaultValue = 0L },
    navArgument(VIDEO_SEASON_ID_ARG) { type = NavType.LongType; defaultValue = -1L },
    navArgument(VIDEO_SUB_TYPE_ARG) { type = NavType.IntType; defaultValue = -1 },
    navArgument(VIDEO_FROM_ARG) { type = NavType.StringType; defaultValue = VideoTargetTool.FROM_FEED },
    navArgument(VIDEO_FROM_SPMID_ARG) { type = NavType.StringType; defaultValue = VideoTargetTool.FROM_SPMID_FEED },
    navArgument(VIDEO_TRACK_ID_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_REPORT_FLOW_DATA_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_TITLE_HINT_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_OWNER_NAME_HINT_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_OWNER_MID_HINT_ARG) { type = NavType.LongType; defaultValue = -1L },
    navArgument(VIDEO_COVER_HINT_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_OWNER_FACE_HINT_ARG) { type = NavType.StringType; defaultValue = "" },
    navArgument(VIDEO_RESUME_POSITION_ARG) { type = NavType.LongType; defaultValue = -1L },
    navArgument(VIDEO_RESUME_UPDATED_AT_ARG) { type = NavType.LongType; defaultValue = 0L },
)

private fun VideoTarget.toRoute(): String {
    val values = when (this) {
        is VideoTarget.Ugc -> VideoRouteValues("ugc", aid, cid, bvid.orEmpty(), 0L, -1L, -1)
        is VideoTarget.Pgc -> VideoRouteValues("pgc", aid, cid, "", epId, seasonId ?: -1L, subType ?: -1)
        is VideoTarget.Pugv -> VideoRouteValues("pugv", aid, 0L, "", epId, seasonId ?: -1L, -1)
    }
    return "$VIDEO_ROUTE?$VIDEO_KIND_ARG=${values.kind}" +
        "&$VIDEO_AID_ARG=${values.aid}" +
        "&$VIDEO_CID_ARG=${values.cid}" +
        "&$VIDEO_BVID_ARG=${values.bvid.encode()}" +
        "&$VIDEO_EP_ID_ARG=${values.epId}" +
        "&$VIDEO_SEASON_ID_ARG=${values.seasonId}" +
        "&$VIDEO_SUB_TYPE_ARG=${values.subType}" +
        "&$VIDEO_FROM_ARG=${src.from.encode()}" +
        "&$VIDEO_FROM_SPMID_ARG=${src.fromSpmid.encode()}" +
        "&$VIDEO_TRACK_ID_ARG=${src.trackId.orEmpty().encode()}" +
        "&$VIDEO_REPORT_FLOW_DATA_ARG=${src.reportFlowData.orEmpty().encode()}" +
        "&$VIDEO_TITLE_HINT_ARG=${src.titleHint.orEmpty().encode()}" +
        "&$VIDEO_OWNER_NAME_HINT_ARG=${src.ownerNameHint.orEmpty().encode()}" +
        "&$VIDEO_OWNER_MID_HINT_ARG=${src.ownerMidHint ?: -1L}" +
        "&$VIDEO_COVER_HINT_ARG=${src.coverHint.orEmpty().encode()}" +
        "&$VIDEO_OWNER_FACE_HINT_ARG=${src.ownerFaceHint.orEmpty().encode()}" +
        "&$VIDEO_RESUME_POSITION_ARG=${resumePosition?.positionMs ?: -1L}" +
        "&$VIDEO_RESUME_UPDATED_AT_ARG=${resumePosition?.updatedAtSec ?: 0L}"
}

private data class VideoRouteValues(
    val kind: String,
    val aid: Long,
    val cid: Long,
    val bvid: String,
    val epId: Long,
    val seasonId: Long,
    val subType: Int,
)

private fun NavBackStackEntry.toVideoTarget(): VideoTarget {
    val args = arguments ?: error("Missing video route arguments")
    val src = VideoSrc(
        from = args.getString(VIDEO_FROM_ARG).orEmpty(),
        fromSpmid = args.getString(VIDEO_FROM_SPMID_ARG).orEmpty(),
        trackId = args.getString(VIDEO_TRACK_ID_ARG).orEmpty().ifBlank { null },
        reportFlowData = args.getString(VIDEO_REPORT_FLOW_DATA_ARG).orEmpty().ifBlank { null },
        titleHint = args.getString(VIDEO_TITLE_HINT_ARG).orEmpty().ifBlank { null },
        ownerNameHint = args.getString(VIDEO_OWNER_NAME_HINT_ARG).orEmpty().ifBlank { null },
        ownerMidHint = args.getLong(VIDEO_OWNER_MID_HINT_ARG).takeIf { it > 0L },
        coverHint = args.getString(VIDEO_COVER_HINT_ARG).orEmpty().ifBlank { null },
        ownerFaceHint = args.getString(VIDEO_OWNER_FACE_HINT_ARG).orEmpty().ifBlank { null },
    )
    val aid = args.getLong(VIDEO_AID_ARG)
    val cid = args.getLong(VIDEO_CID_ARG)
    val epId = args.getLong(VIDEO_EP_ID_ARG)
    val seasonId = args.getLong(VIDEO_SEASON_ID_ARG).takeIf { it >= 0L }
    val resumePosition = args.getLong(VIDEO_RESUME_POSITION_ARG).takeIf { it >= 0L }?.let {
        VideoResumePosition(
            positionMs = it,
            updatedAtSec = args.getLong(VIDEO_RESUME_UPDATED_AT_ARG)
        )
    }
    return when (args.getString(VIDEO_KIND_ARG)) {
        "ugc" -> VideoTarget.Ugc(
            aid = aid,
            cid = cid,
            bvid = args.getString(VIDEO_BVID_ARG).orEmpty().ifBlank { null },
            src = src,
            resumePosition = resumePosition,
        )

        "pgc" -> VideoTarget.Pgc(
            aid = aid,
            cid = cid,
            epId = epId,
            seasonId = seasonId,
            subType = args.getInt(VIDEO_SUB_TYPE_ARG).takeIf { it >= 0 },
            src = src,
            resumePosition = resumePosition,
        )

        "pugv" -> VideoTarget.Pugv(
            aid = aid,
            epId = epId,
            seasonId = seasonId,
            src = src,
            resumePosition = resumePosition,
        )

        else -> error("Unsupported video route")
    }
}

private fun String.encode(): String = Uri.encode(this)
