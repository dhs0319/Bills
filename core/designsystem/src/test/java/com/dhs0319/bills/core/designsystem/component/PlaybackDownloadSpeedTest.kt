package com.dhs0319.bills.core.designsystem.component

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackDownloadSpeedTest {
    @Test
    fun kilobytesTruncateAndMegabytesRoundToOneDecimal() {
        val mb = 1024L * 1024L
        assertEquals("0 KB/s", formatPlaybackDownloadSpeed(-1L))
        assertEquals("0 KB/s", formatPlaybackDownloadSpeed(0L))
        assertEquals("1 KB/s", formatPlaybackDownloadSpeed(2047L))
        assertEquals("1023 KB/s", formatPlaybackDownloadSpeed(mb - 1))
        assertEquals("1.0 MB/s", formatPlaybackDownloadSpeed(mb))
        assertEquals("1.3 MB/s", formatPlaybackDownloadSpeed(mb + mb / 4))
        assertEquals("2.0 MB/s", formatPlaybackDownloadSpeed(2 * mb - 1))
    }
}
