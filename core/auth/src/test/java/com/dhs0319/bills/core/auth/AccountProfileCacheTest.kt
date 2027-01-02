package com.dhs0319.bills.core.auth

import com.dhs0319.bills.core.model.User
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AccountProfileCacheTest {
    private val cache = AccountProfileCache()
    private val user = User(42L, "测试账号", "", level = 5)

    @Test
    fun concurrentOpenAndReentryReadOnceEvenWhenEmpty() = runTest {
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val first = launch {
            cache.load {
                started.complete(Unit)
                finish.await()
                emptyMap()
            }
        }
        started.await()
        val second = launch { cache.load { error("不应并发读取") } }
        finish.complete(Unit)
        first.join()
        second.join()
        cache.load { error("空列表也应命中缓存") }
        assertTrue(cache.profiles.value!!.isEmpty())
    }

    @Test
    fun mutationDuringLoadCannotRestoreDeletedAccount() = runTest {
        var reads = 0
        cache.load {
            if (++reads == 1) {
                cache.remove(7L)
                mapOf(7L to null)
            } else {
                mapOf(user.mid to AccountProfile(user))
            }
        }
        assertEquals(2, reads)
        assertEquals(setOf(user.mid), cache.profiles.value?.keys)
    }

    @Test
    fun cancelledFirstOpenAllowsRetry() = runTest {
        val started = CompletableDeferred<Unit>()
        val first = launch {
            cache.load {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        first.cancelAndJoin()
        assertNull(cache.profiles.value)
        cache.load { mapOf(user.mid to null) }
        assertTrue(user.mid in cache.profiles.value!!)
    }

    @Test
    fun verifiedLoginPublishesCompleteProfileAndReplacesOldDetails() = runTest {
        cache.load { emptyMap() }
        cache.add(user.mid, user)
        assertEquals(AccountProfile(user), cache.profiles.value?.get(user.mid))
        val refreshed = user.copy(name = "新昵称")
        cache.add(user.mid, refreshed)
        assertEquals(mapOf(user.mid to AccountProfile(refreshed)), cache.profiles.value)
    }

    @Test
    fun nonDisplayChangesKeepSnapshotWhileAvatarUpdatesRefreshIt() = runTest {
        cache.load { mapOf(user.mid to AccountProfile(user)) }
        val snapshot = cache.profiles.value
        val updated = user.copy(level = 6, coins = 25.0, sign = "新签名")
        cache.save(updated)
        assertSame(snapshot, cache.profiles.value)
        cache.add(user.mid, updated)
        assertSame(snapshot, cache.profiles.value)
        cache.save(updated.copy(avatar = "new-avatar"))
        assertEquals(AccountProfile(user.name, "new-avatar"), cache.profiles.value?.get(user.mid))
    }

    @Test
    fun loginImportSwitchAndRemovalUpdateOnlySavedProfiles() = runTest {
        cache.add(user.mid)
        assertNull(cache.profiles.value)
        cache.load { mapOf(user.mid to null) }
        cache.save(user)
        val saved = cache.profiles.value
        cache.add(user.mid)
        assertSame(saved, cache.profiles.value)
        cache.addAll(sequenceOf(7L, 0L, user.mid))
        assertEquals(setOf(user.mid, 7L), cache.profiles.value?.keys)
        assertEquals(user.name, cache.profiles.value?.get(user.mid)?.name)
        cache.save(user.copy(name = "更新资料"))
        assertEquals("更新资料", cache.profiles.value?.get(user.mid)?.name)
        cache.remove(user.mid)
        cache.save(user)
        cache.load { error("写入后不应重新读取") }
        assertEquals(setOf(7L), cache.profiles.value?.keys)
    }
}
