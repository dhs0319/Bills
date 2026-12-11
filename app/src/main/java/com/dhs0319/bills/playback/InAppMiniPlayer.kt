package com.dhs0319.bills.playback

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlinedfilled.Close
import com.composables.icons.materialsymbols.outlinedfilled.Fullscreen
import com.composables.icons.materialsymbols.outlinedfilled.Play_arrow
import com.dhs0319.bills.core.designsystem.component.BiliAsyncImage
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.icon.AppIcons
import com.dhs0319.bills.core.model.PlaybackState
import com.dhs0319.bills.core.model.StreamPlaybackSessionState
import com.dhs0319.bills.core.model.StreamPlaybackTarget
import com.dhs0319.bills.infra.player.BindPlayerView

private val MiniPlayerShape = RoundedCornerShape(12.dp)

@OptIn(UnstableApi::class)
@Composable
fun InAppMiniPlayer(
    player: Player?,
    target: StreamPlaybackTarget,
    sessionState: StreamPlaybackSessionState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit
) {
    val title = when (target) {
        is StreamPlaybackTarget.Video -> sessionState.title.takeIf(String::isNotBlank) ?: "视频播放"
        is StreamPlaybackTarget.Live -> target.route.title?.takeIf(String::isNotBlank)
            ?: "直播间 ${target.route.roomId}"
    }
    val subtitle = when (target) {
        is StreamPlaybackTarget.Video -> sessionState.subtitle.orEmpty()
        is StreamPlaybackTarget.Live -> target.route.ownerName.orEmpty()
    }
    val isLive = target is StreamPlaybackTarget.Live
    val playRequested = sessionState.playWhenReady &&
        sessionState.playbackState != PlaybackState.Ended && sessionState.playerError == null
    val cover = sessionState.cover?.takeIf(String::isNotBlank)
    val keepScreenOn = playRequested && sessionState.playerError == null
    val topScrim = remember {
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.58f), Color.Transparent))
    }
    val bottomScrim = remember {
        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onExpand),
        shape = MiniPlayerShape,
        color = Color.Black,
        shadowElevation = 8.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            MiniPlayerVideoSurface(player = player, keepScreenOn = keepScreenOn)

            if (!sessionState.hasRenderedFirstFrame && cover != null) {
                BiliAsyncImage(
                    url = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    variant = BiliImageVariant.Banner
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(topScrim)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(74.dp)
                    .background(bottomScrim)
            )

            MiniPlayerTopControls(
                isLive = isLive,
                onExpand = onExpand,
                onClose = onClose,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            MiniPlayerBottomControls(
                title = title,
                subtitle = subtitle,
                playRequested = playRequested,
                onTogglePlay = onTogglePlay,
                modifier = Modifier.align(Alignment.BottomStart)
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, Color.White.copy(alpha = 0.18f), MiniPlayerShape)
            )
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MiniPlayerVideoSurface(player: Player?, keepScreenOn: Boolean) {
    val context = LocalContext.current
    val playerView = remember(context) {
        PlayerView(context).apply {
            useController = false
            setEnableComposeSurfaceSyncWorkaround(true)
            setKeepContentOnPlayerReset(true)
        }
    }

    BindPlayerView(playerView, player)
    DisposableEffect(playerView, keepScreenOn) {
        playerView.keepScreenOn = keepScreenOn
        onDispose {
            if (playerView.keepScreenOn) playerView.keepScreenOn = false
        }
    }
    AndroidView(
        factory = { playerView },
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun MiniPlayerTopControls(
    isLive: Boolean,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isLive) LiveBadge()
        Spacer(modifier = Modifier.weight(1f))
        MiniPlayerIconButton(
            icon = MaterialSymbols.OutlinedFilled.Fullscreen,
            contentDescription = "展开播放器",
            onClick = onExpand
        )
        MiniPlayerIconButton(
            icon = MaterialSymbols.OutlinedFilled.Close,
            contentDescription = "关闭小窗",
            onClick = onClose
        )
    }
}

@Composable
private fun LiveBadge() {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.error,
        contentColor = MaterialTheme.colorScheme.onError
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(MaterialTheme.colorScheme.onError, CircleShape)
            )
            Text(text = "直播", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun MiniPlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 19.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(buttonSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun MiniPlayerBottomControls(
    title: String,
    subtitle: String,
    playRequested: Boolean,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playInteractionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 6.dp, top = 18.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .size(42.dp)
                .clickable(
                    interactionSource = playInteractionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onTogglePlay
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (playRequested) AppIcons.Pause else MaterialSymbols.OutlinedFilled.Play_arrow,
                contentDescription = if (playRequested) "暂停" else "播放",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
