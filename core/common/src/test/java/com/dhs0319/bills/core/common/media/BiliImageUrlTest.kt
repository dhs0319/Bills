package com.dhs0319.bills.core.common.media

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliImageUrlTest {
    @Test
    fun singlePostImageKeepsAspectRatioAndOriginalPreview() {
        val url = "https://i0.hdslb.com/bfs/new_dyn/photo.jpg"
        val thumb = gridThumbnailUrl("$url@800w_800h_1e_1c_70q.webp?v=2", 361, square = false)
        assertEquals("$url@480w_15q.webp?v=2", thumb)
        assertEquals("$url?v=2", originImageUrl(thumb))
        assertEquals("$url@1280w_15q.webp", gridThumbnailUrl(url, 1080, square = false))
        for (image in listOf("$url.gif", "https://example.org/photo.png")) {
            assertEquals(thumbnailUrl(image), gridThumbnailUrl(image, 480, square = false))
        }
    }

    @Test
    fun squareThumbnailsRoundUpReplaceOldCropAndKeepQuery() {
        val url = "http://i0.hdslb.com/bfs/new_dyn/photo.jpg@800w_70q.webp?token=abc"
        val expected = "https://i0.hdslb.com/bfs/new_dyn/photo.jpg@360w_360h_1e_1c_15q.webp?token=abc"
        assertEquals(expected, gridThumbnailUrl(url, 241))
        assertEquals(expected, gridThumbnailUrl(url, 360))
        assertEquals("https://i0.hdslb.com/bfs/new_dyn/photo.jpg?token=abc", originImageUrl(url))
    }

    @Test
    fun gridKeepsExistingPreviewForGifsOtherHostsAndUnsupportedSizes() {
        val url = "https://i0.hdslb.com/bfs/new_dyn/photo.jpg"
        assertEquals(thumbnailUrl(url), gridThumbnailUrl(url, 0))
        assertEquals(thumbnailUrl(url), gridThumbnailUrl(url, 961))
        for (image in listOf("$url.gif", "https://example.org/photo.png")) {
            assertEquals(thumbnailUrl(image), gridThumbnailUrl(image, 320))
        }
    }

    @Test
    fun coverThumbnailUrlUsesTheSmallestSizeThatFitsBothDimensions() {
        val url = "https://i0.hdslb.com/bfs/archive/video.jpg"

        assertEquals("$url@240w_150h_1e_1c_85q.webp", coverThumbnailUrl(url, 240, 150))
        assertEquals("$url@320w_200h_1e_1c_85q.webp", coverThumbnailUrl(url, 241, 150))
        assertEquals("$url@400w_250h_1e_1c_85q.webp", coverThumbnailUrl(url, 240, 201))
        assertEquals("$url@480w_300h_1e_1c_85q.webp", coverThumbnailUrl(url, 400, 251))
        assertEquals("$url@575w_360h_1e_1c_85q.webp", coverThumbnailUrl(url, 481, 300))
    }

    @Test
    fun coverThumbnailUrlPreservesQueryAndUsesDefaultSizeForUnknownDimensions() {
        val url = "http://i0.hdslb.com/bfs/archive/video.jpg@320w_200h_1e_1c_85q.webp?token=abc"

        assertEquals(
            "https://i0.hdslb.com/bfs/archive/video.jpg@240w_150h_1e_1c_85q.webp?token=abc",
            coverThumbnailUrl(url, 200, 130)
        )
        assertEquals(
            "https://i0.hdslb.com/bfs/archive/video.jpg@575w_360h_1e_1c_85q.webp?token=abc",
            coverThumbnailUrl(url, 200, 0)
        )
    }

    @Test
    fun coverThumbnailUrlKeepsDefaultSizeForOtherHosts() {
        val url = "https://example.org/video.jpg"

        assertEquals("$url@575w_360h_1e_1c_85q.webp", coverThumbnailUrl(url, 240, 150))
    }

    @Test
    fun playerCoverUrlRemovesCardCropAndPreservesQuery() {
        val url = "http://i0.hdslb.com/bfs/archive/video@575w_360h_1e_1c_85q.webp?token=abc"

        assertEquals(
            "https://i0.hdslb.com/bfs/archive/video@1280w_85q.webp?token=abc",
            playerCoverUrl(url)
        )
    }

    @Test
    fun playerCoverUrlRoundsWidthUpToTheNextSupportedSize() {
        val url = "https://i0.hdslb.com/bfs/archive/video.jpg"

        assertEquals("$url@640w_85q.webp", playerCoverUrl(url, displayWidthPx = 640))
        assertEquals("$url@960w_85q.webp", playerCoverUrl(url, displayWidthPx = 641))
        assertEquals("$url@1080w_85q.webp", playerCoverUrl(url, displayWidthPx = 1080))
        assertEquals("$url@1280w_85q.webp", playerCoverUrl(url, displayWidthPx = 1081))
        assertEquals("$url@1280w_85q.webp", playerCoverUrl(url, displayWidthPx = 1920))
    }
}
