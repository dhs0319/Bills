package com.dhs0319.bills.core.search

import com.bapis.bilibili.polymer.app.search.v1.Item
import com.bapis.bilibili.polymer.app.search.v1.SearchAllResponse
import com.bapis.bilibili.polymer.app.search.v1.SearchAuthorNewCard
import com.bapis.bilibili.polymer.app.search.v1.SearchDoubleColumnCard
import com.bapis.bilibili.polymer.app.search.v1.SearchUgcInlineCard
import com.bapis.bilibili.polymer.app.search.v1.SearchVideoCard
import com.dhs0319.bills.core.model.SearchCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchVideoTest {
    @Test
    fun videoUsesSearchAllAndOtherTypesKeepTheirIds() {
        assertNull(SearchCategory.ALL.searchByTypeId)
        assertNull(SearchCategory.VIDEO.searchByTypeId)
        assertEquals(2, SearchCategory.USER.searchByTypeId)
        assertEquals(4, SearchCategory.LIVE.searchByTypeId)
        assertEquals(6, SearchCategory.ARTICLE.searchByTypeId)
    }

    @Test
    fun videoKeepsAllVideoCardTypesInOrderWithoutChangingMixedResults() {
        val response = SearchAllResponse.newBuilder()
            .addItem(Item.newBuilder().setParam("11").setAv(SearchVideoCard.getDefaultInstance()))
            .addItem(Item.newBuilder().setAuthorNew(SearchAuthorNewCard.newBuilder().setMid(42).setTitle("作者")))
            .addItem(Item.newBuilder().setParam("12").setDoubleColumn(SearchDoubleColumnCard.getDefaultInstance()))
            .addItem(Item.newBuilder().setParam("13").setUgcInline(SearchUgcInlineCard.getDefaultInstance()))
            .build()

        assertEquals(
            listOf("video_11_0", "video_12_0", "video_13_0"),
            response.resultsFor(SearchCategory.VIDEO).map { it.key }
        )
        assertEquals(
            listOf("video_11_0", "user_42", "video_12_0", "video_13_0"),
            response.resultsFor(SearchCategory.ALL).map { it.key }
        )
    }
}
