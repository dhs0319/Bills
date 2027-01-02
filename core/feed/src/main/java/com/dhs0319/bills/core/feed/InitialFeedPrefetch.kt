package com.dhs0319.bills.core.feed

import com.dhs0319.bills.core.settings.FeedRequestSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 启动预取只创建一次。页面领取和过期清理只有一方能取走请求。 */
internal class InitialFeedPrefetch(private val now: () -> Long) {
    private companion object {
        const val TTL_MS = 30_000L
    }

    private class Entry(
        val sessionKey: Any,
        val settings: FeedRequestSettings,
        val startedAt: Long,
        val result: Deferred<FeedResult?>,
        val expiry: Job
    )

    @Volatile
    var started = false
        private set
    private var pending: Entry? = null

    fun start(
        scope: CoroutineScope,
        sessionKey: Any,
        settings: FeedRequestSettings,
        load: suspend () -> FeedResult
    ) {
        val entry = synchronized(this) {
            if (started) return
            started = true
            val start = now()
            val result = scope.async(start = CoroutineStart.LAZY) {
                try {
                    load()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 启动时网络可能尚未就绪，由页面直接请求一次。
                    null
                }
            }
            val expiry = scope.launch(start = CoroutineStart.LAZY) {
                delay(TTL_MS - (now() - start))
                discard()
            }
            Entry(sessionKey, settings, start, result, expiry).also { pending = it }
        }
        entry.expiry.start()
        entry.result.start()
    }

    @Synchronized
    private fun take(): Entry? {
        started = true
        return pending.also { pending = null }
    }

    fun discard() {
        val entry = take() ?: return
        entry.expiry.cancel()
        entry.result.cancel()
    }

    suspend fun claim(sessionKey: Any, settings: FeedRequestSettings): FeedResult? {
        val entry = take() ?: return null
        entry.expiry.cancel()
        if (entry.sessionKey !== sessionKey || entry.settings != settings || now() - entry.startedAt >= TTL_MS) {
            entry.result.cancel()
            return null
        }
        return try {
            entry.result.await()
        } catch (e: CancellationException) {
            entry.result.cancel()
            throw e
        }
    }
}
