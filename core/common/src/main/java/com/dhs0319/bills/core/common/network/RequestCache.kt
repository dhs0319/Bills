package com.dhs0319.bills.core.common.network

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 按访问顺序淘汰，合并同键并发请求。加载失败或返回 null 时不写入缓存。 */
class RequestCache<K, V : Any>(
    capacity: Int,
    private val ttlMs: Long,
    private val now: () -> Long = SystemClock::elapsedRealtime
) {
    private class Cached<V>(val time: Long, val value: V)
    private val entries = object : LinkedHashMap<K, Cached<V>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Cached<V>>) = size > capacity
    }

    private val pending = mutableMapOf<K, CompletableDeferred<V?>>()

    suspend fun getOrLoad(key: K, load: suspend () -> V?): V? {
        while (true) {
            var leader = false
            val request = synchronized(entries) {
                entries[key]?.let {
                    if (now() - it.time < ttlMs) return it.value
                    entries.remove(key)
                }
                pending.getOrPut(key) {
                    leader = true
                    CompletableDeferred()
                }
            }
            if (!leader) {
                try {
                    return request.await()
                } catch (e: CancellationException) {
                    // 发起者取消时，仍在等待的调用方可以接手重试。
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            try {
                val value = load()
                synchronized(entries) {
                    if (value != null) entries[key] = Cached(now(), value)
                    pending.remove(key)
                }
                request.complete(value)
                return value
            } catch (t: Throwable) {
                synchronized(entries) { pending.remove(key) }
                request.completeExceptionally(t)
                throw t
            }
        }
    }
}
