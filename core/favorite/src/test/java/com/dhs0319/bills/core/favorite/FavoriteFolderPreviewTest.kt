package com.dhs0319.bills.core.favorite

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoriteFolderPreviewTest {
    @Test
    fun takesOnlyFirstThreeUsableEntriesAndKeepsRemovalKeys() {
        val data = JSONObject("""
            {"list":[null,{},
              {"otype":2,"oid":12,"title":"一","cover":"http://example.org/one.jpg"},
              {"otype":302,"oid":12,"title":null,"intro":"二","cover":null},
              {"otype":2,"oid":13,"title":"  ","intro":"三"},
              {"otype":2,"oid":14,"title":"四"}
            ]}
        """)
        assertEquals(
            listOf(
                FavoriteFolderPreview("2:12", "一", "https://example.org/one.jpg"),
                FavoriteFolderPreview("302:12", "二", null),
                FavoriteFolderPreview("2:13", "三", null)
            ),
            mapFolderPreviews(data)
        )
    }

    @Test
    fun missingAndEmptyListsDoNotProducePreviewItems() {
        for (data in listOf("{}", """{"list":null}""", """{"list":[]}""")) {
            assertTrue(mapFolderPreviews(JSONObject(data)).isEmpty())
        }
    }
}
