package com.dhs0319.bills.core.space

import com.dhs0319.bills.core.model.SpaceCategory.Collection
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpaceSubmissionsTest {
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

    @Test fun collectionArchivesWithoutCidCanOpenByAidAndKeepStats() {
        val data = JSONObject("""
            {"page":{"page_num":2,"page_size":20,"total":21},
             "archives":[{"aid":117705357198590,"title":"漫游","pic":"http://example.com/a.jpg",
              "bvid":"BV1test","duration":1223,"pubdate":1796094000,"stat":{"view":1444515,"danmaku":4200}}]}
        """)
        val page = parseCollectionVideos(data)
        assertFalse(page.hasMore)
        val video = page.items.single()
        assertEquals(117705357198590L, video.target.aid)
        assertEquals(0L, video.target.cid)
        assertEquals("BV1test", video.target.bvid)
        assertEquals("https://example.com/a.jpg", video.cover)
        assertEquals("1444515", video.viewText)
        assertEquals("4200", video.danmakuText)
        assertTrue(video.publishTimeText.orEmpty().isNotEmpty())
        data.put("page", JSONObject("""{"num":1,"size":20,"total":176}"""))
        assertTrue(parseCollectionVideos(data).hasMore)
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
