package com.dhs0319.bills.core.comment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplyPaginationTest {
    @Test
    fun `a progressing cursor can load the next page`() {
        assertEquals("page-2", nextReplyOffset("page-2", "page-1", isEnd = false))
    }

    @Test
    fun `a final empty or repeated cursor stops pagination`() {
        assertNull(nextReplyOffset("page-2", "page-1", isEnd = true))
        assertNull(nextReplyOffset("", "page-1", isEnd = false))
        assertNull(nextReplyOffset("page-1", "page-1", isEnd = false))
    }
}
