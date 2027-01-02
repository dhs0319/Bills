package com.dhs0319.bills.core.feed

import com.dhs0319.bills.core.model.ThreePointReasonKind
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.core.model.WebLinkParser
import com.dhs0319.bills.core.model.WebLinkTarget
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FeedParserTest {
    private fun parse(items: String, showInterests: Boolean = true) = FeedParser.parseResponse(
        JSONObject("""{"data":{"items":[$items],"interest_choose":{"unique_id":5}}}"""),
        showInterests
    )

    @Test
    fun videoHintsAndFeedbackSurviveMapping() {
        val item = parse("""
            {"card_goto":"av","goto":"av","param":"42","idx":3,"title":"示例",
             "cover":"http://example.invalid/image","args":{"up_name":"作者","up_id":9,"aid":42},
             "desc_button":{"text":""},"rcmd_reason_style":{"text":"推荐"},
             "uri":"bilibili://video/42?cid=7&BVID=BV123&report_data=a%26b&report_flow_data=x%3Dy",
             "three_point_v2":[{"title":"选项","reasons":[{"id":1,"name":"不感兴趣"}],
                 "feedbacks":[{"id":2,"name":"反馈"}]}]}
        """).items.single()
        val target = item.target as VideoTarget.Ugc
        assertEquals("av|42|3", item.actionKey)
        assertEquals("作者", item.ownerName)
        assertEquals("推荐", item.recommendationReason)
        assertEquals("https://example.invalid/image", target.src.coverHint)
        assertEquals(7L, target.cid)
        assertEquals("BV123", target.bvid)
        assertEquals("x=y", target.src.reportFlowData)
        assertEquals("a&b", item.dislikeContext?.reportData)
        assertEquals(9L, item.dislikeContext?.mid)
        assertEquals(listOf(ThreePointReasonKind.DISLIKE, ThreePointReasonKind.FEEDBACK),
            item.feedbackGroups.single().options.map { it.kind })
    }

    @Test fun feedbackReusesEqualOptionsWithinOnePageAndKeepsPerCardContext() {
        fun cards() = (1..20).joinToString(",") { id ->
            """{"goto":"av","param":"$id","report_data":"report$id","three_point_v2":[
                {"title":"选项","reasons":[{"id":1,"name":"推荐过"},{"id":2,"name":"此类内容过多"}]}]}"""
        }
        val items = parse(cards()).items
        val menu = items.first().feedbackGroups
        assertEquals(2, menu.single().options.size)
        items.forEachIndexed { index, item ->
            assertSame(menu, item.feedbackGroups)
            assertEquals("report${index + 1}", item.dislikeContext?.reportData)
            assertEquals("${index + 1}", item.dislikeContext?.id)
        }
        assertNotSame(menu, parse(cards()).items.first().feedbackGroups)
    }

    @Test fun feedbackNeverMergesDifferentNamesKindsToastsOrExtras() {
        val items = parse((1..5).joinToString(",") { id ->
            val field = if (id == 5) "feedbacks" else "reasons"
            val name = if (id == 2) "另一位作者" else "作者"
            val toast = if (id == 3) "完成" else "收到"
            val extra = if (id == 4) "other" else "default"
            """{"goto":"av","param":"$id","three_point_v2":[{"title":"反馈",
                "$field":[{"id":1,"name":"$name","toast":"$toast","extend":"$extra"}]},{"reasons":[{"id":2,"name":"推荐过"}]}]}"""
        }).items
        val options = items.map { it.feedbackGroups.first().options.single() }
        assertEquals(5, options.distinct().size)
        assertEquals(ThreePointReasonKind.FEEDBACK, options.last().kind)
        val shared = items.first().feedbackGroups.last().options.single()
        items.forEach { assertSame(shared, it.feedbackGroups.last().options.single()) }
    }

    @Test fun watchLaterUsesResolvedVideoIdAndNeverDependsOnMenuTitles() {
        val (video, fallback, invalid) = parse("""
            {"goto":"av","param":"42","three_point_v2":[{"title":"添加至稍后再看"},{"title":"其他"}]},
            {"goto":"av","uri":"bilibili://video/77","three_point_v2":[
                {"reasons":[{"id":1,"name":"不感兴趣"}]}]},
            {"goto":"av","param":"0","three_point_v2":[{"title":"添加至稍后再看"}]}
        """).items
        assertEquals(42L, video.watchLaterAid)
        assertTrue(video.hasActions)
        assertTrue(video.feedbackGroups.isEmpty())
        assertNull(video.dislikeContext)
        assertEquals(77L, fallback.watchLaterAid)
        assertTrue(fallback.feedbackGroups.isEmpty())
        assertFalse(invalid.hasActions)
    }

    @Test fun feedbackOnlyCardsKeepActionableOptionsAndTheirPayloads() {
        val live = parse("""
            {"goto":"live","param":"21","three_point_v2":[
                {"title":"无效","reasons":[{"name":"缺少编号"},{"id":3,"name":" "},
                    {"id":"bad","name":"无效编号"},{"id":4,"name":null}]},
                {"type":"feedback","title":"我不想看","reasons":[
                    {"id":9,"name":"推荐过","toast":"收到","extend":"detail"}]}]}
        """).items.single()
        assertTrue(live.hasActions)
        assertNull(live.watchLaterAid)
        val group = live.feedbackGroups.single()
        assertEquals("我不想看", group.title)
        val reason = group.options.single()
        assertEquals(ThreePointReasonKind.FEEDBACK, reason.kind)
        assertEquals(9, reason.id)
        assertEquals("收到", reason.toast)
        assertEquals("detail", reason.extra)
    }

    @Test
    fun nestedSeriesLessonLiveAndDynamicHaveDistinctTargets() {
        val result = parse("""
            {"goto":"bangumi","item":{"inline_pgc":{"param":"81","title":"剧集"},
                "player_args":{"season_id":31}},"cover_left_text_1":"播放量"},
            {"card_goto":"ketang","param":"12","uri":"bilibili://cheese/ep33?season_id=4"},
            {"card_goto":"live","param":"88","cover_left_text_1":"在线"},
            {"card_goto":"dynamic","param":"77"},
            {"card_goto":"banner"}
        """, showInterests = false)
        assertNull(result.interestChoose)
        assertEquals(4, result.items.size)
        val (series, lesson, live, dynamic) = result.items
        assertTrue(result.items.none { it.hasActions })
        assertEquals("剧集", series.title)
        assertEquals("播放量", series.coverLeftText1)
        assertEquals(81L, (series.target as VideoTarget.Pgc).epId)
        assertEquals(31L, (series.target as VideoTarget.Pgc).seasonId)
        assertEquals(33L, (lesson.target as VideoTarget.Pugv).epId)
        assertEquals(88L, live.liveRoute?.roomId)
        assertEquals("在线", live.liveRoute?.onlineText)
        assertNull(live.target)
        assertNull(dynamic.target)
        assertNull(dynamic.dislikeContext)
    }

    @Test fun dynamicGotoAndMissingIdsNeverCreateFakeVideoTargets() {
        val result = parse("""
            {"goto":"dynamic","param":"42"},
            {"card_goto":"av","goto":"dynamic","param":"0","uri":"bilibili://opus/detail/55"},
            {"card_goto":"dynamic","param":"0"},
            {"goto":"av","param":"0","uri":"bilibili://video/77"},
            {"goto":"av","param":"0","uri":"bilibili://comment/detail/1/123/456"}
        """)
        val (one, two, video, invalid) = result.items
        assertEquals("dynamic", one.cardGoto)
        assertEquals("42", one.param)
        assertEquals("55", two.param)
        assertNull(one.target)
        assertNull(two.target)
        assertEquals(77L, (video.target as VideoTarget.Ugc).aid)
        assertNull(invalid.target)
    }

    @Test fun onlyVideoPathsCanSupplyAnAid() {
        for (url in listOf("bilibili://live/123", "bilibili://comment/detail/1/123/456",
            "https://space.bilibili.com/123", "bilibili://video/0", "bilibili://video/1/123",
            "https://notbilibili.com/video/123", "https://t.bilibili.com/123")) {
            assertNull(url, VideoTargetTool.aid(url))
            assertFalse(url, WebLinkParser.parse(url) is WebLinkTarget.ToVideo)
        }
        for (url in listOf("bilibili://video/123", "https://www.bilibili.com/video/av123/")) {
            val target = WebLinkParser.parse("$url?cid=7") as WebLinkTarget.ToVideo
            assertEquals(VideoTarget.Ugc(123, 7), target.target)
        }
        assertEquals(123L, VideoTargetTool.aid("123"))
        assertEquals(123L, VideoTargetTool.aid("av123"))
    }

    @Test
    fun filteredPageCanAdvanceButEmptyResponseEndsPaging() {
        val result = parse("""{"card_goto":"ad_web_s"}""")
        assertTrue(result.items.isEmpty())
        assertTrue(result.hasMore)
        assertEquals(5, result.interestChoose?.uniqueId)
        assertFalse(parse("").hasMore)
    }

    @Test
    fun uriFallbackKeepsFirstValueAndHandlesEncodedKeysAndMalformedLinks() {
        val uri = "https://example.invalid/video/BV123?c%69d=12&cid=13&arg=a+b%2Bc&x=&x=b#end"
        assertEquals(12L, VideoTargetTool.cid(uri))
        assertEquals("BV123", VideoTargetTool.bvid(uri))
        assertEquals("a b+c", VideoTargetTool.arg(uri, "arg"))
        assertNull(VideoTargetTool.arg(uri, "x"))
        assertNull(VideoTargetTool.arg("bad link?arg=%", "arg"))
        assertEquals(11L, VideoTargetTool.aid("bilibili://video/11/"))
    }
}
