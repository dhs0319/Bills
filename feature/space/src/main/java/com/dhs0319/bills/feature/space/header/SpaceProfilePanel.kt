package com.dhs0319.bills.feature.space.header

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Expand_less
import com.composables.icons.materialsymbols.outlined.Expand_more
import com.composables.icons.materialsymbols.outlinedfilled.Bolt
import com.composables.icons.materialsymbols.outlinedfilled.Verified
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.PreviewImage
import com.dhs0319.bills.core.designsystem.component.PreviewImageDialog
import com.dhs0319.bills.core.designsystem.component.SelectableText
import com.dhs0319.bills.core.designsystem.theme.LocalAnimations
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceVerification
import com.dhs0319.bills.feature.space.SpaceHeaderUiState

@Composable
internal fun SpaceProfilePanel(
    header: SpaceHeaderUiState,
    wide: Boolean,
    padding: PaddingValues,
    onOpenRelation: (Long, Int) -> Unit,
    onToggleFollow: () -> Unit,
    onToggleBlock: () -> Unit,
    animateEntry: Boolean
) {
    val profile = header.profile
    val background = MaterialTheme.colorScheme.background
    val motion = LocalAnimations.current
    var entering by remember { mutableStateOf(animateEntry && motion.enabled) }
    val contentModifier = if (entering) {
        var opacity by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            animate(0f, 1f, animationSpec = motion.mediumSpec) { value, _ -> opacity = value }
            entering = false
        }
        Modifier.graphicsLayer { alpha = opacity }
    } else Modifier
    Box(Modifier.fillMaxWidth()) {
        Box(Modifier.matchParentSize().padding(top = AvatarOverlap)
            .background(background, RoundedCornerShape(topStart = ProfileCorner, topEnd = ProfileCorner)))
        Column(contentModifier.fillMaxWidth().padding(padding).padding(bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProfileAvatar(profile)
                Column(Modifier.weight(1f).padding(top = AvatarOverlap + 8.dp)) {
                    SelectableText(
                        profile.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(top = 3.dp)
                    ) {
                        SelectableText(
                            "UID ${profile.mid}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ProfileBadge("Lv.${profile.level}")
                            profile.vipLabel?.let { ProfileBadge(it) }
                        }
                    }
                }
                if (wide) {
                    ProfileStats(profile, onOpenRelation, Modifier.padding(top = AvatarOverlap, end = 16.dp))
                }
                if (!header.isSelf) {
                    RelationButton(header, onToggleFollow, onToggleBlock)
                }
            }
            if (!wide) ProfileStats(profile, onOpenRelation)
            profile.verification?.let {
                ProfileVerification(it, Modifier.padding(top = if (wide) 12.dp else 0.dp, bottom = 6.dp))
            }
            if (profile.sign.isNotBlank()) {
                SelectableText(
                    profile.sign.trim(), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = if (wide && profile.verification == null) 12.dp else 0.dp, bottom = 4.dp)
                )
            }
            if (profile.tags.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    profile.tags.forEach { tag ->
                        SelectableText(tag, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileBadge(text: String) {
    Text(
        text, color = MaterialTheme.colorScheme.onSecondaryContainer,
        style = MaterialTheme.typography.labelSmall,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 5.dp, vertical = 1.dp)
    )
}

@Composable
private fun ProfileVerification(verification: SpaceVerification, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val prefix = if (verification.organization) "bilibili 机构认证" else "bilibili UP主认证"
    val description = verification.description
    val text = if (description.startsWith("bilibili", ignoreCase = true) && "认证" in description) {
        description
    } else "$prefix：$description"
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var multiline by remember(text) { mutableStateOf(false) }
    val action = if (expanded) "收起认证信息" else "展开认证信息"
    Row(
        modifier = modifier.fillMaxWidth().then(
            if (multiline) Modifier.clickable(onClickLabel = action) { expanded = !expanded } else Modifier
        ),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (verification.organization) {
            Icon(MaterialSymbols.OutlinedFilled.Verified, null, tint = Color(0xFF35A8E0),
                modifier = Modifier.padding(top = 2.dp).size(16.dp))
        } else {
            Icon(MaterialSymbols.OutlinedFilled.Bolt, null, tint = Color.White,
                modifier = Modifier.padding(top = 2.dp).size(16.dp)
                    .background(Color(0xFFFFC400), CircleShape).padding(2.dp))
        }
        Text(
            text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant, maxLines = if (expanded) Int.MAX_VALUE else 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { multiline = it.lineCount > 1 || it.hasVisualOverflow }
        )
        if (multiline) {
            Icon(
                if (expanded) MaterialSymbols.Outlined.Expand_less else MaterialSymbols.Outlined.Expand_more,
                contentDescription = action,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ProfileAvatar(profile: SpaceProfile) {
    val face = profile.face
    var preview by remember(face) { mutableStateOf(false) }
    AvatarImage(
        face, profile.name,
        Modifier.size(82.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background)
            .clickable(enabled = !face.isNullOrBlank()) { preview = true }.padding(3.dp)
    )
    if (preview && !face.isNullOrBlank()) {
        PreviewImageDialog(listOf(PreviewImage(url = face)), startIdx = 0, onDismiss = { preview = false })
    }
}

@Composable
private fun ProfileStats(profile: SpaceProfile, onOpenRelation: (Long, Int) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
        Stat("粉丝", profile.fansCount) { onOpenRelation(profile.mid, 1) }
        Stat("关注", profile.followingCount) { onOpenRelation(profile.mid, 0) }
        Stat("获赞", profile.likeCount)
    }
}

@Composable
private fun Stat(label: String, value: Long, onClick: (() -> Unit)? = null) {
    val action = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)
    Row(action.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(compactCount(value), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
            fontWeight = FontWeight.Bold, modifier = Modifier.alignByBaseline())
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline())
    }
}

@Composable
private fun RelationButton(header: SpaceHeaderUiState, onFollow: () -> Unit, onUnblock: () -> Unit) {
    val profile = header.profile
    val followed = profile.relation == 1
    val blocked = profile.relation == -1
    var confirm by remember { mutableStateOf(false) }
    val label = when {
        blocked -> "取消拉黑"
        followed && profile.guestRelation == 1 -> "互相关注"
        followed -> "已关注"
        profile.guestRelation == 1 -> "回关"
        else -> "＋ 关注"
    }
    Button(
        onClick = {
            when {
                blocked -> onUnblock()
                followed -> confirm = true
                else -> onFollow()
            }
        },
        enabled = header.canModify,
        modifier = Modifier.padding(top = AvatarOverlap),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        shape = ButtonDefaults.shape,
        colors = if (followed) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
    if (confirm) {
        RelationDialog("取消关注", profile.name, onFollow) { confirm = false }
    }
}

@Composable
internal fun RelationDialog(action: String, name: String, onConfirm: () -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(action) },
        text = { Text("确定要$action「$name」吗？") },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
        confirmButton = {
            TextButton(onClick = { dismiss(); onConfirm() }) {
                Text(action, color = MaterialTheme.colorScheme.error)
            }
        }
    )
}
