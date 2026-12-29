package com.dhs0319.bills.feature.space

import com.dhs0319.bills.core.model.SpaceCategory
import com.dhs0319.bills.core.model.SpaceOpus
import com.dhs0319.bills.core.model.SpaceProfile
import com.dhs0319.bills.core.model.SpaceVideo
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.feature.space.archive.durationText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpacePagesTest {
    private val pages = SpacePages<String, String> { it }

    @Test fun webPagesEnrichHomeTabsWithoutMovingOrDuplicatingThem() {
        val profile = SpaceProfile(1L, "作者", null, "", 0, null, 0, 0, 0, 30, 0, 1, 1, emptyList())
        val series = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 1, "系列")
        val season = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 1, "合集", total = 7)
        val tabs = SpaceCollectionPages()
        val initial = tabs.seed(listOf(series, season), profile)
        assertTrue(initial.canAutoLoad)
        val web = listOf(season, series.copy(label = "旧名称", total = 13))
        val merged = tabs.accept(web, hasMore = true)
        assertTrue(merged.canAutoLoad)
        assertEquals(listOf(series.copy(total = 13), season), merged.items)
        assertEquals(series.copy(total = 13), tabs.resolve(series))
        assertNull(initial.items.first().total)
        val extra = season.copy(id = 2, label = "旅行")
        assertEquals(merged.items + extra, tabs.accept(listOf(extra), hasMore = true).items)
        assertFalse(tabs.accept(web, hasMore = true).hasMore)
        assertFalse(SpaceCollectionPages().seed(merged.items, profile).hasMore)
        assertTrue(SpaceCollectionPages().seed(listOf(season), profile).hasMore)
    }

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

    @Test fun previewReadsTheRequestedFeedWithoutChangingTheActiveSection() {
        val series = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 12, "漫游", total = 26)
        val state = SpaceUiState(selectedSection = SpaceSection.DYNAMIC, category = series, dynamics = SpaceFeed())
        assertNull(state.feedFor(SpaceSection.HOME))
        assertTrue(state.collectionVideos === state.feedFor(SpaceSection.SUBMISSIONS))
        assertNull(state.videoCount)
        assertEquals(26, state.submissionVideoCount)
        assertTrue(state.dynamics === state.activeFeed)
    }

    @Test fun collectionCountUsesMetadataThenRetainsCorrectionsPerKindAndId() {
        val season = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 12, "漫游", total = 26)
        val series = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 12, "漫游", total = 0)
        val initial = SpaceUiState().openSubmissions(season)
        assertEquals(26, initial.videoCount)
        val loaded = initial.withCollectionVideos(SpaceFeed(total = 25))
        assertEquals(25, loaded.videoCount)
        val other = loaded.openSubmissions(series)
        assertEquals(0, other.videoCount)
        val back = other.withCollectionVideos(SpaceFeed(total = 3)).openSubmissions(season)
        assertEquals(25, back.videoCount)
        assertEquals(3, back.openSubmissions(series).videoCount)
        assertEquals(0, back.withCollectionVideos(SpaceFeed(total = 0)).videoCount)
        assertEquals(26, initial.videoCount)
    }

    @Test fun reversingACompleteCollectionPreservesThePlayingSnapshotAndVideoSort() {
        val items = listOf(8L, 3L).map { aid ->
            SpaceVideo(aid, 0, VideoTarget.Ugc(aid, 0), "投稿$aid", "", null, null, 30, "1", null, null)
        }
        val series = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 1, "系列", total = 2)
        val state = SpaceUiState(selectedOrder = "click", category = series, collectionVideos = SpaceFeed(items))
        val reversed = state.toggleCollectionOrder()
        assertTrue(reversed.collectionAscending)
        assertEquals(listOf(3L, 8L), reversed.activeVideos.items.map { it.aid })
        assertEquals(listOf(8L, 3L), state.activeVideos.items.map { it.aid })
        val restored = reversed.toggleCollectionOrder()
        assertEquals(state, restored)
        assertTrue(items === restored.activeVideos.items)
        val videos = reversed.openSubmissions(SpaceCategory.Videos)
        assertEquals("click", videos.selectedOrder)
        assertEquals(videos, videos.toggleCollectionOrder())
    }

    @Test fun pagedCollectionResetsOnSortAndKeepsItsCorrectedCount() {
        val season = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SEASON, 2, "合集", total = 35)
        val video = SpaceVideo(9, 0, VideoTarget.Ugc(9, 0), "投稿", "", null, null, 30, "1", null, null)
        val state = SpaceUiState(category = season).withCollectionVideos(
            SpaceFeed(listOf(video), hasMore = true, loading = true, total = 36)
        )
        val reversed = state.toggleCollectionOrder()
        assertTrue(reversed.collectionAscending)
        assertTrue(reversed.activeVideos.items.isEmpty())
        assertFalse(reversed.activeVideos.canAutoLoad)
        assertEquals(36, reversed.videoCount)
    }

    @Test fun missingMetadataDoesNotShowZeroBeforeTheFirstResponse() {
        val collection = SpaceCategory.Collection(SpaceCategory.Collection.Kind.SERIES, 1, "系列")
        val state = SpaceUiState().openSubmissions(collection)
        assertNull(state.videoCount)
        assertNull(state.copy(collectionVideos = SpaceFeed(loading = true)).videoCount)
        assertEquals(0, state.withCollectionVideos(SpaceFeed(total = 0)).videoCount)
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

    @Test fun advancingDynamicPagesSkipDuplicatesAndEmptyResultsWithoutChangingThePreviousSnapshot() {
        val previous = pages.accept(listOf("a"), true)
        val responses = listOf(listOf("a"), emptyList(), listOf("a", "b"))
        var calls = 0
        val feed = pages.loadNext {
            pages.accept(responses[calls++], hasMore = true, continueOnEmpty = true)
        }
        assertEquals(3, calls)
        assertEquals(listOf("a"), previous.items)
        assertEquals(listOf("a", "b"), feed.items)
        assertTrue(feed.canAutoLoad)
    }

    @Test fun staleCursorOrLastPageStopsImmediately() {
        pages.accept(listOf("a"), true)
        var calls = 0
        val duplicate = pages.loadNext {
            calls++
            pages.accept(listOf("a"), hasMore = true, continueOnEmpty = false)
        }
        assertEquals(SpaceFeed(listOf("a")), duplicate)
        val end = pages.loadNext {
            calls++
            pages.accept(emptyList(), hasMore = false, continueOnEmpty = true)
        }
        assertEquals(duplicate, end)
        assertEquals(2, calls)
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
