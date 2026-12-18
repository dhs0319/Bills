package com.dhs0319.bills.feature.video.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Replay
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.SkeletonBlock
import com.dhs0319.bills.core.model.VideoOwner
import com.dhs0319.bills.core.model.VideoStaff

internal val TeamFollowButtonModifier = Modifier.size(28.dp)
internal val TeamFollowIconModifier = Modifier.size(16.dp)
private val CardPadding = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
private val SheetRowModifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
private val SheetPlaceholder = Modifier.size(64.dp, 32.dp)

private fun memberKey(index: Int, member: VideoStaff): Long =
    if (member.mid > 0L) member.mid else -1L - index

@Composable
internal fun VideoTeamPreview(
    members: List<VideoStaff>,
    followingByMid: Map<Long, Boolean>,
    followBusyMids: Set<Long>,
    viewer: Long,
    owner: VideoOwner?,
    extras: VideoExtras?,
    pageActive: Boolean,
    onRetryTeam: (() -> Unit)?,
    onOpenMember: (Long, String) -> Unit,
    onFollowClick: (Long) -> Unit
) {
    var sheetVisible by remember { mutableStateOf(false) }
    val openFromSheet: (Long, String) -> Unit = { mid, name ->
        sheetVisible = false
        onOpenMember(mid, name)
    }
    val memberRow: @Composable (VideoStaff, Boolean) -> Unit = { member, compact ->
        val following = followingByMid[member.mid]
        val sheetOwner = if (!compact && member.mid == owner?.mid) extras?.owner else null
        TeamMemberRow(
            member = member,
            following = following,
            followBusy = member.mid in followBusyMids,
            followedBy = sheetOwner?.isFollowedBy ?: member.isFollowedBy,
            viewer = viewer,
            onOpenMember = if (compact) onOpenMember else openFromSheet,
            onFollowClick = onFollowClick,
            onRetryTeam = if (following == null) onRetryTeam else null,
            compact = compact
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = "查看完整创作团队", role = Role.Button) { sheetVisible = true }
                .heightIn(min = 40.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "创作团队",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "共 ${members.size} 位",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Icon(
                imageVector = MaterialSymbols.Outlined.Chevron_right,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        val nameSize = MaterialTheme.typography.titleSmall.fontSize
        // 仅限制长昵称的卡片宽度，短昵称按内容收缩。
        val cardModifier = with(LocalDensity.current) {
            Modifier.widthIn(max = (100.dp + nameSize.toDp() * 6).coerceAtLeast(184.dp))
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(members, key = ::memberKey) { _, member ->
                Surface(
                    modifier = cardModifier,
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    memberRow(member, true)
                }
            }
        }
    }
    if (sheetVisible) {
        if (pageActive && extras != null && owner != null && viewer > 0L && viewer != owner.mid) {
            LaunchedEffect(extras, owner.mid) { extras.loadTeamOwner(owner) }
        }
        VideoTeamSheet(members, memberRow, onDismiss = { sheetVisible = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoTeamSheet(
    members: List<VideoStaff>,
    memberRow: @Composable (VideoStaff, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "创作团队",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "共 ${members.size} 位",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(members, key = ::memberKey) { _, member ->
                        memberRow(member, false)
                    }
                }
            }
        }
    }
}

@Composable
private fun TeamMemberRow(
    member: VideoStaff,
    following: Boolean?,
    followBusy: Boolean,
    viewer: Long,
    onOpenMember: (Long, String) -> Unit,
    onFollowClick: (Long) -> Unit,
    onRetryTeam: (() -> Unit)?,
    compact: Boolean,
    followedBy: Boolean
) {
    Row(
        modifier = if (compact) CardPadding else SheetRowModifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = !compact)
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = "查看个人空间") { onOpenMember(member.mid, member.name) }
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarImage(
                url = member.face,
                contentDescription = member.name,
                modifier = Modifier.size(if (compact) 34.dp else 42.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = member.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = member.role,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (member.mid > 0L && member.mid != viewer) {
            val actionSize = if (compact) TeamFollowButtonModifier else SheetPlaceholder
            when {
                following != null -> FollowButton(
                    following = following,
                    followedBy = followedBy,
                    busy = followBusy,
                    onClick = { onFollowClick(member.mid) },
                    compactName = member.name.takeIf { compact }
                )
                onRetryTeam != null -> IconButton(
                    onClick = onRetryTeam,
                    modifier = actionSize
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Replay,
                        contentDescription = "重试加载关注状态",
                        modifier = if (compact) TeamFollowIconModifier else Modifier.size(18.dp)
                    )
                }
                else -> SkeletonBlock(actionSize, CircleShape)
            }
        }
    }
}
