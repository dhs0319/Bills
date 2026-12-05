package com.dhs0319.bills.infra.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TransferSpeedMeterTest {
    @Test
    fun disabledMeterIgnoresTraffic() {
        val meter = TransferSpeedMeter()
        meter.addBytes(100_000)
        assertFalse(meter.enabled)
        assertEquals(0L, meter.sample(1_000L))
        meter.setEnabled(true, 1_000L)
        assertEquals(0L, meter.sample(2_000L))
    }

    @Test
    fun samplingUsesElapsedTimeInsteadOfAssumingTheTimerRanOnTime() {
        val meter = TransferSpeedMeter()
        meter.setEnabled(true, 0L)
        meter.addBytes(4_000)
        assertEquals(700L, meter.sample(2_000L))
        meter.addBytes(1_000)
        assertEquals(1_155L, meter.sample(2_500L))
    }

    @Test
    fun repeatedEnableDoesNotDiscardTheCurrentWindow() {
        val meter = TransferSpeedMeter()
        meter.setEnabled(true, 0L)
        meter.addBytes(1_000)
        meter.setEnabled(true, 500L)
        assertEquals(350L, meter.sample(1_000L))
    }

    @Test
    fun resubscribingDoesNotReuseBytesOrSmoothingFromPreviousPlayback() {
        val meter = TransferSpeedMeter()
        meter.setEnabled(true, 0L)
        meter.addBytes(100_000)
        meter.sample(1_000L)
        meter.addBytes(100_000)
        meter.setEnabled(false, 1_500L)
        meter.addBytes(100_000)
        meter.setEnabled(true, 5_000L)
        meter.addBytes(1_000)
        assertEquals(350L, meter.sample(6_000L))
    }

    @Test
    fun zeroElapsedTimeDoesNotLoseBytes() {
        val meter = TransferSpeedMeter()
        meter.setEnabled(true, 100L)
        meter.addBytes(1_000)
        assertEquals(0L, meter.sample(100L))
        assertEquals(350L, meter.sample(1_100L))
    }
}
