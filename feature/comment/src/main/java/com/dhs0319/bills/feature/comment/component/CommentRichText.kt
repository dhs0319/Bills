package com.dhs0319.bills.feature.comment.component

import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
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
    prefix: AnnotatedString = AnnotatedString(""),
    prefixInlineContent: Map<String, InlineTextContent> = emptyMap(),
    onSeekTo: ((Long) -> Unit)? = null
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
    val currentMentions by rememberUpdatedState(mentions)
    val textModifier = modifier.pointerInput(text, displayText, copyLabel) {
        detectTapGestures(
            onTap = { position ->
                val offset = layoutResult?.getOffsetForPosition(position)
                val mid = offset?.let { displayText.getStringAnnotations(MENTION_TAG, it, it).firstOrNull()?.item?.toLongOrNull() }
                val user = currentMentions.firstOrNull { it.mid == mid }
                val tappedOffset = offset?.let { nearest ->
                    listOf(nearest, nearest - 1).firstOrNull {
                        it in displayText.text.indices && layoutResult?.getBoundingBox(it)?.contains(position) == true
                    }
                }
                val timestampMs = tappedOffset?.let {
                    displayText.getStringAnnotations(TIMESTAMP_TAG, it, it)
                        .firstOrNull()?.item?.toLongOrNull()
                }
                when {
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
        parsed.emotes.associate { item ->
            item.id to InlineTextContent(
                placeholder = Placeholder(
                    width = emoteSize(item.emote, baseSize),
                    height = emoteSize(item.emote, baseSize),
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
        if (prefixInlineContent.isEmpty()) inlineContent else inlineContent + prefixInlineContent
    }
    Text(
        text = displayText,
        inlineContent = combinedInlineContent,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        modifier = textModifier,
        onTextLayout = {
            layoutResult = it
            onTextLayout?.invoke(it)
        }
    )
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
    val hasMentions = mentions.isNotEmpty() && '@' in text
    if (!hasEmotes && !hasMentions) {
        return ParsedCommentText(AnnotatedString(text), emptyList())
    }
    val builder = AnnotatedString.Builder()
    val parsedEmotes = mutableListOf<ParsedCommentEmote>()
    val seenEmoteIds = mutableSetOf<String>()
    var lastIndex = 0
    if (hasEmotes) COMMENT_EMOTE_REGEX.findAll(text).forEach { match ->
        val emote = emoteMap[match.value] ?: return@forEach
        if (match.range.first > lastIndex) {
            builder.append(text.substring(lastIndex, match.range.first))
        }
        val id = "comment_emote_${emote.text}"
        builder.appendInlineContent(id, emote.text)
        if (seenEmoteIds.add(id)) {
            parsedEmotes += ParsedCommentEmote(id = id, emote = emote)
        }
        lastIndex = match.range.last + 1
    }
    if (lastIndex < text.length) {
        builder.append(text.substring(lastIndex))
    }
    val users = if (hasMentions) {
        mentions.filter { it.mid > 0L && it.name.isNotBlank() }.sortedByDescending { it.name.length }
    } else {
        emptyList()
    }
    var mentionIndex = if (users.isEmpty()) -1 else text.indexOf('@')
    while (mentionIndex >= 0) {
        val start = mentionIndex
        val user = users.firstOrNull { user ->
            val token = "@${user.name}"
            val end = start + token.length
            text.startsWith(token, start) && (end == text.length ||
                (!text[end].isLetterOrDigit() && text[end] != '_' && text[end] != '-'))
        }
        val end = user?.let { start + it.name.length + 1 } ?: (start + 1)
        if (user != null) {
            builder.addStyle(SpanStyle(color = mentionColor), start, end)
            builder.addStringAnnotation(MENTION_TAG, user.mid.toString(), start, end)
        }
        mentionIndex = text.indexOf('@', end)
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
