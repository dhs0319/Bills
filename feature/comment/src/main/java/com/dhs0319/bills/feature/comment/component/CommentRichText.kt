package com.dhs0319.bills.feature.comment.component

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import com.dhs0319.bills.core.designsystem.component.BiliAsyncImage
import com.dhs0319.bills.core.designsystem.component.BiliImageVariant
import com.dhs0319.bills.core.designsystem.component.showAppToast
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentUser

private val COMMENT_EMOTE_REGEX = Regex("(\\[[^]]+])")
private val COMMENT_TIMESTAMP_REGEX = Regex(
    """(?<![0-9:：])(?:[0-9]{1,3}[:：][0-5][0-9][:：][0-5][0-9]|[0-9]{1,3}[:：][0-5][0-9])(?![0-9:：])"""
)
private const val MENTION_TAG = "comment_mention"
private const val TIMESTAMP_TAG = "comment_timestamp"
internal const val EXPAND_TAG = "comment_expand"
private val mentionPrefixes = charArrayOf('@', '＠')
private val emptyPrefix = AnnotatedString("")

internal data class ParsedCommentText(
    val text: AnnotatedString,
    val emotes: List<ParsedCommentEmote>
)

internal data class ParsedCommentEmote(
    val id: String,
    val emote: CommentEmote
)

/** Build once for a conversation and share the lookup across its message bubbles. */
class CommentEmoteCatalog(emotes: List<CommentEmote>) {
    internal val byToken: Map<String, CommentEmote> = buildMap {
        emotes.forEach { if (it.url.isNotBlank()) put(it.text, it) }
    }
}

private val EMPTY_EMOTE_CATALOG = CommentEmoteCatalog(emptyList())

@Composable
@Suppress("DEPRECATION")
fun CommentRichText(
    text: String,
    emotes: List<CommentEmote>,
    modifier: Modifier = Modifier,
    style: TextStyle,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    copyLabel: String = "评论",
    onTap: (() -> Unit)? = null,
    mentions: List<CommentUser> = emptyList(),
    onOpenUser: ((CommentUser) -> Unit)? = null,
    emoteCatalog: CommentEmoteCatalog? = null,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    prefix: AnnotatedString = emptyPrefix,
    prefixInlineContent: Map<String, InlineTextContent> = emptyMap(),
    onSeekTo: ((Long) -> Unit)? = null,
    onExpand: (() -> Unit)? = null
) {
    val mentionColor = MaterialTheme.colorScheme.primary
    val catalog = emoteCatalog ?: if (emotes.isEmpty()) EMPTY_EMOTE_CATALOG
    else remember(emotes) { CommentEmoteCatalog(emotes) }
    val parsed = remember(text, catalog, mentions, mentionColor) {
        parseCommentText(text, catalog, mentions, mentionColor)
    }
    val timestampLinksEnabled = onSeekTo != null
    val displayText = remember(prefix, parsed.text, timestampLinksEnabled, mentionColor) {
        val message = if (timestampLinksEnabled) {
            annotateCommentTimestamps(parsed.text, mentionColor)
        } else {
            parsed.text
        }
        if (prefix.isEmpty()) message else prefix + message
    }
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnOpenUser by rememberUpdatedState(onOpenUser)
    val currentOnSeekTo by rememberUpdatedState(onSeekTo)
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentMentions by rememberUpdatedState(mentions)
    val textModifier = modifier.pointerInput(text, displayText, copyLabel) {
        detectTapGestures(
            onTap = { position ->
                val layout = layoutResult ?: return@detectTapGestures
                val visible = layout.layoutInput.text
                val nearest = layout.getOffsetForPosition(position)
                fun hit(index: Int) = index in visible.indices && layout.getBoundingBox(index).contains(position)
                val offset = when {
                    hit(nearest) -> nearest
                    hit(nearest - 1) -> nearest - 1
                    else -> null
                }
                val tags = offset?.let { visible.getStringAnnotations(it, it + 1) }.orEmpty()
                val mention = tags.firstOrNull { it.tag == MENTION_TAG }?.item
                val user = mention?.let { key ->
                    val mid = key.toLongOrNull()
                    currentMentions.firstOrNull { if (mid != null) it.mid == mid else "@${it.name}" == key }
                }
                val timestampMs = tags.firstOrNull { it.tag == TIMESTAMP_TAG }?.item?.toLongOrNull()
                when {
                    tags.any { it.tag == EXPAND_TAG } -> currentOnExpand?.invoke()
                    user != null && currentOnOpenUser != null -> currentOnOpenUser?.invoke(user)
                    timestampMs != null && currentOnSeekTo != null -> currentOnSeekTo?.invoke(timestampMs)
                    else -> currentOnTap?.invoke()
                }
            },
            onLongPress = {
                clipboard.setText(AnnotatedString(text))
                context.showAppToast("已复制$copyLabel")
            }
        )
    }
    val baseSize = style.lineHeight.takeIf { it.isSpecified }
        ?: MaterialTheme.typography.bodyMedium.lineHeight
    val inlineContent = remember(parsed.emotes, baseSize) {
        if (parsed.emotes.isEmpty()) return@remember emptyMap()
        parsed.emotes.associate { item ->
            val size = emoteSize(item.emote, baseSize)
            item.id to InlineTextContent(
                placeholder = Placeholder(
                    width = size,
                    height = size,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom
                )
            ) {
                BiliAsyncImage(
                    url = item.emote.url,
                    contentDescription = item.emote.text,
                    modifier = Modifier.fillMaxSize(),
                    variant = BiliImageVariant.Original,
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
    val combinedInlineContent = remember(inlineContent, prefixInlineContent) {
        when {
            prefixInlineContent.isEmpty() -> inlineContent
            inlineContent.isEmpty() -> prefixInlineContent
            else -> inlineContent + prefixInlineContent
        }
    }
    @Composable
    fun Render(value: AnnotatedString) {
        val actions = if (onExpand != null && value !== displayText) {
            Modifier.semantics {
                customActions = listOf(CustomAccessibilityAction("全文") { onExpand(); true })
            }
        } else Modifier
        Text(
            text = value,
            inlineContent = combinedInlineContent,
            style = style,
            maxLines = maxLines,
            overflow = overflow,
            modifier = textModifier.then(actions),
            onTextLayout = {
                layoutResult = it
                onTextLayout?.invoke(it)
            }
        )
    }
    if (onExpand == null) {
        Render(displayText)
    } else {
        BoxWithConstraints {
            val width = constraints.maxWidth
            val measurer = rememberTextMeasurer(cacheSize = 0)
            val preview = remember(displayText, style, maxLines, width, measurer, combinedInlineContent, mentionColor) {
                measurer.collapsedText(displayText, style, maxLines, width, combinedInlineContent, mentionColor)
            }
            Render(preview)
        }
    }
}

internal fun buildReplyParentPrefix(parent: CommentUser, color: Color): AnnotatedString {
    val builder = AnnotatedString.Builder()
    builder.append("回复 ")
    val nameStart = builder.length
    builder.append("@${parent.name}")
    builder.addStyle(SpanStyle(color = color), nameStart, builder.length)
    builder.addStringAnnotation(MENTION_TAG, parent.mid.toString(), nameStart, builder.length)
    builder.append("：")
    return builder.toAnnotatedString()
}

internal fun annotateCommentTimestamps(text: AnnotatedString, color: Color): AnnotatedString {
    if (':' !in text.text && '：' !in text.text) return text
    var builder: AnnotatedString.Builder? = null
    COMMENT_TIMESTAMP_REGEX.findAll(text.text).forEach { match ->
        val start = match.range.first
        val end = match.range.last + 1
        if (text.getStringAnnotations(start, end).isNotEmpty()) return@forEach
        val positionMs = match.value.split(':', '：').fold(0L) { seconds, part ->
            seconds * 60L + part.toLong()
        } * 1_000L
        val annotated = builder ?: AnnotatedString.Builder(text).also { builder = it }
        annotated.addStyle(SpanStyle(color = color), start, end)
        annotated.addStringAnnotation(TIMESTAMP_TAG, positionMs.toString(), start, end)
    }
    return builder?.toAnnotatedString() ?: text
}

internal fun parseCommentText(
    text: String,
    emotes: List<CommentEmote>,
    mentions: List<CommentUser> = emptyList(),
    mentionColor: Color = Color.Unspecified
): ParsedCommentText = parseCommentText(text, CommentEmoteCatalog(emotes), mentions, mentionColor)

internal fun parseCommentText(
    text: String,
    catalog: CommentEmoteCatalog,
    mentions: List<CommentUser> = emptyList(),
    mentionColor: Color = Color.Unspecified
): ParsedCommentText {
    val emoteMap = catalog.byToken
    val hasEmotes = emoteMap.isNotEmpty() && '[' in text
    var mentionIndex = if (mentions.isEmpty()) -1 else text.indexOfAny(mentionPrefixes)
    if (!hasEmotes && mentionIndex < 0) {
        return ParsedCommentText(AnnotatedString(text), emptyList())
    }
    val builder = AnnotatedString.Builder()
    val parsedEmotes = if (hasEmotes) {
        val tokens = mutableMapOf<String, ParsedCommentEmote>()
        var lastIndex = 0
        COMMENT_EMOTE_REGEX.findAll(text).forEach { match ->
            val emote = emoteMap[match.value] ?: return@forEach
            if (match.range.first > lastIndex) builder.append(text.substring(lastIndex, match.range.first))
            val token = tokens.getOrPut(emote.text) {
                ParsedCommentEmote(id = "comment_emote_${emote.text}", emote = emote)
            }
            builder.appendInlineContent(token.id, emote.text)
            lastIndex = match.range.last + 1
        }
        if (lastIndex < text.length) builder.append(text.substring(lastIndex))
        tokens.values.toList()
    } else {
        builder.append(text)
        emptyList()
    }
    val users = if (mentionIndex >= 0) {
        mentions.filter { it.mid >= 0L && it.name.isNotBlank() }.sortedByDescending { it.name.length }
    } else {
        emptyList()
    }
    while (mentionIndex >= 0 && users.isNotEmpty()) {
        val start = mentionIndex
        val user = users.firstOrNull { user ->
            val end = start + 1 + user.name.length
            text.startsWith(user.name, start + 1) && (end == text.length ||
                (!text[end].isLetterOrDigit() && text[end] != '_' && text[end] != '-'))
        }
        val end = user?.let { start + it.name.length + 1 } ?: (start + 1)
        if (user != null) {
            builder.addStyle(SpanStyle(color = mentionColor), start, end)
            val key = if (user.mid > 0) user.mid.toString() else "@${user.name}"
            builder.addStringAnnotation(MENTION_TAG, key, start, end)
        }
        mentionIndex = text.indexOfAny(mentionPrefixes, end)
    }
    return ParsedCommentText(
        text = builder.toAnnotatedString(),
        emotes = parsedEmotes
    )
}

private fun emoteSize(
    emote: CommentEmote,
    baseSize: TextUnit
): TextUnit {
    return if (emote.size > 1L) {
        baseSize * 1.5f
    } else {
        baseSize
    }
}
