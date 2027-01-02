package com.dhs0319.bills.core.video

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFavoriteFoldersTest {
    @Test
    fun keepsTheFirstValidRowPerIdAndPreservesServerOrder() {
        val list = JSONArray(
            """
            [
                {"id":0,"title":"无效"},
                {"id":4212345601,"title":null},
                {"id":4212345601,"title":"默认收藏夹","media_count":6,"fav_state":1},
                {"id":4212345601,"title":"重复"},
                {"id":1201,"title":"  "},
                {"id":1201,"title":"旅行"}
            ]
            """.trimIndent()
        )
        assertEquals(
            listOf(
                VideoFavoriteFolder(4212345601L, "默认收藏夹", 6, true),
                VideoFavoriteFolder(1201L, "旅行", 0, false)
            ),
            mapVideoFavoriteFolders(list)
        )
    }

    @Test
    fun emptyResponsesStillAllowOpeningThePicker() {
        assertTrue(mapVideoFavoriteFolders(null).isEmpty())
        assertTrue(mapVideoFavoriteFolders(JSONArray()).isEmpty())
    }
}
