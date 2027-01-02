package com.dhs0319.bills.feature.favorite.folder

import com.dhs0319.bills.core.favorite.FavoriteFolderPreview
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritePreviewCacheTest {
    private val preview = FavoriteFolderPreview("2:1", "标题", null)

    @Test
    fun leavingScreenCancelsQueuedAndRunningRequests() = runTest {
        val started = mutableListOf<Long>()
        val pending = CompletableDeferred<Unit>()
        val cache = FavoritePreviewCache({ fid ->
            started.add(fid)
            pending.await()
            listOf(preview)
        }, { false })
        val generation = cache.reset()
        val jobs = (1L..5L).associateWith { fid -> launch { cache.load(fid, generation) } }
        runCurrent()
        assertEquals(listOf(1L, 2L, 3L), started)
        jobs.getValue(4).cancel()
        jobs.getValue(1).cancel()
        runCurrent()
        assertEquals(listOf(1L, 2L, 3L, 5L), started)
        pending.complete(Unit)
        runCurrent()
        assertEquals(setOf(2L, 3L, 5L), cache.items.keys)
        cache.load(5, generation)
        assertEquals(4, started.size)
    }

    @Test
    fun resetDiscardsBothQueuedWorkAndLateResponses() = runTest {
        val started = mutableListOf<Long>()
        val pending = CompletableDeferred<Unit>()
        val cache = FavoritePreviewCache({ fid ->
            started.add(fid)
            withContext(NonCancellable) { pending.await() }
            listOf(preview)
        }, { false })
        val old = cache.reset()
        for (fid in 1L..4L) launch { cache.load(fid, old) }
        runCurrent()
        val fresh = cache.reset()
        pending.complete(Unit)
        runCurrent()
        assertEquals(listOf(1L, 2L, 3L), started)
        assertTrue(cache.items.isEmpty())
        cache.load(1, fresh)
        assertEquals(listOf(preview), cache.items[1L])
        cache.reset()
        assertTrue(cache.items.isEmpty())
    }

    @Test
    fun deletingFolderDropsItsPreviewAndKeepsOtherCachedFolders() = runTest {
        val cache = FavoritePreviewCache({ listOf(preview) }, { false })
        val generation = cache.reset()
        cache.load(1L, generation)
        cache.load(2L, generation)
        cache.removeFolder(1L)
        cache.load(1L, generation)
        assertEquals(setOf(2L), cache.items.keys)
    }

    @Test
    fun deletionDiscardsOnlyThatFoldersLateResponse() = runTest {
        val pending = CompletableDeferred<Unit>()
        val cache = FavoritePreviewCache({ pending.await(); listOf(preview) }, { false })
        val generation = cache.reset()
        launch { cache.load(1L, generation) }
        launch { cache.load(2L, generation) }
        runCurrent()
        cache.removeFolder(1L)
        pending.complete(Unit)
        runCurrent()
        assertEquals(setOf(2L), cache.items.keys)
        cache.load(1L, cache.reset())
        assertEquals(setOf(1L), cache.items.keys)
    }

    @Test
    fun removalAffectsExistingAndPendingPreviews() = runTest {
        val removed = mutableSetOf<String>()
        val pending = CompletableDeferred<Unit>()
        val cache = FavoritePreviewCache({ fid ->
            if (fid == 2L) pending.await()
            listOf(preview, preview.copy(key = "302:1"))
        }, removed::contains)
        val generation = cache.reset()
        cache.load(1, generation)
        launch { cache.load(2, generation) }
        runCurrent()
        removed.add(preview.key)
        cache.remove(preview.key)
        pending.complete(Unit)
        runCurrent()
        assertFalse(cache.items.isEmpty())
        assertEquals(listOf("302:1"), cache.items[1L]?.map { it.key })
        assertEquals(cache.items[1L], cache.items[2L])
    }
}
