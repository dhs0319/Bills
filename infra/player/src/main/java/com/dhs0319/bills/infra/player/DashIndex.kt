package com.dhs0319.bills.infra.player

import java.io.IOException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val MAX_DASH_INDEX_BYTES = 1_048_576

internal data class DashIndex(val initLength: Long, val indexStart: Long, val indexLength: Long)

internal sealed interface DashIndexScan {
    data class Complete(val index: DashIndex) : DashIndexScan
    data class NeedMore(val length: Int) : DashIndexScan
}

/** Reads top-level boxes without interpreting or copying their payloads. */
internal fun scanDashIndex(data: ByteArray, contentLength: Long? = null): DashIndexScan {
    var position = 0
    var moovEnd = -1L
    var indexStart = -1L
    var indexLength = -1L
    fun need(length: Long): DashIndexScan.NeedMore {
        if (length > MAX_DASH_INDEX_BYTES) throw IOException("DASH 索引超过大小上限")
        return DashIndexScan.NeedMore(length.toInt())
    }
    fun uint32(offset: Int): Long = (0..3).fold(0L) { value, index ->
        (value shl 8) or (data[offset + index].toLong() and 0xff)
    }
    while (true) {
        if (position + 8 > data.size) return need(position.toLong() + 8)
        val size32 = uint32(position)
        val headerLength = if (size32 == 1L) 16 else 8
        if (position + headerLength > data.size) return need(position.toLong() + headerLength)
        val size = when (size32) {
            0L -> contentLength?.minus(position) ?: throw IOException("无法确定 MP4 盒子长度")
            1L -> {
                // A prefix is bounded to 1 MiB; reject large unsigned values before addition.
                if (uint32(position + 8) != 0L) throw IOException("MP4 盒子过大")
                uint32(position + 12)
            }
            else -> size32
        }
        if (size < headerLength) throw IOException("MP4 盒子长度无效")
        val end = position.toLong() + size
        if (contentLength != null && end > contentLength) throw IOException("MP4 盒子超出文件长度")
        val type = uint32(position + 4)
        if (end > data.size) return need(end)
        when (type) {
            0x6d6f6f76L -> moovEnd = end // moov
            0x73696478L -> { indexStart = position.toLong(); indexLength = size } // sidx
        }
        if (moovEnd > 0 && indexStart >= 0) {
            return DashIndexScan.Complete(DashIndex(moovEnd, indexStart, indexLength))
        }
        position = end.toInt()
    }
}

internal data class DashIndexData(val index: DashIndex, val prefix: ByteArray)

/** Bounded LRU. A canceled producer releases its key; waiting callers can retry themselves. */
internal class DashIndexCache(
    private val nowMs: () -> Long,
    private val maxBytes: Int = 2 * MAX_DASH_INDEX_BYTES,
    private val maxEntries: Int = 32,
    private val ttlMs: Long = 5 * 60_000L
) {
    private data class Entry(val value: DashIndexData, val createdAtMs: Long)
    private class Pending(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val entries = LinkedHashMap<Any, Entry>(16, 0.75f, true)
    private val pending = mutableMapOf<Any, Pending>()
    private var bytes = 0

    suspend fun getOrLoad(key: Any, onHit: (() -> Unit)? = null, load: suspend () -> DashIndexData): DashIndexData {
        val gate = synchronized(this) { pending.getOrPut(key) { Pending() }.also { it.users++ } }
        try {
            return gate.mutex.withLock {
                val cached = synchronized(this) {
                    val entry = entries[key]
                    if (entry != null && nowMs() - entry.createdAtMs < ttlMs) entry.value
                    else { entries.remove(key)?.let { bytes -= it.value.prefix.size }; null }
                }
                if (cached != null) { onHit?.invoke(); return@withLock cached }
                val result = load()
                synchronized(this) {
                    if (result.prefix.size <= maxBytes) {
                        entries.remove(key)?.let { bytes -= it.value.prefix.size }
                        entries[key] = Entry(result, nowMs())
                        bytes += result.prefix.size
                        val iterator = entries.entries.iterator()
                        while (bytes > maxBytes || entries.size > maxEntries) {
                            bytes -= iterator.next().value.value.prefix.size
                            iterator.remove()
                        }
                    }
                }
                result
            }
        } finally {
            synchronized(this) { if (--gate.users == 0) pending.remove(key) }
        }
    }
}
