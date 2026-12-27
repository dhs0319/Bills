package com.dhs0319.bills.feature.dynamic.card

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.More_vert
import com.dhs0319.bills.core.designsystem.component.AvatarImage
import com.dhs0319.bills.core.designsystem.component.DynamicStatsRow
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.LiveRoute
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.comment.component.CommentRichText
import kotlinx.coroutines.launch

@Composable
fun DynamicPostCard(
    item: DynamicItem,
    onOpenDynamic: (String) -> Unit,
    onOpenLive: (LiveRoute) -> Unit,
    onOpenVideo: (VideoTarget) -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    host: SpaceRoute? = null,
    hostAvatar: String? = null,
    extraMenuItems: (@Composable (dismiss: () -> Unit) -> Unit)? = null
) {
    val open = remember(item, onOpenDynamic, onOpenLive, onOpenVideo) {
        {
            val live = item.liveRoute
            val video = item.videoTarget
            when {
                live != null -> onOpenLive(live)
                video != null -> onOpenVideo(video)
                else -> onOpenDynamic(item.id)
            }
        }
    }
    val openSpace = if (host == null) onOpenSpace else remember(host, onOpenSpace) {
        { route: SpaceRoute ->
            val current = if (route.mid > 0L && host.mid > 0L) {
                route.mid == host.mid
            } else {
                !route.name.isNullOrBlank() && route.name == host.name
            }
            if (!current) onOpenSpace(route)
        }
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = open,
        modifier = modifier.fillMaxWidth(),
        shape = if (wide) MaterialTheme.shapes.medium else RectangleShape,
        color = colors.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PostHeader(item, host, hostAvatar, openSpace, extraMenuItems)
            val text = remember(item) { item.postText() }
            item.topic?.trim('#', ' ')?.takeIf { it.isNotBlank() && text?.startsWith("#$it") != true }?.let {
                Text("# $it", style = MaterialTheme.typography.titleSmall, color = colors.primary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!text.isNullOrBlank()) PostText(text, item.emotes, item.mentions, open, openSpace)
            PostMedia(item, open, openSpace)
            item.commentPreview?.let { comment ->
                val line = colors.outlineVariant
                Text(
                    comment, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.drawBehind {
                        val start = Offset(1.dp.toPx(), 0f)
                        drawLine(line, start, start.copy(y = size.height), strokeWidth = 2.dp.toPx())
                    }.padding(start = 9.dp)
                )
            }
            item.stats?.let {
                DynamicStatsRow(
                    stats = it, modifier = Modifier.padding(top = 3.dp, bottom = 2.dp),
                    showZeroCounts = true, distributeEvenly = true
                )
            }
        }
    }
}

@Composable
private fun PostHeader(
    item: DynamicItem,
    host: SpaceRoute?,
    hostAvatar: String?,
    onOpenSpace: (SpaceRoute) -> Unit,
    extraMenuItems: (@Composable (dismiss: () -> Unit) -> Unit)?
) {
    val colors = MaterialTheme.colorScheme
    val author = item.author
    val name = author?.name ?: host?.name ?: "未知作者"
    val route = item.spaceRoute
    val authorModifier = if (host == null && route != null) {
        Modifier.clickable(onClickLabel = "打开作者空间") { onOpenSpace(route) }
    } else Modifier
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        AvatarImage(author?.avatar ?: hostAvatar, name, authorModifier.size(40.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name, modifier = authorModifier, style = MaterialTheme.typography.titleSmall,
                color = colors.primary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val published = item.publishedText ?: author?.pubAction
            val location = author?.pubLocation
            val meta = when {
                location.isNullOrBlank() -> published
                published.isNullOrBlank() -> location
                else -> "$published · $location"
            }
            if (!meta.isNullOrBlank()) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        item.topTag?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = colors.primary,
                modifier = Modifier.background(colors.primary.copy(alpha = 0.12f), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 7.dp, vertical = 3.dp))
        }
        PostMenu(item.id, extraMenuItems)
    }
}

@Composable
private fun PostMenu(id: String, extraMenuItems: (@Composable (dismiss: () -> Unit) -> Unit)?) {
    // 首次点击后才创建菜单，关闭时保留退场动画。
    var show by remember { mutableStateOf<Boolean?>(null) }
    Box {
        IconButton(onClick = { show = true }, modifier = Modifier.size(32.dp)) {
            Icon(MaterialSymbols.Outlined.More_vert, "动态操作", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp))
        }
        val expanded = show ?: return@Box
        val clipboard = LocalClipboard.current
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        DropdownMenu(expanded = expanded, onDismissRequest = { show = false }) {
            extraMenuItems?.invoke { show = false }
            DropdownMenuItem(
                text = { Text("复制动态链接") },
                onClick = {
                    show = false
                    scope.launch {
                        val link = ClipData.newPlainText("动态链接", "https://t.bilibili.com/$id")
                        clipboard.setClipEntry(link.toClipEntry())
                        context.showAppToast("已复制动态链接")
                    }
                }
            )
        }
    }
}

private fun DynamicItem.postText(): String? = when (val post = body) {
    is DynamicBody.Draw -> post.text ?: desc ?: title
    is DynamicBody.Text -> post.text.ifBlank { desc ?: title }
    is DynamicBody.Unknown -> post.text ?: desc ?: title
    is DynamicBody.Archive -> (desc ?: post.text)?.takeUnless { it == post.title }
    is DynamicBody.Article -> (desc ?: post.text)?.takeUnless { it == post.title || it == post.subTitle }
    is DynamicBody.Live -> (desc ?: post.text)?.takeUnless { it == post.title }
    is DynamicBody.Forward -> post.text ?: desc
}

// Some older posts only supply the visible text. Keep email addresses and URLs out of the fallback.
private val plainMention = Regex("""(?:^|[\s，。！？、：:（(])[@＠]([\p{L}\p{N}_-]+)(?=$|[\s，。！？、：:）)！!,?])""")

@Composable
internal fun PostText(
    text: String,
    emotes: List<CommentEmote>,
    mentions: List<CommentUser>,
    open: () -> Unit,
    onOpenSpace: (SpaceRoute) -> Unit
) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val users = remember(text, mentions) {
        if (mentions.isNotEmpty() || ('@' !in text && '＠' !in text)) mentions
        else plainMention.findAll(text).map { CommentUser(0L, it.groupValues[1]) }.distinct().toList()
    }
    Column {
        CommentRichText(
            text = text, emotes = emotes, copyLabel = "动态",
            mentions = users,
            onOpenUser = { onOpenSpace(SpaceRoute(mid = it.mid, name = it.name)) },
            style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            maxLines = if (expanded) Int.MAX_VALUE else 5,
            onExpand = if (expanded) null else ({ expanded = true }),
            onTap = open
        )
        if (expanded) {
            Text(
                "收起", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.clickable { expanded = false }.padding(top = 4.dp, end = 12.dp)
            )
        }
    }
}
