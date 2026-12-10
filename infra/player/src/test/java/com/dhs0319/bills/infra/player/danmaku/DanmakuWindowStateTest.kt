package com.dhs0319.bills.infra.player.danmaku

import com.dhs0319.bills.core.model.DanmakuCanvasMode
import com.dhs0319.bills.core.model.DanmakuSessionState
import com.dhs0319.bills.core.model.DanmakuWindow
import com.dhs0319.bills.core.model.PlayerSettingsState
import org.junit.Assert.*
import org.junit.Test

class DanmakuWindowStateTest {
    @Test fun continuousPlaybackRetainsAtMostThreeAdjacentWindows() {
        val tracker = DanmakuWindowState()
        for (id in 1L..100L) {
            val update = tracker.update(state(id), id, false)!!
            assertEquals(id == 1L, update.reset)
            assertEquals((maxOf(1L, id - 1L)..id + 1L).toList(), update.windows.map { it.id })
            assertNull(tracker.update(state(id), id, false))
        }
    }

    @Test fun prefetchedWindowIsPromotedWithoutReset() {
        val tracker = DanmakuWindowState()
        val prefetched = DanmakuWindow(2, emptyList())
        tracker.update(DanmakuSessionState("source", DanmakuWindow(1, emptyList()), prefetched), 1, false)
        val update = tracker.update(DanmakuSessionState("source", prefetched, DanmakuWindow(3, emptyList())), 2, false)!!
        assertFalse(update.reset)
        assertSame(prefetched, update.windows[1])
        assertEquals(listOf(1L, 2L, 3L), update.windows.map { it.id })
    }

    @Test fun unavailableWindowDoesNotDestroyPreviousStateAndLatePrefetchIsAdded() {
        val tracker = DanmakuWindowState()
        tracker.update(state(1, prefetch = false), 1, false)
        assertNull(tracker.update(DanmakuSessionState(), 2, false))
        val update = tracker.update(state(1), 1, false)!!
        assertFalse(update.reset)
        assertEquals(listOf(1L, 2L), update.windows.map { it.id })
    }

    @Test fun seekAndClearDiscardOldTracksEvenInsideTheSameWindow() {
        val tracker = DanmakuWindowState()
        tracker.update(state(4), 4, false)
        assertTrue(tracker.update(state(4), 4, true)!!.reset)
        assertTrue(tracker.update(state(9), 9, false)!!.reset)
        assertTrue(tracker.update(state(8), 8, false)!!.reset)
        tracker.clear()
        assertTrue(tracker.update(state(8), 8, false)!!.reset)
    }

    @Test fun oldModeValuesMigrateToSoftwareAndHardwareRequiresApi26() {
        for (stored in listOf("Original", "Software", "invalid")) {
            assertEquals(DanmakuCanvasMode.Software, DanmakuCanvasMode.fromStoredValue(stored))
        }
        assertEquals(DanmakuCanvasMode.Hardware, DanmakuCanvasMode.fromStoredValue(null))
        assertEquals(DanmakuCanvasMode.Hardware, PlayerSettingsState().danmakuCanvasMode)
        assertEquals(DanmakuCanvasMode.Hardware, DanmakuCanvasMode.fromStoredValue("Hardware"))
        assertEquals(DanmakuCanvasMode.Software, DanmakuCanvasMode.Hardware.supportedOn(24))
        assertEquals(DanmakuCanvasMode.Software, DanmakuCanvasMode.Hardware.supportedOn(25))
        assertEquals(DanmakuCanvasMode.Hardware, DanmakuCanvasMode.Hardware.supportedOn(26))
    }

    private fun state(id: Long, prefetch: Boolean = true) = DanmakuSessionState(
        sourceKey = "source",
        window = DanmakuWindow(id, emptyList()),
        prefetchWindow = if (prefetch) DanmakuWindow(id + 1, emptyList()) else null
    )
}
