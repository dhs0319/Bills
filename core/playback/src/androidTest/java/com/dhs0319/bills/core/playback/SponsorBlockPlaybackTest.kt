package com.dhs0319.bills.core.playback

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.test.platform.app.InstrumentationRegistry
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.PlaybackSource
import com.dhs0319.bills.core.model.ResolvedVideoIds
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SkipMode
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.settings.SegmentRule
import com.dhs0319.bills.core.settings.SponsorBlockConfig
import com.dhs0319.bills.core.settings.SponsorBlockSettings
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@UnstableApi
class SponsorBlockPlaybackTest {
    @Test
    fun refreshedMirrorListReplacesPreviousFileOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("server-list", ".json", context.cacheDir)
        try {
            var host = "first.example.org"
            val catalog = SponsorBlockServerCatalog({ file }) {
                """{"servers":[{"role":"mirror","url":"https://$host"}]}"""
            }
            assertEquals(host, catalog.load(false).last().nodes.last().server.host)
            host = "second.example.org"
            assertEquals(host, catalog.load(true).last().nodes.last().server.host)
            val reopened = SponsorBlockServerCatalog({ file }) { error("缓存未过期时不应请求网络") }
            assertEquals(host, reopened.load(false).single().nodes.last().server.host)
        } finally {
            file.delete()
        }
    }

    @Test
    fun disabledPlaybackIgnoresRuleEditsUntilReenabled() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = SponsorBlockSettings(context)
        val original = settings.config.first()
        val category = SegmentCategory.Sponsor
        val rule = SegmentRule(SkipMode.Once, 123)
        try {
            settings.setEnabled(false)
            withTimeout(5000) {
                val updates = settings.playbackConfig.produceIn(this)
                try {
                    assertEquals(SponsorBlockConfig(), updates.receive())
                    val mirror = requireNotNull(SponsorBlockServer.fromHost("mirror.example.org"))
                    settings.setServer(mirror)
                    assertEquals(mirror, SponsorBlockSettings(context).config.first().server)
                    settings.setMode(category, rule.mode)
                    settings.setColor(category, rule.color)
                    assertEquals(rule, settings.config.first().rule(category))
                    settings.setEnabled(true)
                    assertEquals(settings.config.first(), updates.receive())
                    settings.setServer(SponsorBlockServer.Primary)
                    assertEquals(SponsorBlockServer.Primary, updates.receive().server)
                    settings.setColor(category, 456)
                    assertEquals(rule.copy(color = 456), updates.receive().rule(category))
                    settings.setMode(category, SkipMode.Manual)
                    assertEquals(SegmentRule(SkipMode.Manual, 456), updates.receive().rule(category))
                    settings.setEnabled(false)
                    assertEquals(SponsorBlockConfig(), updates.receive())
                } finally {
                    updates.cancel()
                }
            }
        } finally {
            settings.setServer(original.server)
            settings.setMode(category, original.rule(category).mode)
            settings.setColor(category, original.rule(category).color)
            settings.setEnabled(original.enabled)
        }
    }

    @Test
    fun automaticJumpReachesManualSegmentAndReplayKeepsIntro() = runBlocking {
        withContext(Dispatchers.Main) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val player = ExoPlayer.Builder(context).build()
            val state = MutableStateFlow(VideoPlaybackState(
                biz = PlayBiz.UGC,
                ids = ResolvedVideoIds(bvid = "BVtest", cid = 7),
                isPreparing = true
            ))
            val fetched = CompletableDeferred<Unit>()
            val jumps = mutableListOf<Long>()
            val session = SponsorBlockSession(
                settings = flowOf(SponsorBlockConfig(enabled = true)),
                fetch = { _, _, cid ->
                    parseSponsorSegments("""[
                        {"cid":7,"category":"intro","actionType":"skip","segment":[0.3,3]},
                        {"cid":7,"category":"sponsor","actionType":"skip","segment":[3,7]}
                    ]""", cid).also { fetched.complete(Unit) }
                },
                positionMs = { player.currentPosition },
                seekTo = { jumps += it; player.seekTo(it) }
            )
            try {
                player.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        val discontinuity = events.contains(Player.EVENT_POSITION_DISCONTINUITY)
                        state.value = state.value.copy(
                            isPlaying = player.isPlaying,
                            speed = player.playbackParameters.speed,
                            seekEventId = state.value.seekEventId + if (discontinuity) 1 else 0
                        )
                    }
                })
                session.start(this, state)
                withTimeout(5000) { fetched.await() }
                assertEquals(emptyList<Long>(), jumps)
                assertNull(session.prompt.value)
                player.setMediaSource(SilenceMediaSource.Factory().setDurationUs(10_000_000L).createMediaSource())
                player.prepare()
                state.value = state.value.copy(
                    isPreparing = false,
                    playbackSource = PlaybackSource(
                        PlayBiz.UGC, 10_000L, emptyList(), emptyList(), emptyList(), null, false, false, null
                    )
                )
                player.setPlaybackSpeed(1.5f)
                player.play()
                val undo = withTimeout(8000) { session.prompt.filterNotNull().first() }
                player.pause()
                assertEquals(listOf(3000L), jumps)
                val resume = requireNotNull(undo.resumePositionMs)
                session.activate(undo)
                assertEquals(resume, player.currentPosition)
                player.play()
                val prompt = withTimeout(5000) { session.prompt.filterNotNull().first() }
                player.pause()
                assertEquals(SegmentCategory.Sponsor, prompt.segment.category)
                session.activate(prompt)
                assertEquals(7000L, player.currentPosition)
                assertNull(session.prompt.value)
                player.seekTo(500L)
                player.play()
                withTimeout(5000) { while (player.currentPosition < 900L) delay(50) }
                assertEquals(listOf(3000L, resume, 7000L), jumps)
            } finally {
                coroutineContext.cancelChildren()
                player.release()
            }
        }
    }
}
