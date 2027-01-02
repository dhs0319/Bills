package com.dhs0319.bills.feature.home.paging

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.*
import org.junit.Test

class HomePageWindowTest {
    @Test fun frontAndBackKeepPageOrderAndOldSnapshotsAfterRecycling() {
        val removed = mutableListOf<List<Int>>()
        val window = HomePageWindow<Int>(8, 6) { removed.add(it) }
        fun add(vararg ids: Int, front: Boolean = false) = window.add(ids.toList(), front) {}
        val first = add(1, 2)
        add(3, 4, 5)
        add(10, front = true)
        val full = add(20, 21, front = true)
        val latest = add(6, 7)
        assertEquals(listOf(listOf(1, 2, 3, 4, 5)), removed)
        assertEquals(listOf(20, 21, 10, 6, 7), latest)
        window.clear()
        assertEquals(listOf(1, 2), first)
        assertEquals(listOf(20, 21, 10, 1, 2, 3, 4, 5), full)
        assertEquals(listOf(42), add(42))
    }

    @Test fun aSingleLargePageIsKeptIntactAndHasNoDanglingBoundary() {
        val window = HomePageWindow<Int>(5, 3)
        window.add(listOf(1, 2), false) {}
        val large = (3..10).toList()
        assertEquals(large, window.add(large, true) {})
        assertNull(window.boundary)
        assertEquals(listOf(11), window.add(listOf(11), false) {})
        assertNull(window.boundary)
        assertEquals(large.size, window.removedOnAppend)
    }

    @Test fun fiveThousandItemsStayBoundedWithoutChangingOlderSnapshots() {
        val accepted = hashSetOf<Int>()
        val window = HomePageWindow<Int>(1_200, 1_000)
        var snapshot: List<Int> = emptyList()
        var thousand: List<Int> = emptyList()
        var peak = 0
        repeat(250) { page ->
            val added = (page * 20 until page * 20 + 20).toList()
            accepted.addAll(added)
            snapshot = window.add(added, false) { assertTrue(accepted.remove(it)) }
            assertEquals(accepted.size, snapshot.size)
            peak = maxOf(peak, snapshot.size)
            if (page == 49) thousand = snapshot
        }
        assertEquals(1_200, peak)
        assertEquals((0 until 1_000).toList(), thousand)
        assertEquals((3_960 until 5_000).toList(), snapshot)
        assertEquals(snapshot.toSet(), accepted)
        if (System.getenv("BILLS_HOME_BENCHMARK") == "1") comparePagePublication()
    }

    // 只测发布已去重的 20 张卡片。5,000 张对照临时放宽上限，避免混入回收成本。
    private fun comparePagePublication() {
        for (size in listOf(100, 1000, 5000)) {
            val existing = (0 until size).chunked(20)
            val added = (-20 until 0).toList()
            for (prepend in listOf(false, true)) {
                val old = mutableStateListOf<Int>().apply { existing.forEach { addAll(it) } }
                val baseline = old.toList()
                val window = HomePageWindow<Int>(size + 20, size)
                val oldTimes = LongArray(500)
                val newTimes = LongArray(500)
                repeat(700) { i ->
                    window.clear()
                    existing.forEach { window.add(it, false) {} }
                    val start = System.nanoTime()
                    if (prepend) old.addAll(0, added) else old.addAll(added)
                    val oldItems = old.toList()
                    val middle = System.nanoTime()
                    val newItems = window.add(added, prepend) {}
                    val end = System.nanoTime()
                    if (i >= 200) {
                        oldTimes[i - 200] = middle - start
                        newTimes[i - 200] = end - middle
                    }
                    assertEquals(size + 20, newItems.size)
                    assertEquals(oldItems.first(), newItems.first())
                    assertEquals(oldItems.last(), newItems.last())
                    old.clear()
                    old.addAll(baseline)
                }
                oldTimes.sort()
                newTimes.sort()
                println("HOME_BENCH size=$size prepend=$prepend baselineNs=${oldTimes[249]}/${oldTimes[474]} windowNs=${newTimes[249]}/${newTimes[474]}")
            }
        }
    }
}
