package com.dhs0319.bills.feature.space

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.dhs0319.bills.core.designsystem.theme.BiliTheme
import com.dhs0319.bills.core.designsystem.theme.ThemeConfig
import com.dhs0319.bills.core.designsystem.theme.ThemeMode
import com.dhs0319.bills.core.model.CommentEmote
import com.dhs0319.bills.core.model.CommentUser
import com.dhs0319.bills.core.model.DynamicBody
import com.dhs0319.bills.core.model.DynamicForwardItem
import com.dhs0319.bills.core.model.DynamicImage
import com.dhs0319.bills.core.model.DynamicItem
import com.dhs0319.bills.core.model.DynamicStats
import com.dhs0319.bills.core.model.SpaceRoute
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.dynamic.card.DynamicPostCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SpaceDynamicCardTest {
    @get:Rule val compose = createComposeRule()

    private val profile = SpaceRoute(1, "示例作者")
    private val post = DynamicItem(
        id = "123", type = "draw", author = null, publishedText = "12月2日",
        body = DynamicBody.Draw("第一行\n第二行\n第三行\n第四行\n第五行\n第六行", emptyList()),
        stats = DynamicStats(79000, 2916, 6431), desc = null, title = null, cover = null,
        badge = null, videoTarget = null, liveRoute = null, spaceRoute = null,
        trackId = null, reportFlowData = null, canOpen = false, topTag = "置顶", topic = "新作品"
    )

    private var opened: Any? = null

    private fun show(item: DynamicItem) {
        compose.setContent {
            BiliTheme(ThemeConfig(themeMode = ThemeMode.DARK)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DynamicPostCard(item, { opened = it }, {}, { opened = it }, { opened = it }, host = profile)
                }
            }
        }
    }

    private fun tapTextPart(part: String): TextLayoutResult {
        val node = compose.onNodeWithText(part, substring = true, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val position = layout.getBoundingBox(layout.layoutInput.text.text.indexOf(part)).center
        node.performTouchInput { click(position) }
        return layout
    }

    @Test fun expandsTextAndKeepsThePostDestination() {
        show(post)
        compose.onNodeWithText("示例作者", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("置顶", useUnmergedTree = true).assertIsDisplayed()
        val preview = tapTextPart("全文")
        assertEquals(5, preview.lineCount)
        assertTrue(preview.layoutInput.text.text.endsWith("第五行… 全文"))
        compose.onNodeWithText("第六行", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("收起").performClick()
        compose.onNodeWithContentDescription("评论 2916", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("12月2日").performClick()
        compose.runOnIdle { assertEquals("123", opened) }
    }

    @Test fun currentSpaceMentionsStayHereWhileOtherUsersAndVideoStillOpen() {
        val video = VideoTarget.Ugc(12, 34)
        val origin = DynamicForwardItem(
            "@示例作者", "原文 @其他作者", "视频标题", "file:///cover.png", null,
            authorMid = profile.mid, mentions = listOf(CommentUser(2, "其他作者"))
        )
        show(post.copy(
            body = DynamicBody.Forward("转发 @旧名字 ＠示例作者 @新用户", origin),
            mentions = listOf(CommentUser(profile.mid, "旧名字"), CommentUser(0, "示例作者"), CommentUser(0, "新用户")),
            videoTarget = video
        ))
        tapTextPart("@旧名字")
        tapTextPart("＠示例作者")
        compose.onNodeWithText("@示例作者").performClick()
        compose.runOnIdle { assertEquals(null, opened) }
        tapTextPart("@新用户")
        compose.runOnIdle { assertEquals(SpaceRoute(name = "新用户"), opened) }
        tapTextPart("其他作者")
        compose.runOnIdle { assertEquals(SpaceRoute(2, "其他作者"), opened) }
        compose.onNodeWithContentDescription("播放视频").performClick()
        compose.runOnIdle { assertEquals(video, opened) }
    }

    @Test fun forwardedVideoSeparatesAuthorAndPlayerActions() {
        val video = VideoTarget.Ugc(12, 34)
        val origin = DynamicForwardItem(
            "@极速拍档", null, "转发的视频", "file:///cover.png", null,
            authorMid = 25150941L, coverTexts = listOf("20:23", "145.2万播放", "4216弹幕")
        )
        show(post.copy(body = DynamicBody.Forward(null, origin), videoTarget = video))
        compose.onNodeWithText("@极速拍档").performClick()
        compose.runOnIdle { assertEquals(SpaceRoute(25150941L, "极速拍档"), opened) }
        compose.onNodeWithText("20:23", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("4216弹幕", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("播放视频").performClick()
        compose.runOnIdle { assertEquals(video, opened) }
    }

    @Test fun portraitPreviewIsCompactAndStillOpensTheGallery() {
        val poster = DynamicImage("file:///poster.png", 750, 1000)
        show(post.copy(body = DynamicBody.Draw(null, listOf(poster))))
        val image = compose.onNodeWithContentDescription("图片")
        val size = image.fetchSemanticsNode().size
        with(compose.density) {
            assertTrue(size.width in 1..225.dp.roundToPx())
            assertTrue(size.height in 1..300.dp.roundToPx())
        }
        image.performClick()
        compose.onNodeWithText("关闭").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(null, opened) }
    }

    @Test fun secondPhotoOpensTheGalleryAtTheSelectedImage() {
        val photos = List(3) { DynamicImage("file:///photo-$it.png", 100, 100) }
        show(post.copy(body = DynamicBody.Draw(null, photos)))
        compose.onAllNodesWithContentDescription("图片")[1].performClick()
        compose.onNodeWithText("2/3").assertIsDisplayed()
        compose.onNodeWithText("关闭").performClick()
        compose.runOnIdle { assertEquals(null, opened) }
    }

    @Test fun bodyAndForwardedTextUseSeparateInlineEmotesAndOpenThePost() {
        val body = CommentEmote("[doge_金箍]", "file:///body.png")
        val original = DynamicForwardItem(
            "原作者", "原文[doge]", null, null, null,
            emotes = listOf(CommentEmote("[doge]", "file:///origin.png"))
        )
        show(post.copy(body = DynamicBody.Forward("[doge_金箍]今天", original), emotes = listOf(body)))
        assertEquals(1, tapTextPart("今天").placeholderRects.filterNotNull().size)
        compose.runOnIdle {
            assertEquals(post.id, opened)
            opened = null
        }
        assertEquals(1, tapTextPart("原文").placeholderRects.filterNotNull().size)
        compose.runOnIdle { assertEquals(post.id, opened) }
    }

    @Test fun videoShowsMetadataAndOpensThePlayer() {
        val video = VideoTarget.Ugc(12, 34)
        val title = "这是一条视频动态"
        show(post.copy(
            body = DynamicBody.Archive(null, title, "file:///cover.png", "热门",
                listOf("25:02", "99.9万播放", "4439弹幕")),
            topTag = null, topic = null, videoTarget = video, desc = title
        ))
        compose.onNodeWithText("25:02", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("4439弹幕", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("评论 2916", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(title).performClick()
        compose.runOnIdle { assertEquals(video, opened) }
    }
}
