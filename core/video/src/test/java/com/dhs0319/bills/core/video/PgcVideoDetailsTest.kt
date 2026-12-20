package com.dhs0319.bills.core.video

import com.bapis.bilibili.app.viewunite.common.Module
import com.bapis.bilibili.app.viewunite.common.NewEp
import com.bapis.bilibili.app.viewunite.common.SectionData
import com.bapis.bilibili.app.viewunite.common.Staff
import com.bapis.bilibili.app.viewunite.common.ViewEpisode
import com.bapis.bilibili.app.viewunite.pgcanymodel.OgvData
import com.bapis.bilibili.app.viewunite.pgcanymodel.Reserve
import com.bapis.bilibili.app.viewunite.pgcanymodel.ViewPgcAny
import com.bapis.bilibili.app.viewunite.pugvanymodel.Episode
import com.bapis.bilibili.app.viewunite.pugvanymodel.EpisodeHistory
import com.bapis.bilibili.app.viewunite.pugvanymodel.SeasonSection
import com.bapis.bilibili.app.viewunite.pugvanymodel.SectionInfo
import com.bapis.bilibili.app.viewunite.pugvanymodel.VideoEpisode
import com.bapis.bilibili.app.viewunite.pugvanymodel.ViewPugvAny
import com.bapis.bilibili.app.viewunite.v1.Arc
import com.bapis.bilibili.app.viewunite.v1.IntroductionTab
import com.bapis.bilibili.app.viewunite.v1.Tab
import com.bapis.bilibili.app.viewunite.v1.TabModule
import com.bapis.bilibili.app.viewunite.v1.TabType
import com.bapis.bilibili.app.viewunite.v1.ViewReply
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.VideoRequestIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PgcVideoDetailsTest {
    private val ids = ResolvedVideoIds(aid = 42, cid = 20)
    private val up = Staff.newBuilder().setMid(7).setName("UP").setFace("http://example.org/face")
        .setFans("100粉丝").setAttention(1).build()
    private val pgc = ViewPgcAny.newBuilder().putAllUpInfo(7, up).build()
    private val reply = ViewReply.newBuilder().setArc(Arc.newBuilder().setAid(42))
        .putReport("up_mid", "7").build()

    private fun season(latest: Int) = pgc.toBuilder().setOgvData(
        OgvData.newBuilder().setSeasonId(9).setNewEp(NewEp.newBuilder().setId(latest))
            .setReserve(Reserve.newBuilder().addAllEpisodes((1L..3L).map {
                ViewEpisode.newBuilder().setAid(it).setCid(it * 10).setEpId(it * 100)
                    .setShareUrl("https://example.org/video/BV$it").build()
            }))
    ).build()

    @Test fun episodeIdTakesPriorityOverCidThenAidThenLatest() {
        val data = season(200)
        val request = VideoRequestIds(epId = 300, cid = 20, aid = 1)
        assertEquals(ResolvedVideoIds(3, 30, 300, 9, "BV3"), data.selectEpisode(request))
        assertEquals(2L, data.selectEpisode(request.copy(epId = 999))?.aid)
        assertEquals(1L, data.selectEpisode(VideoRequestIds(aid = 1))?.aid)
        assertEquals(2L, data.selectEpisode(VideoRequestIds())?.aid)
        assertEquals(1L, season(0).selectEpisode(VideoRequestIds())?.aid)
        assertEquals(ResolvedVideoIds(epId = 999, seasonId = 9), season(999).selectEpisode(VideoRequestIds()))
        assertNull(pgc.selectEpisode(VideoRequestIds()))
    }

    @Test fun courseSelectionSkipsEmptyItemsAndPrefersRequestOverHistory() {
        fun section(id: Long, played: Boolean) = SeasonSection.newBuilder()
            .addEpisodes(Episode.getDefaultInstance())
            .addEpisodes(Episode.newBuilder().setVideoEpisode(VideoEpisode.newBuilder()
                .setEpisodeId(id).setAid(id).setCid(id * 10)
                .setHistory(EpisodeHistory.newBuilder().setLastPlay(played))))
        val course = ViewPugvAny.newBuilder().setSectionInfo(SectionInfo.newBuilder()
            .addSections(section(1, false)).addSections(section(2, true))).build()
        assertEquals(2L, course.selectEpisode(VideoRequestIds())?.epId)
        assertEquals(1L, course.selectEpisode(VideoRequestIds(cid = 10))?.epId)
        assertEquals(2L, course.selectEpisode(VideoRequestIds(epId = 2, cid = 10))?.epId)
    }

    @Test fun reportResolvesUploaderWithoutAnEpisodeList() {
        val owner = requireNotNull(pgc.resolveOwner(reply, ids))
        assertEquals(7L, owner.mid)
        assertEquals("UP", owner.name)
        assertEquals("https://example.org/face", owner.face)
        assertEquals("100粉丝", owner.fansText)
        assertTrue(owner.isFollowing)
        assertNull(owner.arcCountText)
    }

    @Test fun currentEpisodeSelectsItsOwnUploaderAcrossSections() {
        val other = up.toBuilder().setMid(8).setName("Other").build()
        val season = pgc.toBuilder().putAllUpInfo(8, other).build()
        val first = ViewEpisode.newBuilder().setCid(10).setUpInfo(Staff.newBuilder().setMid(7))
        val second = ViewEpisode.newBuilder().setCid(20).addUpInfos(Staff.newBuilder().setMid(8))
        val intro = IntroductionTab.newBuilder()
            .addModules(Module.newBuilder().setSectionData(SectionData.newBuilder().addEpisodes(first)))
            .addModules(Module.newBuilder().setSectionData(SectionData.newBuilder().addEpisodes(second)))
        val result = reply.toBuilder().setTab(Tab.newBuilder().addTabModule(
            TabModule.newBuilder().setTabType(TabType.TAB_INTRODUCTION).setIntroduction(intro)
        )).build()
        assertEquals("Other", season.resolveOwner(result, ids)?.name)
        val noReport = result.toBuilder().clearReport().build()
        assertEquals(7L, season.resolveOwner(noReport, ids.copy(cid = 10))?.mid)
        assertEquals(8L, season.resolveOwner(noReport, ids)?.mid)
        assertNull(season.resolveOwner(noReport, ids.copy(cid = 99)))
    }

    @Test fun missingOrMismatchedIdentitiesDoNotSelectAnArbitraryUploader() {
        assertNull(pgc.resolveOwner(reply.toBuilder().clearReport().build(), ids))
        assertNull(pgc.resolveOwner(reply, ids.copy(aid = 43)))
        assertNull(pgc.toBuilder().putAllUpInfo(7, up.toBuilder().setMid(8).build()).build().resolveOwner(reply, ids))
    }
}
