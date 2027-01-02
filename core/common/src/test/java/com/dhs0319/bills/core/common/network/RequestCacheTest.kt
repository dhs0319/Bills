package com.dhs0319.bills.core.common.network

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestCacheTest {
    @Test fun onlyFreshEntriesAreReusedAndLeastRecentlyUsedIsEvicted() = runBlocking {
        var time = 0L
        val cache = RequestCache<Pair<Long, Long>, Int>(2, 30_000) { time }
        var calls = 0
        suspend fun load(mid: Long, aid: Long) = cache.getOrLoad(mid to aid) { ++calls }
        assertEquals(1, load(1, 42))
        assertEquals(2, load(2, 42))
        time = 29_999
        assertEquals(1, load(1, 42))
        assertEquals(3, load(1, 43))
        assertEquals(4, load(2, 42))
        assertEquals(3, load(1, 43))
        time += 30_000
        assertEquals(5, load(1, 43))
    }

    @Test fun concurrentMissesShareOneLoadButOtherKeysDoNotWait() = runBlocking {
        val cache = RequestCache<Long, String>(2, 30_000) { 0L }
        val response = CompletableDeferred<String>()
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { response.await() } }
        val second = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { error("duplicate") } }
        assertEquals("other", cache.getOrLoad(2) { "other" })
        response.complete("shared")
        assertEquals("shared", first.await())
        assertEquals("shared", second.await())
    }

    @Test fun activePageCanRetryWhenOriginalPageLeaves() = runBlocking {
        val cache = RequestCache<Long, String>(1, 30_000) { 0L }
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrLoad(1) { CompletableDeferred<String>().await() }
        }
        val next = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { "retry" } }
        first.cancelAndJoin()
        assertEquals("retry", next.await())
        assertEquals("retry", cache.getOrLoad(1) { error("missing") })
    }

    @Test fun leavingWaiterDoesNotCancelTheOriginalRequest() = runBlocking {
        val cache = RequestCache<Long, String>(1, 30_000) { 0L }
        val response = CompletableDeferred<String>()
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { response.await() } }
        val other = async(start = CoroutineStart.UNDISPATCHED) { cache.getOrLoad(1) { error("duplicate") } }
        other.cancelAndJoin()
        response.complete("ok")
        assertEquals("ok", first.await())
    }

    @Test fun unsuccessfulRequestsAreNotCached() = runBlocking {
        val cache = RequestCache<Long, String>(1, 30_000) { 0L }
        assertNull(cache.getOrLoad(42) { null })
        assertEquals("offline", runCatching { cache.getOrLoad(42) { error("offline") } }.exceptionOrNull()?.message)
        assertEquals("retry", cache.getOrLoad(42) { "retry" })
    }
}
