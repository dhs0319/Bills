package com.dhs0319.bills.feature.comment.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentUser
import org.junit.Assert.*
import org.junit.Test

class CommentRichTextTest {
    @Test fun previewBoundsIncludeBlankLinesAndIgnoreHiddenParagraphs() {
        val text = "一\n\n三\n四\n五\n" + "很长的正文".repeat(1000)
        assertEquals("一\n\n三\n四\n五", text.take(text.previewEnd(5)))
        assertEquals("一\n", text.take(text.previewEnd(2)))
        assertEquals(0, "\n后文".previewEnd(1))
        assertEquals(3, "一\n二".previewEnd(2))
        assertEquals(1, "一\n".previewEnd(1))
    }

    @Test fun `ordinary colons and invalid time values reuse the original annotated text`() {
        val text = AnnotatedString("注意：明天再看，比例 1:60，署名：小明")
        assertSame(text, annotateCommentTimestamps(text, Color.Blue))
    }

    @Test fun `video timestamps support minutes hours and full width colons`() {
        val text = "37:50 会活的，1:02:03 再看，00:00 开始，100:00 结尾，2：03"
        val annotated = annotateCommentTimestamps(AnnotatedString(text), Color.Blue)
        val timestamps = annotated.getStringAnnotations("comment_timestamp", 0, annotated.length)

        assertEquals(text, annotated.text)
        assertEquals(listOf(2_270_000L, 3_723_000L, 0L, 6_000_000L, 123_000L), timestamps.map { it.item.toLong() })
        assertEquals(listOf("37:50", "1:02:03", "00:00", "100:00", "2：03"), timestamps.map { text.substring(it.start, it.end) })
    }

    @Test fun `invalid timestamps do not produce partial time links`() {
        val text = "1:60 1:60:00 1:2:03 1234:56 1:02:03:04"
        val annotated = annotateCommentTimestamps(AnnotatedString(text), Color.Blue)

        assertEquals(text, annotated.text)
        assertTrue(annotated.getStringAnnotations("comment_timestamp", 0, annotated.length).isEmpty())
    }

    @Test fun `timestamps inside emotes and usernames do not become seek links`() {
        val text = "[37:50] @用户1:23 04:05"
        val parsed = parseCommentText(
            text,
            listOf(CommentEmote("[37:50]", "https://example.com/emote.png")),
            listOf(CommentUser(42, "用户1:23"))
        )
        val annotated = annotateCommentTimestamps(parsed.text, Color.Blue)
        val timestamps = annotated.getStringAnnotations("comment_timestamp", 0, annotated.length)

        assertEquals(text, annotated.text)
        assertEquals("04:05", text.substring(timestamps.single().start, timestamps.single().end))
        assertEquals("245000", timestamps.single().item)
        assertEquals("42", annotated.getStringAnnotations("comment_mention", 0, annotated.length).single().item)
    }

    @Test fun `reply and pinned prefixes preserve timestamp click positions`() {
        val text = "[doge] @小明 37:50"
        val parsed = parseCommentText(
            text,
            listOf(CommentEmote("[doge]", "https://example.com/emote.png")),
            listOf(CommentUser(42, "小明"))
        )
        val parentPrefix = buildReplyParentPrefix(CommentUser(99, "被回复用户"), Color.Blue)
        listOf(AnnotatedString("置顶 "), parentPrefix, AnnotatedString("置顶 ") + parentPrefix).forEach { prefix ->
            val displayed = prefix + annotateCommentTimestamps(parsed.text, Color.Blue)
            val timestamp = displayed.getStringAnnotations("comment_timestamp", 0, displayed.length).single()

            assertEquals(prefix.length + text.indexOf("37:50"), timestamp.start)
            assertEquals("37:50", displayed.text.substring(timestamp.start, timestamp.end))
            assertEquals("2270000", timestamp.item)
            val mentions = displayed.getStringAnnotations("comment_mention", 0, displayed.length)
            assertEquals("@小明", mentions.last().let { displayed.text.substring(it.start, it.end) })
            assertEquals("42", mentions.last().item)
            if (prefix.length > 3) {
                val parent = mentions.first()
                assertEquals("@被回复用户", displayed.text.substring(parent.start, parent.end))
                assertEquals("99", parent.item)
                assertEquals("回复 @被回复用户：", parentPrefix.text)
            }
        }
    }

    @Test fun `emotes and mention annotations preserve original character positions`() {
        val text = "[doge] @小明 [未知表情][doge]"
        val parsed = parseCommentText(text, listOf(CommentEmote("[doge]", "https://example.com/a.png")), listOf(CommentUser(42, "小明")))
        assertEquals(text, parsed.text.text)
        assertEquals(1, parsed.emotes.size)
        val mention = parsed.text.getStringAnnotations("comment_mention", 0, text.length).single()
        assertEquals("42", mention.item)
        assertEquals("@小明", text.substring(mention.start, mention.end))
    }

    @Test fun `a longer username is matched first and literal prefixes do not become mentions`() {
        val parsed = parseCommentText("@小明同学 @小明 @小明123", emptyList(), listOf(CommentUser(1, "小明"), CommentUser(2, "小明同学")))
        val annotations = parsed.text.getStringAnnotations("comment_mention", 0, parsed.text.length)
        assertEquals(listOf("2", "1"), annotations.map { it.item })
    }

    @Test fun `unknown tokens and kaomoji remain readable text`() {
        val text = "[未知] ( ゜- ゜)つロ"
        val parsed = parseCommentText(text, listOf(CommentEmote("( ゜- ゜)つロ", "")))
        assertEquals(text, parsed.text.text)
        assertTrue(parsed.emotes.isEmpty())
    }

    @Test fun `one catalog parses multiple messages without carrying over inline entries`() {
        val doge = CommentEmote("[doge]", "https://example.com/doge.png")
        val smile = CommentEmote("[微笑]", "https://example.com/smile.png")
        val catalog = CommentEmoteCatalog(listOf(doge, smile, CommentEmote("[文字]", "")))
        val first = parseCommentText("[doge][doge] [未知]", catalog)
        val second = parseCommentText("[微笑] [文字]", catalog)
        val plain = parseCommentText("普通消息 @小明", catalog)

        assertEquals("[doge][doge] [未知]", first.text.text)
        assertEquals(listOf(doge), first.emotes.map { it.emote })
        assertEquals("[微笑] [文字]", second.text.text)
        assertEquals(listOf(smile), second.emotes.map { it.emote })
        assertEquals("普通消息 @小明", plain.text.text)
        assertTrue(plain.emotes.isEmpty())
        assertTrue(plain.text.getStringAnnotations("comment_mention", 0, plain.text.length).isEmpty())
    }

    @Test fun `shared catalog keeps mention positions after repeated emotes`() {
        val catalog = CommentEmoteCatalog(listOf(CommentEmote("[doge]", "https://example.com/a.png")))
        val text = "[doge] [doge] @小明"
        val parsed = parseCommentText(text, catalog, listOf(CommentUser(42, "小明")))

        val mention = parsed.text.getStringAnnotations("comment_mention", 0, text.length).single()
        assertEquals(text.indexOf('@'), mention.start)
        assertEquals(text.length, mention.end)
        assertEquals("42", mention.item)
    }
}
