package com.dhs0319.bills.core.history

import com.dhs0319.bills.core.model.HistoryTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryTargetTest {
    @Test fun articleAndDynamicKeepTheirOwnDetailTypes() {
        for (url in listOf("bilibili://article/123?from=test", "https://www.bilibili.com/read/cv123")) {
            assertEquals(HistoryTarget.Article("123", 1), parseArticleTarget(url))
        }
        for (url in listOf("bilibili://opus/detail/123/", "https://t.bilibili.com/123",
            "bilibili://following/detail/123", "https://www.bilibili.com/opus/123")) {
            assertEquals(HistoryTarget.Article("123", 0), parseArticleTarget(url))
        }
    }

    @Test fun unrelatedOrMalformedLinksAreIgnored() {
        for (url in listOf("bilibili://article/0", "bilibili://opus/detail/123/4",
            "bilibili://article/123abc", "https://example.invalid/?url=bilibili://article/123")) {
            assertNull(parseArticleTarget(url))
        }
    }
}
