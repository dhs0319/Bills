package com.dhs0319.bills.infra.player

import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun mp4Box(type: String, payload: Int = 0, extended: Boolean = false): ByteArray =
    ByteBuffer.allocate(payload + if (extended) 16 else 8).apply {
        putInt(if (extended) 1 else capacity()).put(type.toByteArray())
        if (extended) putLong(capacity().toLong())
    }.array()

@OptIn(ExperimentalCoroutinesApi::class)
class DashIndexTest {
    @Test
    fun readsNormalAndExtendedBoxes() {
        for (extended in listOf(false, true)) {
            val moov = mp4Box("moov", 40, extended)
            val sidx = mp4Box("sidx", 24, extended)
            val scan = scanDashIndex(mp4Box("ftyp") + moov + sidx + mp4Box("mdat")) as DashIndexScan.Complete
            assertEquals(DashIndex((8 + moov.size).toLong(), (8 + moov.size).toLong(), sidx.size.toLong()), scan.index)
        }
    }

    @Test
    fun reportsTheRequiredLengthForTruncatedHeadersAndBodies() {
        assertEquals(DashIndexScan.NeedMore(8), scanDashIndex(ByteArray(3)))
        assertEquals(DashIndexScan.NeedMore(16), scanDashIndex(mp4Box("moov", 32, true).copyOf(12)))
        assertEquals(DashIndexScan.NeedMore(48), scanDashIndex(mp4Box("moov", 32, true).copyOf(16)))
    }

    @Test
    fun zeroSizeUsesTheActualFileLength() {
        val moov = mp4Box("moov")
        val sidx = mp4Box("sidx", 16).apply { fill(0, 0, 4) }
        val data = moov + sidx
        assertEquals(DashIndex(8, 8, 24), (scanDashIndex(data, data.size.toLong()) as DashIndexScan.Complete).index)
    }

    @Test
    fun rejectsOversizedInvalidAndMissingIndexes() {
        val huge = ByteBuffer.allocate(8).putInt(Int.MAX_VALUE).put("moov".toByteArray()).array()
        val badSize = ByteBuffer.allocate(8).putInt(4).put("moov".toByteArray()).array()
        for (data in listOf(huge, badSize, mp4Box("mdat", MAX_DASH_INDEX_BYTES))) {
            try { scanDashIndex(data); throw AssertionError("Invalid index accepted") } catch (_: IOException) { }
        }
    }

    @Test
    fun cacheEvictsByBytesAndExpiresEntries() = runTest {
        var now = 0L
        var loads = 0
        val cache = DashIndexCache({ now }, maxBytes = 32, ttlMs = 100)
        suspend fun read(key: String) = cache.getOrLoad(key) {
            loads++
            DashIndexData(DashIndex(8, 8, 8), ByteArray(24))
        }
        val first = read("a")
        assertSame(first, read("a"))
        assertEquals(1, loads)
        read("b")
        read("a")
        assertEquals(3, loads)
        now = 100
        read("a")
        assertEquals(4, loads)
    }

    @Test
    fun simultaneousReadersShareOneSuccessfulLoad() = runTest {
        val cache = DashIndexCache({ 0 })
        val finish = CompletableDeferred<Unit>()
        var loads = 0
        val readers = List(4) {
            async { cache.getOrLoad("same") { loads++; finish.await(); DashIndexData(DashIndex(8, 8, 8), ByteArray(16)) } }
        }
        runCurrent()
        assertEquals(1, loads)
        finish.complete(Unit)
        val result = readers.first().await()
        readers.forEach { assertSame(result, it.await()) }
        assertEquals(1, loads)
    }

    @Test
    fun aCanceledProducerDoesNotLeaveOrphanWorkOrPoisonTheCache() = runTest {
        val cache = DashIndexCache({ 0 })
        val producer = async { cache.getOrLoad("a") { awaitCancellation() } }
        runCurrent()
        val waiter = async { cache.getOrLoad("a") { DashIndexData(DashIndex(8, 8, 8), ByteArray(16)) } }
        runCurrent()
        producer.cancelAndJoin()
        val result = waiter.await()
        assertTrue(producer.isCancelled)
        assertSame(result, cache.getOrLoad("a") { throw AssertionError("Unexpected reload") })
    }

    @Test
    fun aFailedLoadCanBeRetried() = runTest {
        val cache = DashIndexCache({ 0 })
        try { cache.getOrLoad("a") { throw IOException("offline") } } catch (_: IOException) { }
        val expected = DashIndexData(DashIndex(8, 8, 8), ByteArray(16))
        assertSame(expected, cache.getOrLoad("a") { expected })
    }
}
