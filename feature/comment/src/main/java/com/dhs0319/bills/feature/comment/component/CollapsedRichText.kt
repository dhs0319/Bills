package com.dhs0319.bills.feature.comment.component

import android.icu.text.BreakIterator
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Constraints

// No character after the last visible hard break can affect the preview's line wrapping.
internal fun String.previewEnd(maxLines: Int): Int {
    var start = 0
    repeat(maxLines) {
        val end = indexOf('\n', start)
        if (end < 0) return length
        start = end + 1
    }
    return start - 1
}

internal fun TextMeasurer.collapsedText(
    text: AnnotatedString,
    style: TextStyle,
    maxLines: Int,
    width: Int,
    inlineContent: Map<String, InlineTextContent>,
    color: Color
): AnnotatedString {
    if (width == 0 || width == Constraints.Infinity || maxLines == Int.MAX_VALUE) return text
    val limit = text.text.previewEnd(maxLines)
    val sample = if (limit == text.length) text else text.subSequence(0, limit)
    val constraints = Constraints(maxWidth = width)
    val placeholders = if (inlineContent.isEmpty()) emptyList() else {
        sample.getStringAnnotations(0, sample.length).mapNotNull { range ->
            inlineContent[range.item]?.let {
                AnnotatedString.Range(it.placeholder, range.start, range.end)
            }
        }
    }
    val layout = measure(sample, style, maxLines = maxLines, constraints = constraints, placeholders = placeholders)
    if (sample === text && !layout.hasVisualOverflow) return text

    val suffix = buildAnnotatedString {
        append("… ")
        val start = length
        append("全文")
        addStyle(SpanStyle(color = color), start, length)
        addStringAnnotation(EXPAND_TAG, "全文", start, length)
    }
    val last = layout.lineCount - 1
    val start = layout.getLineStart(last)
    val available = (width - measure(suffix, style).size.width).coerceAtLeast(0)
    var end = layout.getLineEnd(last, visibleEnd = true)
    val needsCut = layout.getLineRight(last) > available
    if (needsCut) {
        val y = (layout.getLineTop(last) + layout.getLineBottom(last)) / 2
        end = minOf(end, layout.getOffsetForPosition(Offset(available.toFloat(), y)))
    }

    // A cursor can land inside a compound emoji or the text backing an inline image.
    val characters by lazy(LazyThreadSafetyMode.NONE) {
        BreakIterator.getCharacterInstance().apply { setText(sample.text) }
    }
    end = end.coerceAtLeast(start)
    if (needsCut && !characters.isBoundary(end)) end = characters.preceding(end).coerceAtLeast(start)
    while (true) {
        placeholders.firstOrNull { end > it.start && end < it.end }?.let { end = it.start }
        while (end > start && text[end - 1].isWhitespace()) end--
        val preview = sample.subSequence(0, end) + suffix
        if (end <= start || !measure(
                preview, style, maxLines = maxLines, constraints = constraints,
                placeholders = if (placeholders.isEmpty()) emptyList() else placeholders.filter { it.end <= end }
            ).hasVisualOverflow
        ) return preview
        end = characters.preceding(end).coerceAtLeast(start)
    }
}
