package com.dhs0319.bills.feature.comment.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.sp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Thumb_up
import com.composables.icons.materialsymbols.outlinedfilled.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Thumb_up as FilledThumbUp
import com.dhs0319.bills.core.common.compactCount
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.PreviewImage
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.designsystem.icon.MirroredSymbols
import com.dhs0319.bills.core.designsystem.theme.LocalAppFontScale
import com.dhs0319.bills.core.model.CommentReply
import com.dhs0319.bills.core.model.CommentUser

private val CommentBodyStyle = TextStyle(fontSize = 15.sp, lineHeight = 22.sp)
private val CommentPreviewStyle = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun TextStyle.withThemeFontScale(base: TextStyle): TextStyle = base.merge(this).copy(
    fontSize = fontSize * LocalAppFontScale.current
)

internal sealed interface CommentReplyAction {
    data class Like(val reply: CommentReply) : CommentReplyAction
    data class Check(val rpid: Long) : CommentReplyAction
    data class Translate(val rpid: Long) : CommentReplyAction
    data class Delete(val reply: CommentReply) : CommentReplyAction
    data class Reply(val reply: CommentReply) : CommentReplyAction
    data class OpenReplies(val reply: CommentReply) : CommentReplyAction
    data class OpenConversation(val reply: CommentReply) : CommentReplyAction
    data class OpenUser(val user: CommentUser) : CommentReplyAction
    data class OpenOriginalContent(val reply: CommentReply) : CommentReplyAction
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommentReplyRow(
    reply: CommentReply,
    currentMid: Long,
    busy: Boolean,
    onAction: (CommentReplyAction) -> Unit,
    modifier: Modifier = Modifier,
    showReplies: Boolean = false,
    onSeekTo: ((Long) -> Unit)? = null,
    showConversation: Boolean = false
) {
    val isSelf = currentMid > 0L && reply.user.mid == currentMid
    val previewImages = remember(reply.pictures) {
        reply.pictures.map { picture ->
            PreviewImage(
                url = picture.url,
                width = picture.width,
                height = picture.height
            )
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "回复评论") {
                    onAction(CommentReplyAction.Reply(reply))
                }
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                onClick = { onAction(CommentReplyAction.OpenUser(reply.user)) },
                modifier = Modifier.size(34.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface
            ) {
                AvatarImage(
                    url = reply.user.face,
                    contentDescription = reply.user.name,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        modifier = Modifier.clickable {
                            onAction(CommentReplyAction.OpenUser(reply.user))
                        },
                        text = reply.user.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    reply.user.level?.let { level ->
                        ReplyBadge("Lv.$level")
                    }
                    reply.user.vipLabel?.takeIf(String::isNotBlank)?.let { vip ->
                        ReplyBadge(vip)
                    }
                    reply.user.medal?.let { medal ->
                        ReplyBadge(
                            if (medal.level > 0) {
                                "${medal.name} ${medal.level}"
                            } else {
                                medal.name
                            }
                        )
                    }
                }

                ReplyMessage(
                    reply = reply,
                    onAction = onAction,
                    onSeekTo = onSeekTo
                )

                if (previewImages.isNotEmpty()) {
                    CommentImageGrid(images = previewImages)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = reply.timeText.ifBlank { "刚刚" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                        reply.locationText.takeIf(String::isNotBlank)?.let { location ->
                            Text(
                                text = location,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }
                        ReplyEntryButton(
                            text = "回复",
                            onClick = { onAction(CommentReplyAction.Reply(reply)) }
                        )
                    }
                    ReplyLikeButton(
                        count = reply.likeCount,
                        liked = reply.isLiked,
                        busy = busy,
                        onClick = { onAction(CommentReplyAction.Like(reply)) }
                    )
                    ReplyMenuButton(
                        reply = reply,
                        busy = busy,
                        isSelf = isSelf,
                        onAction = onAction
                    )
                }
                if (showReplies && reply.replyCount > 0L) {
                    ReplyPreviews(reply = reply, onAction = onAction, onSeekTo = onSeekTo)
                }
                if (showConversation && reply.hasConversation) {
                    Text(
                        text = "查看对话",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clickable(onClickLabel = "查看对话列表") {
                                onAction(CommentReplyAction.OpenConversation(reply))
                            }
                            .padding(vertical = 6.dp)
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 44.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    }
}

@Composable
private fun ReplyPreviews(
    reply: CommentReply,
    onAction: (CommentReplyAction) -> Unit,
    onSeekTo: ((Long) -> Unit)?
) {
    val nameColor = MaterialTheme.colorScheme.onSurfaceVariant
    val upInlineContent = if (reply.previewReplies.any { it.isUp }) {
        rememberReplyBadgeInlineContent(REPLY_UP_BADGE_ID, "UP")
    } else {
        emptyMap()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(role = Role.Button, onClickLabel = "查看全部回复") {
                onAction(CommentReplyAction.OpenReplies(reply))
            }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        reply.previewReplies.take(2).forEach { preview ->
            CommentRichText(
                text = preview.message.ifBlank {
                    if (preview.pictures.isNotEmpty()) "[图片]" else ""
                },
                emotes = preview.emotes,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = "查看全部回复") {
                        onAction(CommentReplyAction.OpenReplies(reply))
                    },
                style = CommentPreviewStyle.withThemeFontScale(MaterialTheme.typography.bodyMedium).copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                mentions = preview.mentions,
                onOpenUser = { user -> onAction(CommentReplyAction.OpenUser(user)) },
                onTap = { onAction(CommentReplyAction.OpenReplies(reply)) },
                prefix = remember(preview.user.name, preview.isUp, nameColor) {
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = nameColor)) {
                            append(preview.user.name)
                        }
                        if (preview.isUp) {
                            append(" ")
                            appendInlineContent(REPLY_UP_BADGE_ID, "UP")
                        }
                        withStyle(SpanStyle(color = nameColor)) {
                            append("：")
                        }
                    }
                },
                prefixInlineContent = upInlineContent,
                onSeekTo = onSeekTo
            )
        }
        ReplyEntryButton(
            text = "共${compactCount(reply.replyCount)}条回复",
            onClick = { onAction(CommentReplyAction.OpenReplies(reply)) },
            filled = false
        )
    }
}

private const val REPLY_UP_BADGE_ID = "comment_preview_up_badge"

@Composable
private fun ReplyEntryButton(text: String, onClick: () -> Unit, filled: Boolean = true) {
    val contentColor = if (filled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .then(
                if (filled) Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
                else Modifier
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = if (filled) 6.dp else 0.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor
        )
        if (!filled) {
            Icon(
                imageVector = MirroredSymbols.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = contentColor
            )
        }
    }
}

@Composable
private fun ReplyLikeButton(count: Long, liked: Boolean, busy: Boolean, onClick: () -> Unit) {
    val color = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .padding(start = 10.dp)
            .clip(RoundedCornerShape(6.dp))
            .toggleable(value = liked, enabled = !busy, role = Role.Button, onValueChange = { onClick() })
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = if (liked) "取消点赞，$count 个赞" else "点赞，$count 个赞"
            },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (liked) MaterialSymbols.OutlinedFilled.FilledThumbUp else MaterialSymbols.Outlined.Thumb_up,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = color
        )
        Text(
            text = compactCount(count),
            style = MaterialTheme.typography.labelMedium,
            color = color
        )
    }
}

@Composable
private fun ReplyMessage(
    reply: CommentReply,
    onAction: (CommentReplyAction) -> Unit,
    onSeekTo: ((Long) -> Unit)?
) {
    val message = reply.message.takeIf(String::isNotBlank)
    val translated = reply.translatedMessage?.takeIf(String::isNotBlank)
    val showTopBadge = !reply.topLabel.isNullOrBlank()
    if (message == null && translated == null) {
        if (showTopBadge) ReplyBadge("置顶")
        return
    }
    val messageStyle = CommentBodyStyle.withThemeFontScale(MaterialTheme.typography.bodyLarge)
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        message?.let {
            ExpandableReplyText(
                reply = reply,
                text = it,
                style = messageStyle.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                onAction = onAction,
                showTopBadge = showTopBadge,
                onSeekTo = onSeekTo
            )
        }
        translated?.let {
            ExpandableReplyText(
                reply = reply,
                text = it,
                style = messageStyle.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                onAction = onAction,
                showTopBadge = showTopBadge && message == null,
                showParentPrefix = message == null,
                onSeekTo = onSeekTo
            )
        }
    }
}

private const val COLLAPSED_COMMENT_MAX_LINES = 6
private const val REPLY_TOP_BADGE_ID = "comment_top_badge"

@Composable
private fun ExpandableReplyText(
    reply: CommentReply,
    text: String,
    style: TextStyle,
    onAction: (CommentReplyAction) -> Unit,
    showTopBadge: Boolean = false,
    showParentPrefix: Boolean = true,
    onSeekTo: ((Long) -> Unit)? = null
) {
    var expanded by rememberSaveable(reply.rpid, text) { mutableStateOf(false) }
    var canExpand by remember(reply.rpid, text) { mutableStateOf(false) }
    val parent = remember(reply.parentName, reply.parentMid, showParentPrefix) {
        reply.parentName?.takeIf { showParentPrefix && it.isNotBlank() }?.let { name ->
            CommentUser(mid = reply.parentMid, name = name)
        }
    }
    val nameColor = MaterialTheme.colorScheme.primary
    val prefix = remember(showTopBadge, parent, nameColor) {
        buildAnnotatedString {
            if (showTopBadge) {
                appendInlineContent(REPLY_TOP_BADGE_ID, "置顶")
                append(" ")
            }
            if (parent != null) {
                append(buildReplyParentPrefix(parent, nameColor))
            }
        }
    }
    val mentions = remember(parent, reply.mentions) {
        if (parent == null) reply.mentions else listOf(parent) + reply.mentions
    }
    val prefixInlineContent = if (showTopBadge) {
        rememberReplyBadgeInlineContent(REPLY_TOP_BADGE_ID, "置顶")
    } else {
        emptyMap()
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CommentRichText(
            text = text,
            emotes = reply.emotes,
            style = style,
            maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_COMMENT_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
            mentions = mentions,
            onOpenUser = { user -> onAction(CommentReplyAction.OpenUser(user)) },
            onTap = { onAction(CommentReplyAction.Reply(reply)) },
            onTextLayout = { result ->
                canExpand = result.hasVisualOverflow || result.lineCount > COLLAPSED_COMMENT_MAX_LINES
            },
            prefix = prefix,
            prefixInlineContent = prefixInlineContent,
            onSeekTo = onSeekTo
        )
        if (canExpand) {
            Text(
                text = if (expanded) "收起" else "展开",
                style = style,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(
                        onClickLabel = if (expanded) "收起评论" else "展开评论",
                        role = Role.Button
                    ) { expanded = !expanded }
                    .padding(vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ReplyMenuButton(
    reply: CommentReply,
    busy: Boolean,
    isSelf: Boolean,
    onAction: (CommentReplyAction) -> Unit
) {
    var expanded by remember(reply.rpid) { mutableStateOf(false) }
    Box(modifier = Modifier.padding(start = 4.dp)) {
        IconButton(
            onClick = { expanded = true },
            enabled = !busy,
            modifier = Modifier.size(28.dp)
        ) {
            Icon(
                imageVector = MaterialSymbols.OutlinedFilled.More_vert,
                contentDescription = "评论操作",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ReplyActionsMenu(
            reply = reply,
            expanded = expanded,
            busy = busy,
            isSelf = isSelf,
            onDismiss = { expanded = false },
            onAction = onAction
        )
    }
}

@Composable
@Suppress("DEPRECATION")
private fun ReplyActionsMenu(
    reply: CommentReply,
    expanded: Boolean,
    busy: Boolean,
    isSelf: Boolean,
    onDismiss: () -> Unit,
    onAction: (CommentReplyAction) -> Unit
) {
    var confirmDelete by remember(reply.rpid) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text("回复评论") },
            onClick = {
                onDismiss()
                onAction(CommentReplyAction.Reply(reply))
            }
        )
        if (reply.message.isNotBlank()) {
            DropdownMenuItem(
                text = { Text("复制评论") },
                onClick = {
                    onDismiss()
                    clipboard.setText(AnnotatedString(reply.message))
                    context.showAppToast("已复制评论")
                }
            )
        }
        if (isSelf) {
            DropdownMenuItem(
                text = { Text("评论检查") },
                enabled = !busy,
                onClick = {
                    onDismiss()
                    onAction(CommentReplyAction.Check(reply.rpid))
                }
            )
        }
        DropdownMenuItem(
            text = { Text("评论翻译") },
            enabled = !busy,
            onClick = {
                onDismiss()
                onAction(CommentReplyAction.Translate(reply.rpid))
            }
        )
        if (isSelf) {
            DropdownMenuItem(
                text = { Text("删除评论") },
                enabled = !busy,
                onClick = {
                    onDismiss()
                    confirmDelete = true
                }
            )
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除评论") },
            text = { Text("确认删除这条评论吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onAction(CommentReplyAction.Delete(reply))
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun rememberReplyBadgeInlineContent(id: String, text: String): Map<String, InlineTextContent> {
    val size = rememberReplyBadgeSize(text)
    val density = LocalDensity.current
    return remember(id, text, size, density) {
        mapOf(
            id to InlineTextContent(
                placeholder = Placeholder(
                    width = with(density) { size.width.toSp() },
                    height = with(density) { size.height.toSp() },
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                ReplyBadge(text, size)
            }
        )
    }
}

@Composable
private fun rememberReplyBadgeSize(text: String): DpSize {
    val badgeStyle = MaterialTheme.typography.labelMedium
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Preserve the badge bounds from the original typography while shrinking its text.
    return remember(text, badgeStyle, textMeasurer, density) {
        val measured = textMeasurer.measure(text, badgeStyle, maxLines = 1, softWrap = false).size
        with(density) { DpSize(measured.width.toDp() + 8.dp, measured.height.toDp()) }
    }
}

@Composable
private fun ReplyBadge(text: String, size: DpSize = rememberReplyBadgeSize(text)) {
    val badgeStyle = MaterialTheme.typography.labelMedium
    Surface(
        modifier = Modifier.size(width = size.width, height = size.height),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(3.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                style = badgeStyle.copy(fontSize = badgeStyle.fontSize * 0.85f),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 4.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
