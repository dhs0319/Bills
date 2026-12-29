package com.dhs0319.bills.core.playback

import com.dhs0319.bills.core.model.PlaybackAudio
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.VideoCdnMode
import com.dhs0319.bills.core.model.selectPlaybackCdn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoAudioSelectionTest {
    private fun audio(id: Int) = PlaybackAudio(id, "audio-$id", emptyList(), 0, 0, null)

    private val standard = listOf(audio(30280), audio(30216), audio(30232))

    private fun stream(quality: Int, linkedId: Int? = null) = PlaybackStream.Dash(
        quality = quality,
        format = "dash",
        description = "",
        width = null,
        height = null,
        mimeType = null,
        needVip = false,
        needLogin = false,
        supportDrm = false,
        videoUrl = "video",
        videoBackupUrls = emptyList(),
        audioId = linkedId,
        bandwidth = 0,
        codecId = 7,
        frameRate = null
    )

    @Test
    fun automaticQualityFollowsAvailableVideoWithoutDependingOnAudioOrder() {
        for (audios in listOf(standard, standard.reversed())) {
            for (quality in listOf(16, 32)) {
                assertEquals(30216, selectVideoAudio(stream(quality), audios, 0)?.id)
            }
            for (quality in listOf(64, 74)) {
                assertEquals(30232, selectVideoAudio(stream(quality), audios, 0)?.id)
            }
            for (quality in listOf(80, 112, 120, 127)) {
                assertEquals(30280, selectVideoAudio(stream(quality), audios, 0)?.id)
            }
        }
    }

    @Test
    fun explicitPreferenceWinsThenLinkedAudioThenVideoQuality() {
        val linked = stream(80, 30232)
        assertEquals(30216, selectVideoAudio(linked, standard, 30216)?.id)
        assertEquals(30232, selectVideoAudio(linked, standard, 0)?.id)
        assertEquals(30232, selectVideoAudio(linked, standard, 30251)?.id)
        assertEquals(30280, selectVideoAudio(stream(80, 999), standard, 0)?.id)
    }

    @Test
    fun missingTierFallsBackToAnAvailableStandardTrack() {
        val lowAndHigh = listOf(audio(30280), audio(30216))
        assertEquals(30216, selectVideoAudio(stream(64), lowAndHigh, 0)?.id)
        assertEquals(30232, selectVideoAudio(stream(32), listOf(audio(30232)), 0)?.id)
        assertEquals(30232, selectVideoAudio(stream(80), listOf(audio(30232), audio(30216)), 0)?.id)
        assertNull(selectVideoAudio(stream(80), emptyList(), 0))
    }

    @Test
    fun explicitChoiceStillWinsWhenLinkedAndMatchingTracksComeFirst() {
        val audios = standard + audio(30251)
        assertEquals(30251, selectVideoAudio(stream(80, 30216), audios, 30251)?.id)
        assertEquals(30216, selectVideoAudio(stream(80, 30216), audios, 30250)?.id)
        assertEquals(30280, selectVideoAudio(stream(80), listOf(audio(999)) + standard, 0)?.id)
    }

    @Test
    fun cdnSelectionReusesDistinctOriginalUrlsInFallbackOrder() {
        val video = stream(80).copy(videoBackupUrls = listOf("", "v1", "video", "v1", "v2"))
        val audio = audio(30280).copy(backupUrls = listOf("a1", " ", "a1"))
        val cdn = requireNotNull(selectPlaybackCdn(video, audio, VideoCdnMode.Backup2))
        assertEquals("v2", cdn.videoUrl)
        assertEquals("a1", cdn.audioUrl)
        assertEquals(listOf("video", "v1", "v2"), cdn.videoCandidates)
        assertEquals(listOf("audio-30280", "a1"), cdn.audioCandidates)
        val silent = requireNotNull(selectPlaybackCdn(stream(80), null, VideoCdnMode.Backup1))
        assertEquals("video", silent.videoUrl)
        assertNull(silent.audioUrl)
        assertEquals(emptyList<String>(), silent.audioCandidates)
    }

    @Test
    fun dolbyAndLosslessRequireAnExplicitPreferenceEvenWhenLinked() {
        for (id in listOf(30250, 30251)) {
            val audios = listOf(audio(id)) + standard
            assertEquals(30280, selectVideoAudio(stream(80, id), audios, 0)?.id)
            assertEquals(id, selectVideoAudio(stream(64, 30232), audios, id)?.id)
            assertNull(selectVideoAudio(stream(64, id), listOf(audio(id)), 0))
        }
    }
}
