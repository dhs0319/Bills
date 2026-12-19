package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoSeason
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.previewDetail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoDetailFallbacksTest {
    private val target = VideoTarget.Ugc(1, 2, src = VideoSrc(coverHint = "card.jpg"))
    private val detail = VideoDetail("Video", cover = "detail.jpg")

    @Test fun differentEntryCoversConvergeOnTheSameDetailWithoutCopyingIt() {
        val history = target.copy(src = VideoSrc(coverHint = "history.jpg"))
        for (entry in listOf(target, history)) {
            val preview = entry.previewDetail()
            assertEquals(entry.src.coverHint, preview?.cover)
            assertSame(detail, detail.withPlaybackFallbacks(preview))
        }
    }

    @Test fun earlyDetailAndFinalResultNeverRevertToTheCardCover() {
        val preview = detail.withPlaybackFallbacks(target.previewDetail())
        assertSame(detail, detail.withPlaybackFallbacks(preview))
        assertEquals("detail.jpg", detail.copy(cover = " ").withPlaybackFallbacks(preview).cover)
    }

    @Test fun missingCoverPreservesPreviewThroughBothUpdates() {
        val empty = VideoDetail("Video")
        val preview = empty.withPlaybackFallbacks(target.previewDetail())
        assertEquals("card.jpg", preview.cover)
        assertTrue(preview.coverFromHint)
        val confirmed = VideoDetail("Video", cover = "card.jpg").withPlaybackFallbacks(preview)
        assertFalse(confirmed.coverFromHint)
        assertFalse(empty.withPlaybackFallbacks(confirmed).coverFromHint)
        assertEquals("card.jpg", empty.withPlaybackFallbacks(preview).cover)
        assertNull(empty.withPlaybackFallbacks(null).cover)
    }

    @Test fun emptySeasonDoesNotDiscardThePreviousSeasonOrOverrideTheCover() {
        val season = VideoSeason("Season", null, emptyList())
        val result = detail.copy(season = season.copy()).withPlaybackFallbacks(target.previewDetail(season))
        assertSame(season, result.season)
        assertEquals("detail.jpg", result.cover)
    }
}
