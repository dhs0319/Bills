package com.dhs0319.bills.core.video

import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoRequestIds
import com.dhs0319.bills.core.model.VideoSeason
import com.dhs0319.bills.core.model.VideoSeasonEpisode
import com.dhs0319.bills.core.model.VideoSeasonSection
import com.dhs0319.bills.core.model.VideoTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebVideoDetailsTest {
    private fun view() = JSONObject(
        """{
          "aid":42,"bvid":"BVtest","cid":10,"title":"Test","videos":2,"pubdate":100,
          "owner":{"mid":7,"name":"UP","face":"http://example.org/face"},
          "stat":{"view":12500,"danmaku":4,"reply":5,"like":6,"coin":7,"favorite":8,"share":9},
          "pages":[{"cid":10,"part":"A","duration":5},
                   {"cid":20,"part":"B","duration":45,"first_frame":"http://example.org/frame"}]
        }"""
    )

    @Test fun bvOnlyResolvesPlaybackIdsAndKeepsTheSelectedPart() {
        val ids = VideoRequestIds(bvid = "BVtest", cid = 20)
        val result = requireNotNull(mapWebDetail(ids, view()))
        assertEquals(42L, result.ids.aid)
        assertEquals(20L, result.ids.cid)
        assertEquals("https://example.org/frame", result.detail.pages.last().cover)
        assertEquals("1.3万", result.detail.stat?.view)
        assertEquals("8", result.detail.stat?.fav)
        assertTrue(result.detail.needsWebExtras)
        assertEquals(10L, mapWebDetail(VideoRequestIds(aid = 42), view())?.ids?.cid)
    }

    @Test fun authenticatedResultPreservesMetadataAndDoesNotMutatePreview() {
        val basic = requireNotNull(mapWebDetail(VideoRequestIds(aid = 42), view()))
        val relation = JSONObject("""{"attention":true,"like":true,"dislike":false,"coin":2,"favorite":true}""")
        val result = basic.withRelation(relation)
        assertFalse(basic.detail.isLiked)
        assertTrue(result.detail.owner!!.isFollowing)
        assertTrue(result.detail.isLiked)
        assertTrue(result.detail.isFavorited)
        assertEquals(2, result.detail.userCoinCount)
        assertEquals(basic.detail.pages, result.detail.pages)
        assertNull(optional { basic.withRelation(JSONObject()) })
    }

    @Test fun redirectsJointSubmissionsAndIncompleteDataUseAppFallback() {
        val ids = VideoRequestIds(aid = 42)
        assertNull(mapWebDetail(ids, view().put("redirect_url", "bangumi")))
        assertNull(mapWebDetail(ids, view().put("staff", JSONArray().put(JSONObject()))))
        assertNull(mapWebDetail(ids, view().put("videos", 3)))
        assertNull(mapWebDetail(ids, view().put("season_id", 99)))
        assertNull(mapWebDetail(ids, view().put("stat", JSONObject())))
        assertNull(mapWebDetail(ids.copy(cid = 99), view()))
        assertNull(mapWebDetail(ids.copy(aid = 43), view()))
    }

    @Test fun seasonContainsPlayableEpisodesAndExactDates() {
        val season = JSONObject("""{
          "id":12,"title":"Season","ep_count":1,"sections":[{"title":"S","episodes":[{
            "aid":42,"cid":10,"bvid":"BVtest","title":"Episode",
            "arc":{"pubdate":123456,"duration":3723,"author":{"mid":7,"name":"UP"}}
          }]}]
        }""")
        val ids = VideoRequestIds(aid = 42)
        val data = view().put("ugc_season", season)
        val result = requireNotNull(mapWebDetail(ids, data))
        val episode = result.detail.season!!.sections.single().eps.single()
        assertEquals(123456L, episode.pubTs)
        assertEquals("1:02:03", episode.durationText)
        assertEquals("BVtest", (episode.target as VideoTarget.Ugc).bvid)
        assertEquals(7L, episode.target.src.ownerMidHint)
        season.put("ep_count", 2)
        assertNull(mapWebDetail(ids, data))
    }

    @Test fun recommendationsCarryPreviewAndSkipNonPlayableItems() {
        val video = view().put("duration", 65)
        val related = requireNotNull(mapRelated(video))
        assertEquals("1:05", related.durationText)
        assertEquals("https://example.org/face", related.target.src.ownerFaceHint)
        assertEquals(10L, related.target.cid)
        assertNull(mapRelated(video.put("cid", 0)))
        assertNull(mapRelated(view().put("is_ogv", 1)))
    }

    @Test(expected = CancellationException::class)
    fun cancellationNeverStartsFallback() {
        optional<Unit> { throw CancellationException() }
    }

    @Test fun recommendationsReuseOnlyFreshResultsForTheSameViewerAndVideo() = runBlocking {
        var time = 0L
        val cache = DetailCache<Pair<Long, Long>, Int>(2, 30_000) { time }
        var calls = 0
        suspend fun load(mid: Long, aid: Long) = cache.getOrLoad(mid to aid) { ++calls }
        assertEquals(1, load(1, 42))
        assertEquals(2, load(2, 42))
        time = 29_999
        assertEquals(1, load(1, 42))
        assertEquals(3, load(1, 43))
        assertEquals(4, load(2, 42)) // Least recently used was evicted.
        assertEquals(3, load(1, 43))
        time += 30_000
        assertEquals(5, load(1, 43))
    }

    @Test fun unsuccessfulRequestsAreNotCached() = runBlocking {
        val cache = DetailCache<Long, String>(1, 30_000) { 0L }
        assertNull(cache.getOrLoad(42) { null })
        assertNull(optional { cache.getOrLoad(42) { error("offline") } })
        assertEquals("retry", cache.getOrLoad(42) { "retry" })
    }

    @Test fun episodeProgressExcludesHeadersButSheetPositionsIncludeThem() {
        fun ep(cid: Long, target: VideoTarget = VideoTarget.Ugc(cid, cid)) =
            VideoSeasonEpisode(target, cid, "episode", null, null)
        val season = VideoSeason("season", null, listOf(
            VideoSeasonSection("A", listOf(ep(10), ep(20))),
            VideoSeasonSection("B", listOf(ep(30, VideoTarget.Pgc(epId = 7)), ep(40), ep(10)))
        ))
        assertEquals(5, season.episodeCount)
        assertTrue(season.containsEntry(VideoTarget.Ugc(40, 40)))
        assertFalse(season.containsEntry(VideoTarget.Ugc(99, 99)))
        assertEquals(1, season.episodeNumber(10))
        assertEquals(4, season.episodeNumber(40))
        assertNull(season.episodeNumber(99))
        assertEquals(2, season.sheetItemIndex(ResolvedVideoIds(cid = 10)))
        assertEquals(5, season.sheetItemIndex(ResolvedVideoIds(epId = 7, cid = 40)))
        assertEquals(6, season.sheetItemIndex(ResolvedVideoIds(epId = 8, cid = 40)))
        assertNull(season.sheetItemIndex(ResolvedVideoIds(epId = 8, cid = 30)))
    }

    @Test fun durationFormattingUsesTheSameUnitsForCardsAndPlayback() {
        assertEquals("0:00", formatVideoSeconds(0))
        assertEquals("0:09", formatVideoSeconds(9))
        assertEquals("59:59", formatVideoSeconds(3599))
        assertEquals("1:00:00", formatVideoSeconds(3600))
        assertEquals("100:01:09", formatVideoSeconds(360069))
    }
}
