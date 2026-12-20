package com.dhs0319.bills.core.video

import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoRequestIds
import com.dhs0319.bills.core.model.VideoSeason
import com.dhs0319.bills.core.model.VideoSeasonEpisode
import com.dhs0319.bills.core.model.VideoSeasonSection
import com.dhs0319.bills.core.model.VideoTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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

    @Test fun singlePageUsesVideoTitleOnlyWhenPartIsBlankOrMissing() {
        val ids = VideoRequestIds(bvid = "BVtest")
        val page = JSONObject("""{"cid":10,"duration":69}""")
        val data = view().put("videos", 1).put("pages", JSONArray().put(page))
        for (part in listOf("", "  ", null)) {
            page.put("part", part)
            val result = requireNotNull(mapWebDetail(ids, data))
            assertEquals(10L, result.ids.cid)
            val partInfo = result.detail.pages.single()
            assertEquals("Test", partInfo.part)
            assertEquals(69L, partInfo.durationSec)
        }
        page.put("part", "Original")
        assertEquals("Original", mapWebDetail(ids, data)?.detail?.pages?.single()?.part)
    }

    @Test fun blankPartStillRequiresSinglePageAndValidCid() {
        val ids = VideoRequestIds(aid = 42)
        val data = view()
        val pages = data.getJSONArray("pages")
        val page = pages.getJSONObject(0).put("part", "")
        assertNull(mapWebDetail(ids, data))
        pages.remove(1)
        assertNull(mapWebDetail(ids, data))
        data.put("videos", 1)
        assertNull(mapWebDetail(ids.copy(cid = 99), data))
        page.put("cid", 0)
        assertNull(mapWebDetail(ids, data))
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

    @Test fun completeCooperationStaysOnWebAndPreservesOwnerAndPart() {
        val data = view().put("rights", JSONObject("""{"is_cooperation":1}"""))
            .put("staff", JSONArray("""[
                {"mid":8,"name":"Guest","title":"参演","face":"http://example.org/guest","follower":100},
                {"mid":7,"name":"Author","title":"投稿"},
                {"mid":8,"name":"Guest","title":"配音"}
            ]"""))
        val result = requireNotNull(mapWebDetail(VideoRequestIds(aid = 42, cid = 20), data))
        val team = result.detail.staffs
        assertTrue(result.detail.needsWebExtras)
        assertEquals(20L, result.ids.cid)
        assertEquals(listOf(7L, 8L), team.map { it.mid })
        assertEquals(listOf("UP主", "参演"), team.map { it.role })
        assertEquals("UP", team.first().name)
        assertEquals("https://example.org/guest", team.last().face)
        val relation = JSONObject("""{"attention":true,"like":false,"dislike":false,"coin":0,"favorite":false}""")
        val authenticated = result.withRelation(relation)
        assertFalse(team.first().isFollowing)
        assertTrue(authenticated.detail.staffs.first().isFollowing)
        assertFalse(authenticated.detail.staffs.last().isFollowing)
        assertSame(authenticated, authenticated.withRelation(relation))
        val liked = authenticated.withRelation(relation.put("like", true))
        assertTrue(liked.detail.isLiked)
        assertSame(authenticated.detail.owner, liked.detail.owner)
        assertSame(authenticated.detail.staffs, liked.detail.staffs)
    }

    @Test fun staffWithoutCooperationFlagOrUploaderStillShowsTeam() {
        val data = view().put("staff", JSONArray("""[{"mid":8,"name":"Guest"}]"""))
        val team = requireNotNull(mapWebDetail(VideoRequestIds(aid = 42), data)).detail.staffs
        assertEquals(listOf(7L, 8L), team.map { it.mid })
        assertEquals("成员", team.last().role)
    }

    @Test fun incompleteTeamFallsBackWithoutHidingCollaborators() {
        val ids = VideoRequestIds(aid = 42)
        val data = view().put("rights", JSONObject("""{"is_cooperation":1}"""))
        assertNull(mapWebDetail(ids, data))
        assertNull(mapWebDetail(ids, data.put("staff", JSONArray())))
        assertNull(mapWebDetail(ids, data.put("staff", JSONArray("""[{"mid":7,"name":"UP"}]"""))))
        assertNull(mapWebDetail(ids, data.put("staff", JSONArray("""[{"mid":8,"name":"G"},{"mid":9}]"""))))
        assertNull(mapWebDetail(ids, data.put("staff", JSONArray("""[{"mid":0,"name":"G"}]"""))))
        assertTrue(requireNotNull(mapWebDetail(ids, view().put("staff", JSONArray()))).detail.staffs.isEmpty())
    }

    @Test fun successfulEmptyTeamRelationsShowFollowForEachCollaborator() {
        val mids = listOf(8L, 9L)
        val expected = mapOf(8L to false, 9L to false)
        val response = JSONObject("""{"code":0,"data":null}""")
        assertEquals(expected, optional { parseTeamFollowing(mids, response) })
        response.remove("data")
        assertEquals(expected, parseTeamFollowing(mids, response))
        assertEquals(expected, parseTeamFollowing(mids, response.put("data", JSONObject())))
        assertEquals(expected, parseTeamFollowing(mids, response.put("data", JSONArray())))
        val failed = JSONObject("""{"code":-101,"data":null}""")
        assertNull(optional { parseTeamFollowing(mids, failed) })
    }

    @Test fun batchRelationsHandleSparseResultsAndMalformedEntries() {
        val data = JSONObject("""{
            "1":{"attribute":1},"2":{"attribute":2},"3":{"attribute":6},
            "4":{"attribute":128},"5":{"attribute":0},"6":null
        }""")
        val mids = (1L..7L).toList()
        val response = JSONObject().put("code", 0).put("data", data)
        val following = parseTeamFollowing(mids, response)
        assertEquals(listOf(true, true, true, false, false, false, false), mids.map { following[it] })
        data.put("2", JSONObject())
        assertNull(optional { parseTeamFollowing(mids, response) })
        assertNull(optional { parseTeamFollowing(mids, response.put("data", "invalid")) })
        assertNull(optional { parseTeamFollowing(mids, response.put("data", JSONArray("[{}]"))) })
    }

    @Test fun redirectKeepsOnlyTheMatchingVideosUploadTime() {
        val ids = VideoRequestIds(aid = 42, bvid = "BVtest")
        val data = view().put("redirect_url", "https://www.bilibili.com/bangumi/play/ep1")
        val publications = mutableListOf<WebPublication>()
        assertNull(mapWebDetail(ids, data) { publications += it })
        assertNull(mapWebDetail(ids.copy(aid = 43), data) { publications += it })
        assertNull(mapWebDetail(ids.copy(bvid = "BVother"), data) { publications += it })
        assertNull(mapWebDetail(ids, data.put("pubdate", 0)) { publications += it })
        assertEquals(42L, publications.single().aid)
        assertEquals(100L, publications.single().timestamp)
    }

    @Test fun redirectsAndIncompleteDataUseAppFallback() {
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
        data.put("rights", JSONObject("""{"is_cooperation":1}"""))
            .put("staff", JSONArray("""[{"mid":8,"name":"Guest","title":"参演"}]"""))
        val joint = requireNotNull(mapWebDetail(ids, data))
        assertEquals(2, joint.detail.staffs.size)
        assertEquals(1, joint.detail.season?.episodeCount)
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

    @Test fun concurrentMissesShareOneLoadButOtherKeysDoNotWait() = runBlocking {
        val cache = DetailCache<Long, String>(2, 30_000) { 0L }
        val response = CompletableDeferred<String>()
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { response.await() } }
        val second = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { error("duplicate") } }
        assertEquals("other", cache.getOrLoad(2) { "other" })
        response.complete("shared")
        assertEquals("shared", first.await())
        assertEquals("shared", second.await())
    }

    @Test fun activePageCanRetryWhenOriginalPageLeaves() = runBlocking {
        val cache = DetailCache<Long, String>(1, 30_000) { 0L }
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrLoad(1) { CompletableDeferred<String>().await() }
        }
        val next = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { "retry" } }
        first.cancelAndJoin()
        assertEquals("retry", next.await())
        assertEquals("retry", cache.getOrLoad(1) { error("missing") })
    }

    @Test fun leavingWaiterDoesNotCancelTheOriginalRequest() = runBlocking {
        val cache = DetailCache<Long, String>(1, 30_000) { 0L }
        val response = CompletableDeferred<String>()
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { response.await() } }
        val other = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { error("duplicate") } }
        other.cancelAndJoin()
        response.complete("ok")
        assertEquals("ok", first.await())
    }

    @Test fun unsuccessfulRequestsAreNotCached() = runBlocking {
        val cache = DetailCache<Long, String>(1, 30_000) { 0L }
        assertNull(cache.getOrLoad(42) { null })
        assertNull(optional { cache.getOrLoad(42) { error("offline") } })
        assertEquals("retry", cache.getOrLoad(42) { "retry" })
    }

    @Test fun onlyMatchingVideoActionsInvalidateRetainedDetails() {
        val versions = VideoDetailVersions()
        val a = versions.current(42, 1, 0)
        val b = versions.current(43, 1, 0)
        versions.invalidate(43)
        assertTrue(a === versions.current(42, 1, 0))
        assertTrue(b !== versions.current(43, 1, 0))
        val afterFollow = versions.current(42, 1, 1)
        assertTrue(a !== afterFollow)
        assertTrue(afterFollow !== versions.current(42, 2, 1))
    }

    @Test fun evictedVersionCannotValidateStalePageData() {
        val versions = VideoDetailVersions()
        val stale = versions.current(42, 1, 0)
        repeat(32) { versions.current(it.toLong(), 1, 0) }
        assertTrue(stale !== versions.current(42, 1, 0))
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
