package com.dhs0319.bills.feature.space

import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.feature.space.archive.durationText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpacePagesTest {
    private val pages = SpacePages<String, String> { it }

    @Test fun opensVideoSubmissionsByDefault() {
        val state = SpaceUiState()
        assertEquals(SpaceSection.SUBMISSIONS, state.selectedSection)
        assertEquals(SpaceCategory.Videos, state.category)
        assertEquals(state.videos, state.activeFeed)
    }

    @Test fun homeDoesNotPaginateAndMoreOpensTheRequestedFeed() {
        val posts = SpaceFeed(listOf(SpaceOpus("1", "游记", null, null, null)), hasMore = true)
        val home = SpaceUiState(selectedSection = SpaceSection.HOME, opuses = posts)
        assertNull(home.activeFeed)
        val videos = home.openSubmissions(SpaceCategory.Videos)
        assertEquals(SpaceSection.SUBMISSIONS, videos.selectedSection)
        assertEquals(home.videos, videos.activeFeed)
        val opuses = home.openSubmissions(SpaceCategory.Opuses)
        assertEquals(SpaceSection.SUBMISSIONS, opuses.selectedSection)
        assertEquals(posts, opuses.activeFeed)
        assertNull(opuses.copy(selectedSection = SpaceSection.HOME).activeFeed)
    }

    @Test fun filtersDuplicatesWithinAndAcrossPagesWithoutChangingPublishedData() {
        val first = pages.accept(listOf("a", "a", "b"), true)
        val second = pages.accept(listOf("b", "c", "c"), true)
        assertEquals(listOf("a", "b"), first.items)
        assertEquals(listOf("a", "b", "c"), second.items)
        assertTrue(second.canAutoLoad)
    }

    @Test fun duplicateOrEmptyPageStopsPaginationEvenWhenServerClaimsMore() {
        val first = pages.accept(listOf("a"), true)
        val duplicates = pages.accept(listOf("a"), true)
        assertFalse(duplicates.canAutoLoad)
        assertEquals(first.items, duplicates.items)
        assertFalse(pages.accept(emptyList(), true).canAutoLoad)
    }

    @Test fun replacementResetsSeenKeys() {
        pages.accept(listOf("a", "b"), true)
        pages.reset()
        val result = pages.accept(listOf("b", "a"), false)
        assertEquals(listOf("b", "a"), result.items)
        assertFalse(result.canAutoLoad)
    }

    @Test fun appendingManyPagesAndSwitchingCollectionsPreservesEarlierSnapshots() {
        var feed = pages.accept(listOf("0"), true)
        val first = feed.items
        for (i in 1..100) {
            feed = pages.accept(listOf((i - 1).toString(), i.toString()), true)
        }
        pages.reset()
        val other = pages.accept(listOf("100", "0"), false)
        assertEquals(listOf("0"), first)
        assertEquals((0..100).map(Int::toString), feed.items)
        assertEquals(listOf("100", "0"), other.items)
    }

    @Test fun loadingAndErrorsSuspendAutomaticRequests() {
        val page = SpaceFeed(listOf("a"), hasMore = true)
        assertFalse(page.copy(loading = true).canAutoLoad)
        assertFalse(page.copy(error = "error").canAutoLoad)
    }

    @Test fun formatsVideoLengths() {
        assertNull(durationText(0))
        assertEquals("0:08", durationText(8))
        assertEquals("59:59", durationText(3599))
        assertEquals("1:04:29", durationText(3869))
    }
}
