package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackAudio
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoPagePart
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoSeason
import com.dhs0319.bills.core.model.VideoSeasonEpisode
import com.dhs0319.bills.core.model.VideoSeasonSection
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.infra.player.EngineSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoAudioTracksTest {
    private val first = VideoTarget.Ugc(aid = 1, cid = 30)
    private val middle = VideoTarget.Ugc(aid = 2, cid = 10)
    private val last = VideoTarget.Ugc(aid = 3, cid = 20)
    private val parts = listOf(30L, 10L, 20L).map { VideoPagePart(it, "P$it", 60) }
    private val state = VideoPlaybackState(
        biz = PlayBiz.UGC,
        ids = ResolvedVideoIds(aid = middle.aid, cid = middle.cid),
        detail = VideoDetail(title = "多分 P", pages = parts),
        isAudioOnly = true
    )

    @Test
    fun partsFollowDisplayedOrderWithoutWrapping() {
        fun tracks(cid: Long) = state.copy(ids = state.ids.copy(cid = cid)).audioTracks(null)
        assertEquals(VideoAudioTracks(next = VideoAudioTrack.Part(10)), tracks(30))
        assertEquals(VideoAudioTracks(VideoAudioTrack.Part(30), VideoAudioTrack.Part(20)), tracks(10))
        assertEquals(VideoAudioTracks(previous = VideoAudioTrack.Part(10)), tracks(20))
        assertEquals(VideoAudioTracks(), tracks(99))
    }

    @Test
    fun missingSingleOrInvalidPartsDisableBothButtons() {
        assertEquals(VideoAudioTracks(), state.copy(detail = null).audioTracks(null))
        assertEquals(VideoAudioTracks(), state.copy(isPreparing = true).audioTracks(null))
        val current = parts[1]
        for (pages in listOf(listOf(current), listOf(current.copy(cid = 0), current, current))) {
            val detail = VideoDetail(title = "视频", pages = pages)
            assertEquals(VideoAudioTracks(), state.copy(detail = detail).audioTracks(null))
        }
    }

    @Test
    fun collectionCrossesSectionsAndYieldsToMultipleParts() {
        fun episode(target: VideoTarget.Ugc) = VideoSeasonEpisode(target, target.cid, "视频", null, null)
        val season = VideoSeason("合集", null, listOf(
            VideoSeasonSection("一", listOf(episode(first))),
            VideoSeasonSection("二", emptyList()),
            VideoSeasonSection("三", listOf(episode(middle), episode(last)))
        ))
        val detail = VideoDetail(title = "合集", season = season, pages = listOf(parts[1]))
        val inSeason = state.copy(detail = detail)
        assertEquals(VideoAudioTracks(VideoAudioTrack.Episode(first), VideoAudioTrack.Episode(last)),
            inSeason.audioTracks(null))
        assertEquals(VideoAudioTracks(next = VideoAudioTrack.Episode(middle)),
            inSeason.copy(ids = ResolvedVideoIds(aid = first.aid, cid = first.cid)).audioTracks(null))
        assertEquals(VideoAudioTracks(previous = VideoAudioTrack.Episode(middle)),
            inSeason.copy(ids = ResolvedVideoIds(aid = last.aid, cid = last.cid)).audioTracks(null))
        assertEquals(VideoAudioTracks(), inSeason.copy(ids = ResolvedVideoIds()).audioTracks(null))
        assertEquals(state.audioTracks(null), state.copy(detail = detail.copy(pages = parts)).audioTracks(null))
    }

    @Test
    fun episodeIdsWorkWithoutCidsAndMissingTargetsStayDisabled() {
        val next = VideoTarget.Pgc(epId = 42)
        val episodes = listOf(VideoTarget.Pgc(), VideoTarget.Pgc(epId = 41), next).map {
            VideoSeasonEpisode(it, 0, "剧集", null, null)
        }
        val season = VideoSeason("剧集", null, listOf(VideoSeasonSection("正片", episodes)))
        val current = state.copy(
            biz = PlayBiz.PGC,
            ids = ResolvedVideoIds(epId = 41),
            detail = VideoDetail(title = "正片", season = season)
        )
        assertEquals(VideoAudioTracks(next = VideoAudioTrack.Episode(next)), current.audioTracks(null))
    }

    @Test
    fun queueTakesPriorityEvenAtTheEndWhileLoading() {
        val queue = WatchLaterQueueState(listOf(queueItem(first), queueItem(middle)), 1, true, loading = true)
        assertEquals(VideoAudioTracks(previous = VideoAudioTrack.WatchLater(0)), state.audioTracks(queue))
        assertEquals(VideoAudioTracks(), state.audioTracks(queue.copy(index = 0)))
        assertEquals(VideoAudioTracks(next = VideoAudioTrack.WatchLater(1)),
            state.audioTracks(queue.copy(items = queue.items.reversed(), oldestFirst = true, index = 0)))
        assertEquals(VideoAudioTracks(VideoAudioTrack.WatchLater(0), VideoAudioTrack.WatchLater(2)),
            state.audioTracks(queue.copy(items = queue.items + queueItem(last))))
    }

    @Test
    fun audioSwitchUsesSelectedCdnAndNeverPlaysVideoAsAudio() {
        val source = EngineSource.SingleFileDash("video", "cdn", audioBackupUrls = listOf("backup"))
        val audio = PlaybackAudio(1, "audio", listOf("fallback"), 0, 0, null)
        val expected = EngineSource.Progressive(
            segments = listOf(EngineSource.ProgressiveSegment("cdn", 60000, listOf("backup"))),
            isAudioOnly = true
        )
        assertEquals(expected, source.audioOnlySource(audio, 60000))
        val withoutCdn = source.copy(audioUrl = null)
        assertEquals(EngineSource.ProgressiveSegment("audio", 60000, listOf("fallback")),
            withoutCdn.audioOnlySource(audio, 60000)?.segments?.single())
        assertNull(withoutCdn.audioOnlySource(null, 60000))
        assertNull(withoutCdn.audioOnlySource(audio.copy(url = " "), 60000))
    }
}
