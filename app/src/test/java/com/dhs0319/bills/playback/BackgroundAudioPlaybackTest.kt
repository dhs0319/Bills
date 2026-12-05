package com.dhs0319.bills.playback

import com.dhs0319.bills.core.model.PlayerPlaybackPrefs
import com.dhs0319.bills.infra.player.EngineSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BackgroundAudioPlaybackTest {
    private fun audio() = EngineSource.Progressive(
        listOf(EngineSource.ProgressiveSegment("https://example.invalid/audio", 60_000L)),
        isAudioOnly = true
    )

    @Test
    fun audioAndVideoUseIndependentSettingsForAllCombinations() {
        val videos = listOf(
            EngineSource.Progressive(emptyList()),
            EngineSource.SingleFileDash("video"),
            EngineSource.LocalMerged("video"),
            EngineSource.LiveFlv("live")
        )
        for (videoEnabled in listOf(false, true)) {
            for (audioEnabled in listOf(false, true)) {
                val prefs = PlayerPlaybackPrefs(
                    backgroundPlayback = videoEnabled,
                    backgroundAudioPlayback = audioEnabled
                )
                assertEquals(audioEnabled, audio().allowsBackgroundPlayback(prefs))
                videos.forEach { assertEquals(videoEnabled, it.allowsBackgroundPlayback(prefs)) }
                assertFalse(null.allowsBackgroundPlayback(prefs))
            }
        }
    }

    @Test
    fun disabledAudioPausesInBackgroundAndResumesOnlyOnReturn() {
        val policy = BackgroundAudioPlayback()
        val source = audio()
        assertNull(policy.update(source, true, false, true))
        assertEquals(false, policy.update(source, true, false, false))
        assertNull(policy.update(source, false, false, false))
        assertEquals(true, policy.update(source, false, false, true))
        assertNull(policy.update(source, false, false, true))
    }

    @Test
    fun enabledAudioContinuesAndAlreadyPausedAudioNeverAutoplays() {
        val policy = BackgroundAudioPlayback()
        val source = audio()
        assertNull(policy.update(source, true, true, false))
        assertNull(policy.update(source, false, false, false))
        assertNull(policy.update(source, false, false, true))
    }

    @Test
    fun changingTheSettingWhileInBackgroundAppliesToCurrentAudio() {
        val policy = BackgroundAudioPlayback()
        val source = audio()
        assertNull(policy.update(source, true, true, false))
        assertEquals(false, policy.update(source, true, false, false))
        assertEquals(true, policy.update(source, false, true, false))
    }

    @Test
    fun replacedOrClearedSourcesAreNotResumed() {
        val policy = BackgroundAudioPlayback()
        val source = audio()
        assertEquals(false, policy.update(source, true, false, false))
        // Even an equal source represents a new playback request.
        assertNull(policy.update(audio(), false, false, true))
        assertEquals(false, policy.update(source, true, false, false))
        assertNull(policy.update(null, false, false, false))
        assertNull(policy.update(source, false, false, true))
    }

    @Test
    fun aSourceLoadedAfterEnteringBackgroundStillObeysTheAudioSetting() {
        val policy = BackgroundAudioPlayback()
        assertNull(policy.update(null, false, false, false))
        assertEquals(false, policy.update(audio(), true, false, false))
    }

    @Test
    fun audioPolicyDoesNotPauseOrResumeVideo() {
        val policy = BackgroundAudioPlayback()
        assertEquals(false, policy.update(audio(), true, false, false))
        val video = EngineSource.Progressive(emptyList())
        assertNull(policy.update(video, true, false, false))
        assertNull(policy.update(video, false, false, true))
    }

    @Test
    fun finishedOrFailedAudioNeverAutomaticallyRestarts() {
        val policy = BackgroundAudioPlayback()
        val source = audio()
        assertNull(policy.update(source, true, false, false, canResume = false))
        assertNull(policy.update(source, false, false, true))
        assertEquals(false, policy.update(source, true, false, false))
        assertNull(policy.update(source, false, false, true, canResume = false))
        assertNull(policy.update(source, false, true, true))
    }
}
