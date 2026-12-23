package com.dhs0319.bills.core.space

import com.bapis.bilibili.app.archive.v1.Arc
import com.bapis.bilibili.app.archive.v1.Author
import com.bapis.bilibili.app.archive.v1.Stat
import com.bapis.bilibili.app.interfaces.v1.Arc as SearchArc
import com.bapis.bilibili.app.interfaces.v1.SearchArchiveReply
import com.dhs0319.bills.core.model.SpaceCategory.Collection
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoQueuePage
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceSubmissionsTest {
    @Test fun searchResultsKeepVideoMetadataAndUseServerTotalForPagination() {
        val arc = Arc.newBuilder().setAid(12).setFirstCid(34).setTitle("""新<em class="keyword">视频</em>""")
            .setPic("http://example.com/cover.jpg").setTypeName("科技").setDuration(120)
            .setAuthor(Author.newBuilder().setName("作者"))
            .setStat(Stat.newBuilder().setView(12345).setDanmaku(56))
        val reply = SearchArchiveReply.newBuilder().setTotal(21)
            .addArchives(SearchArc.getDefaultInstance())
            .addArchives(SearchArc.newBuilder().setArchive(arc).setPublishTimeText("昨天"))
            .build()
        val first = reply.toSpaceVideos(1, 20)
        val video = first.items.single()
        assertEquals(12L, video.target.aid)
        assertEquals(34L, video.target.cid)
        assertEquals("新视频", video.target.src.titleHint)
        assertEquals("作者", video.target.src.ownerNameHint)
        assertEquals("https://example.com/cover.jpg", video.cover)
        assertEquals("12345", video.viewText)
        assertEquals("56", video.danmakuText)
        assertEquals("昨天", video.publishTimeText)
        assertTrue(first.hasMore)
        assertFalse(reply.toSpaceVideos(2, 20).hasMore)
        assertFalse(reply.toBuilder().clearArchives().build().toSpaceVideos(1, 20).hasMore)
    }

    @Test fun timedPlaylistStartsAtEitherEndAndUsesTheLastAidForPaging() = runBlocking {
        val latest = playlistParams(10, oldestFirst = false, after = null, size = 20)
        assertEquals("true", latest["desc"])
        assertEquals("1", latest["sort_field"])
        assertEquals("10", latest["biz_id"])
        assertFalse(latest.containsKey("oid"))
        val data = JSONObject("""
            {"has_more":true,"media_list":[{"type":2,"id":123,"pages":[{"id":456}],"bv_id":"BVtest",
             "title":"旅行","cover":"https://example.com/a.jpg","upper":{"name":"作者"},"pubtime":1700000000,
             "cnt_info":{"play":999,"danmaku":10}}]}
        """)
        val first = parseMediaPage(data, null) { cursor ->
            val next = playlistParams(10, true, cursor, 20)
            assertEquals("false", next["desc"])
            assertEquals("123", next["oid"])
            assertEquals("2", next["otype"])
            parseMediaPage(data, cursor) { error("cursor repeated") }
        }
        val video = first.items.single() as SpaceVideo
        assertEquals(456L, video.target.cid)
        assertEquals("BVtest", video.target.bvid)
        assertEquals("999", video.viewText)
        assertEquals("10", video.danmakuText)
        assertEquals(1700000000L, video.publishTimeSec)
        assertTrue(!video.publishTimeText.isNullOrBlank())
        assertNull(first.loadNext!!.invoke().loadNext)
    }

    @Test fun collectionTimeOrderIncludesBothExtremesFromLaterPages() = runBlocking {
        val cards = parseSpaceVideos(JSONArray("""
            [{"param":"3","title":"首条","ctime":20,"cover":"a"},
             {"param":"7","title":"最早","ctime":10,"cover":"b"},
             {"param":"1","title":"最新","ctime":30,"cover":"c"}]
        """))
        val first = VideoQueuePage(cards.take(1)) { VideoQueuePage(cards) }
        val newest = sortCollectionByTime(first, oldestFirst = false)
        assertEquals(listOf(1L, 3L, 7L), newest.items.map { it.queueAid })
        assertNull(newest.loadNext)
        val oldest = sortCollectionByTime(newest, oldestFirst = true)
        assertEquals(listOf(7L, 3L, 1L), oldest.items.map { it.queueAid })
    }

    @Test fun repeatedSortUsesTheSameCardsAndKeepsUndatedVideosLast() = runBlocking {
        val cards = parseSpaceVideos(JSONArray("""
            [{"param":"1","title":"未知","cover":"a"},
             {"param":"2","title":"较早","ctime":10,"cover":"b"},
             {"param":"3","title":"最新","ctime":30,"cover":"c"}]
        """))
        var requests = 0
        var page = VideoQueuePage(cards.take(1)) {
            requests++
            VideoQueuePage(cards)
        }
        repeat(100) { i ->
            val oldestFirst = i % 2 == 0
            page = sortCollectionByTime(page, oldestFirst)
            val expected = if (oldestFirst) listOf(2L, 3L, 1L) else listOf(3L, 2L, 1L)
            assertEquals(expected, page.items.map { it.queueAid })
            assertTrue(page.items.last() === cards.first())
        }
        assertEquals(1, requests)
    }

    @Test fun homeTabsUseSubmissionOrderAndMatchSeasonCountsById() {
        val tabs = parseHomeCollections(JSONObject("""
            {"tab2":[{"param":"other","items":[{"param":"series","series_id":1,"title":"其他"}]},
                     {"param":"contribute","items":[
                       {"param":"video","title":"视频"},
                       {"param":"series","series_id":7,"title":"系列"},
                       {"param":"season_video","season_id":7,"title":"合集"},
                       {"param":"season_video","season_id":8,"title":"空合集"},
                       {"param":"series","series_id":7,"title":"系列"},
                       {"param":"series","series_id":0,"title":"无效"}]}],
             "ugc_season":{"item":[{"season_id":8,"count":0},{"season_id":7,"count":15}]}}
        """))
        assertEquals(listOf("系列", "合集", "空合集"), tabs.map { it.label })
        assertEquals(listOf(null, 15, 0), tabs.map { it.total })
        assertTrue(parseHomeCollections(JSONObject()).isEmpty())
    }

    @Test fun resumeRequiresExplicitServerButtonAndPositiveOid() {
        fun button(text: String, uri: String) = JSONObject().put(
            "episodic_button", JSONObject().put("text", text).put("uri", uri)
        )
        val uri = "bilibili://space/list?offset=5&oid=4000000001&desc=1"
        assertEquals(4000000001L, parseResumeAid(button("继续播放", uri)))
        assertNull(parseResumeAid(button("播放全部", uri)))
        assertNull(parseResumeAid(null))
        for (bad in listOf("oid=0", "oid=-1", "aid=123", "oid=abc", "oid=%")) {
            assertNull(parseResumeAid(button("继续播放", "bilibili://space/list?$bad")))
        }
    }

    @Test fun keepsAuthorOrderAndDistinguishesSameNamedCollections() {
        val page = parseCollections(JSONObject("""
            {"page":{"page_num":1,"page_size":2,"total":3},
             "seasons_list":[{"meta":{"season_id":12,"name":"合集·漫游"}},{}],
             "series_list":[{"meta":{"series_id":12,"name":"漫游"}}]}
        """))
        assertEquals(listOf("漫游", "漫游"), page.items.map { it.label })
        assertEquals(listOf(Collection.Kind.SEASON, Collection.Kind.SERIES), page.items.map { it.kind })
        assertEquals(2, page.items.distinctBy { it.key }.size)
        assertTrue(page.hasMore)
    }

    @Test fun readsCollectionTotalsWithoutConfusingMissingAndEmptyCounts() {
        val page = parseCollections(JSONObject("""
            {"seasons_list":[{"meta":{"season_id":12,"name":"合集·漫游","total":26}}],
             "series_list":[{"meta":{"series_id":12,"name":"漫游","total":0}},
                            {"meta":{"series_id":13,"name":"城市","total":"48"}},
                            {"meta":{"series_id":14,"name":"美食"}},
                            {"meta":{"series_id":15,"name":"探店","total":-1}}]}
        """))
        assertEquals(listOf(26, 0, 48, null, null), page.items.map { it.total })
    }

    @Test fun collectionRequestsUseAppIdsAndOnlySendTheServerCursorAfterTheFirstPage() {
        val season = Collection(Collection.Kind.SEASON, 12, "漫游")
        val series = Collection(Collection.Kind.SERIES, 13, "旅行")
        for (ascending in listOf(false, true)) {
            val sort = if (ascending) "asc" else "desc"
            val first = mapOf("vmid" to "10", "ps" to "20", "sort" to sort)
            for ((collection, key) in listOf(season to "season_id", series to "series_id")) {
                val params = first + (key to collection.id.toString())
                assertEquals(params, collectionVideoParams(10, collection, null, 20, ascending))
                assertEquals(
                    params + ("next" to "278"),
                    collectionVideoParams(10, collection, 278L, 20, ascending)
                )
            }
        }
    }

    @Test fun seriesCardsKeepFirstCidAndUseTotalWithDecreasingCursors() {
        val data = JSONObject("""
            {"next":278,"total":116,
             "item":[{"param":"117705357198590","first_cid":4000000001,"title":"漫游","cover":"http://example.com/a.jpg",
              "bvid":"BV1test","duration":1223,"ctime":1796094000,"play":1444515,"danmaku":4200}]}
        """)
        val page = parseCollectionVideos(data, null)
        assertEquals(278L, page.next)
        assertEquals(116, page.total)
        val video = page.items.single()
        assertEquals(117705357198590L, video.target.aid)
        assertEquals(4000000001L, video.target.cid)
        assertEquals("BV1test", video.target.bvid)
        assertEquals("https://example.com/a.jpg", video.cover)
        assertEquals("1444515", video.viewText)
        assertEquals("4200", video.danmakuText)
        assertTrue(video.publishTimeText.orEmpty().isNotEmpty())
        assertEquals(251L, parseCollectionVideos(data.put("next", "251"), page.next).next)
    }

    @Test fun seasonWithoutTotalKeepsTheCountUnknownAndStopsOnInvalidCursors() {
        val data = JSONObject("""{"item":[{"param":"18","title":"作品","cover":"a"}],"next":20}""")
        val first = parseCollectionVideos(data, null)
        assertNull(first.total)
        assertEquals(20L, first.next)
        assertEquals(0L, first.items.single().target.cid)
        assertNull(parseCollectionVideos(data, first.next).next)
        data.remove("next")
        assertNull(parseCollectionVideos(data, first.next).next)
        for (next in listOf(0, -1, "invalid")) {
            assertNull(parseCollectionVideos(data.put("next", next), first.next).next)
        }
        val empty = parseCollectionVideos(JSONObject("""{"item":[],"next":40,"total":0}"""), 20L)
        assertNull(empty.next)
        assertEquals(0, empty.total)
    }

    @Test fun originalArchiveStillUsesAppIdsAndFormattedCounts() {
        val videos = parseSpaceVideos(JSONArray("""
            [{"param":"18","first_cid":19,"title":"作品","cover":"a","view_content":"12万",
              "danmaku":30,"tname":"运动","publish_time_text":"昨天"},{}]
        """))
        val video = videos.single()
        assertEquals(18L, video.aid)
        assertEquals(19L, video.target.cid)
        assertEquals("12万", video.viewText)
        assertEquals("30", video.danmakuText)
        assertEquals("昨天", video.publishTimeText)
    }

    @Test fun opusesKeepStringIdsAndStopWhenCursorRepeats() {
        val data = JSONObject("""
            {"items":[{"opus_id":"1281619705760579606","content":"游记","cover":null,"stat":{"like":"797"}},
                      {"opus_id":"22","cover":{"url":"http://example.com/a.jpg"}},{"content":"没有编号"}],
             "has_more":true,"offset":"1152732745155215399"}
        """)
        val page = parseOpuses(data, "")
        assertEquals(2, page.items.size)
        assertEquals("1281619705760579606", page.items.first().id)
        assertNull(page.items.first().cover)
        assertEquals("797", page.items.first().likes)
        assertEquals("https://example.com/a.jpg", page.items.last().cover)
        assertEquals("1152732745155215399", page.nextOffset)
        assertNull(parseOpuses(data, requireNotNull(page.nextOffset)).nextOffset)
    }
}
