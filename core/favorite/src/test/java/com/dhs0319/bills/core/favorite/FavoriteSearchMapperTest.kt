package com.dhs0319.bills.core.favorite

import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.VideoTarget
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteSearchMapperTest {
    @Test
    fun sameMediaIdCanSearchOneFolderOrAllFolders() {
        val target = FavoriteSearchTarget(1201, allFolders = false)
        val params = target.params(" 旅行 ", 2)
        assertEquals("1201", params["media_id"])
        assertEquals("0", params["type"])
        assertEquals("旅行", params["keyword"])
        assertEquals("2", params["pn"])
        assertEquals("1", target.copy(allFolders = true).params("旅行", 2)["type"])
    }

    @Test
    fun videoWithoutCidKeepsPlayableIdentifiersAndStripsHighlightMarkup() {
        val page = mapFavoriteSearchPage(JSONObject("""
            {"has_more":true, "medias":[
              {"type":2,"id":123,"title":"<em class='keyword'>旅行</em>日记","duration":3661,
               "cover":"http://example.org/pic.jpg","bv_id":"BVtest",
               "upper":{"name":"作者","mid":56},"cnt_info":{"play":12000,"danmaku":0}}
            ]}
        """))
        val item = page.items.single()
        assertTrue(page.hasMore)
        assertEquals("2:123", item.key)
        assertEquals("旅行日记", item.title)
        assertEquals("1:01:01", item.playbackDesc)
        assertEquals("12000", item.viewText)
        assertEquals("0", item.danmakuText)
        val video = (item.target as FavoriteContentTarget.Video).target as VideoTarget.Ugc
        assertEquals(123L, video.aid)
        assertEquals("BVtest", video.bvid)
        assertEquals("作者", video.src.ownerNameHint)
        assertEquals("https://example.org/pic.jpg", video.src.coverHint)
    }

    @Test
    fun durationsAndHighlightsKeepTheirDisplayFormat() {
        val page = mapFavoriteSearchPage(JSONObject("""
            {"medias":[
              {"type":2,"id":1,"title":"测试","duration":5,"upper":{"name":"<EM>作者</EM>"}},
              {"type":2,"id":2,"title":"测试","duration":3599},
              {"type":2,"id":3,"title":"测试","duration":3600},
              {"type":2,"id":4,"title":"测试","duration":0}
            ]}
        """))
        assertEquals(listOf("00:05", "59:59", "1:00:00", null), page.items.map { it.playbackDesc })
        assertEquals("作者", page.items.first().ownerName)
    }

    @Test
    fun invalidAndUnknownItemsHaveNoPlaybackTarget() {
        val page = mapFavoriteSearchPage(JSONObject("""
            {"medias":[
              {"type":2,"id":1,"title":"失效","attr":9},
              {"type":12,"id":1,"title":"音频","cover":null},
              {"type":302,"id":2,"title":"动态"}
            ]}
        """))
        assertTrue(page.items[0].isInvalid)
        assertNull(page.items[0].target)
        assertNull(page.items[1].target)
        assertNull(page.items[1].cover)
        assertEquals(FavoriteContentTarget.DynamicDetail("2"), page.items[2].target)
    }

    @Test
    fun noUsableResultsEndsPagination() {
        for (medias in listOf("null", "[]", "[{},null,{\"id\":1,\"title\":null}]")) {
            val page = mapFavoriteSearchPage(JSONObject("""{"has_more":true,"medias":$medias}"""))
            assertFalse(page.hasMore)
            assertTrue(page.items.isEmpty())
        }
    }
}
