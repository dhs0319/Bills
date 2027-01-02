package com.dhs0319.bills.navigation

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.media3.common.util.UnstableApi
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.core.model.VideoDownloadRequest
import com.dhs0319.bills.core.model.VideoResumePosition
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.navigation.LocalPageStack
import com.dhs0319.bills.feature.favorite.navigation.consumeCreatedFavoriteFolder
import com.dhs0319.bills.feature.favorite.navigation.navigateToCreateFavoriteFolder
import com.dhs0319.bills.feature.video.VideoScreen
import com.dhs0319.bills.feature.video.VideoPageViewModel
import com.dhs0319.bills.feature.video.VideoViewModel
import com.dhs0319.bills.playback.PlaybackHostViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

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
        "&$VIDEO_RESUME_POSITION_ARG={$VIDEO_RESUME_POSITION_ARG}" +
        "&$VIDEO_RESUME_UPDATED_AT_ARG={$VIDEO_RESUME_UPDATED_AT_ARG}"

fun NavController.navigateToVideo(
    target: VideoTarget,
    expandWatchLater: Boolean = false
): NavBackStackEntry {
    navigate(target.toRoute())
    return checkNotNull(currentBackStackEntry).also { entry ->
        if (expandWatchLater) entry.savedStateHandle[VIDEO_EXPAND_WATCH_LATER_KEY] = true
    }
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
        val page: VideoPageViewModel = viewModel(viewModelStoreOwner = entry)
        val routeTarget = remember(entry) { entry.toVideoTarget() }
        ObserveActiveVideoEntry(entry, navController, playbackHostViewModel.currentTarget) { hasVideo ->
            entry.consumeCreatedFavoriteFolder { id, title ->
                page.onFavoriteFolderCreated(id, title, videoViewModel::loadFavoriteFolders)
            }
            val ownsSession = playbackHostViewModel.videoSessionEntryId == entry.id
            val resumePlayback = entry.savedStateHandle.get<Boolean>(VIDEO_RESUME_PLAYBACK_KEY)
            if (ownsSession && hasVideo) {
                entry.savedStateHandle.remove<Boolean>(VIDEO_RESUME_PLAYBACK_KEY)
                if (resumePlayback == true) videoViewModel.resume()
            } else {
                if (!ownsSession) {
                    playbackHostViewModel.hide()
                    playbackHostViewModel.videoSessionEntryId = entry.id
                }
                if (videoViewModel.restoreRootIfNeeded(routeTarget, !ownsSession, resumePlayback, page)) {
                    entry.savedStateHandle.remove<Boolean>(VIDEO_RESUME_PLAYBACK_KEY)
                }
            }
        }

        val pages = LocalPageStack.current
        VideoScreen(
            // Only the session owner can mount a player. Cover-only pages need no surface animation.
            playbackSurfaceVisible = { isPlaybackSurfaceVisible(exitFade.value) },
            ownsPlaybackSession = playbackHostViewModel.videoSessionEntryId == entry.id,
            pageActive = pages.current === entry,
            exiting = pages.isExiting(entry),
            animated = pages.animated,
            page = page,
            routeTarget = routeTarget,
            expandWatchLaterOnOpen = entry.savedStateHandle[VIDEO_EXPAND_WATCH_LATER_KEY] ?: false,
            onBack = { if (navController.currentBackStackEntry === entry) onBack() },
            onGoHome = { if (navController.currentBackStackEntry === entry) onGoHome() },
            onOpenSpace = { route ->
                if (navController.currentBackStackEntry === entry) {
                    entry.savedStateHandle[VIDEO_RESUME_PLAYBACK_KEY] = videoViewModel.pause(page)
                    onOpenSpace(route)
                }
            },
            onSearchTag = { tag ->
                if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                    entry.savedStateHandle[VIDEO_RESUME_PLAYBACK_KEY] = videoViewModel.pause(page)
                    onSearchTag(tag)
                }
            },
            onCreateFavoriteFolder = {
                if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                    entry.savedStateHandle[VIDEO_RESUME_PLAYBACK_KEY] = videoViewModel.pause(page)
                    navController.navigateToCreateFavoriteFolder()
                }
            },
            onOpenDownloadCache = onOpenDownloadCache,
            onStartDownload = onStartDownload,
            viewModel = videoViewModel,
        )
    }
}

@Composable
internal fun ObserveActiveVideoEntry(
    entry: NavBackStackEntry,
    navController: NavController,
    currentTarget: StateFlow<StreamPlaybackTarget?>,
    onActive: (hasVideo: Boolean) -> Unit,
) {
    val handleActive by rememberUpdatedState(onActive)
    LaunchedEffect(entry, navController, currentTarget) {
        // A predictive back preview can compose this entry while the space page is still on top.
        entry.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            currentTarget.map { it is StreamPlaybackTarget.Video }.distinctUntilChanged().collect { hasVideo ->
                if (navController.currentBackStackEntry === entry) handleActive(hasVideo)
            }
        }
    }
}

// SurfaceViews cannot follow the page alpha. Keep the frame while the previous page is
// being composed, then remove both surfaces when the detail page is halfway faded out.
@Composable
internal fun AnimatedVisibilityScope.isPlaybackSurfaceVisible(
    exitFade: FiniteAnimationSpec<Float>
): Boolean {
    val pageAlpha = transition.animateFloat(
        transitionSpec = { if (targetState == EnterExitState.PostExit) exitFade else snap() },
        label = "Video detail exit opacity"
    ) { if (it == EnterExitState.PostExit) 0f else 1f }
    return remember(pageAlpha) { derivedStateOf { pageAlpha.value > 0.5f } }.value
}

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
    navArgument(VIDEO_RESUME_POSITION_ARG) { type = NavType.LongType; defaultValue = -1L },
    navArgument(VIDEO_RESUME_UPDATED_AT_ARG) { type = NavType.LongType; defaultValue = 0L },
)

// Preview hints stay in the playback session. The route only needs to restore playback.
private fun VideoTarget.toRoute(): String = buildString {
    append("$VIDEO_ROUTE?$VIDEO_KIND_ARG=")
    when (val target = this@toRoute) {
        is VideoTarget.Ugc -> {
            append("ugc&$VIDEO_AID_ARG=").append(target.aid)
            if (target.cid != 0L) append("&$VIDEO_CID_ARG=").append(target.cid)
            target.bvid?.let { append("&$VIDEO_BVID_ARG=").append(it.encode()) }
        }
        is VideoTarget.Pgc -> {
            append("pgc&$VIDEO_AID_ARG=").append(target.aid)
            if (target.cid != 0L) append("&$VIDEO_CID_ARG=").append(target.cid)
            append("&$VIDEO_EP_ID_ARG=").append(target.epId)
            target.seasonId?.let { append("&$VIDEO_SEASON_ID_ARG=").append(it) }
            target.subType?.let { append("&$VIDEO_SUB_TYPE_ARG=").append(it) }
        }
        is VideoTarget.Pugv -> {
            append("pugv&$VIDEO_AID_ARG=").append(target.aid)
            append("&$VIDEO_EP_ID_ARG=").append(target.epId)
            target.seasonId?.let { append("&$VIDEO_SEASON_ID_ARG=").append(it) }
        }
    }
    if (src.from != VideoTargetTool.FROM_FEED) append("&$VIDEO_FROM_ARG=").append(src.from.encode())
    if (src.fromSpmid != VideoTargetTool.FROM_SPMID_FEED) append("&$VIDEO_FROM_SPMID_ARG=").append(src.fromSpmid.encode())
    src.trackId?.let { append("&$VIDEO_TRACK_ID_ARG=").append(it.encode()) }
    src.reportFlowData?.let { append("&$VIDEO_REPORT_FLOW_DATA_ARG=").append(it.encode()) }
    resumePosition?.let {
        append("&$VIDEO_RESUME_POSITION_ARG=").append(it.positionMs)
        append("&$VIDEO_RESUME_UPDATED_AT_ARG=").append(it.updatedAtSec)
    }
}

private fun NavBackStackEntry.toVideoTarget(): VideoTarget {
    val args = arguments ?: error("Missing video route arguments")
    val src = VideoSrc(
        from = args.getString(VIDEO_FROM_ARG).orEmpty(),
        fromSpmid = args.getString(VIDEO_FROM_SPMID_ARG).orEmpty(),
        trackId = args.getString(VIDEO_TRACK_ID_ARG).orEmpty().ifBlank { null },
        reportFlowData = args.getString(VIDEO_REPORT_FLOW_DATA_ARG).orEmpty().ifBlank { null },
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
