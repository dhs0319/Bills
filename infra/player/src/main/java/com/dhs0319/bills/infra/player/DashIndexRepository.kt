package com.dhs0319.bills.infra.player

import com.dhs0319.bills.infra.network.executeCancellable
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request

internal class PlaybackHttpException(val statusCode: Int) : IOException("媒体请求失败: HTTP $statusCode")

internal class DashIndexRepository(
    private val client: OkHttpClient,
    private val cache: DashIndexCache
) {
    private data class CacheKey(val url: String, val requestSpec: PlaybackRequestSpec)
    private data class Prefix(val bytes: ByteArray, val contentLength: Long?)

    suspend fun read(
        urls: PlaybackUrls,
        requestSpec: PlaybackRequestSpec,
        metrics: PlaybackMetricsRecorder? = null
    ): DashIndexData {
        var failure: IOException? = null
        for (url in urls.candidates()) {
            currentCoroutineContext().ensureActive()
            if (failure != null) metrics?.onCdnFallback()
            try {
                val result = cache.getOrLoad(CacheKey(url, requestSpec), metrics?.let { it::onIndexCacheHit }) {
                    fetch(url, requestSpec, metrics)
                }
                urls.onSuccess(url)
                return result
            } catch (t: IOException) {
                currentCoroutineContext().ensureActive()
                if (!t.canFallback()) throw t
                urls.onFailure(url)
                if (failure == null) failure = t else failure.addSuppressed(t)
            }
        }
        throw failure ?: IOException("没有可用的 DASH 索引地址")
    }

    private suspend fun fetch(url: String, requestSpec: PlaybackRequestSpec, metrics: PlaybackMetricsRecorder?): DashIndexData {
        var prefix = Prefix(ByteArray(0), null)
        var target = INITIAL_INDEX_BYTES
        while (true) {
            currentCoroutineContext().ensureActive()
            val previousSize = prefix.bytes.size
            prefix = readRange(url, requestSpec, prefix, target, metrics)
            when (val scan = scanDashIndex(prefix.bytes, prefix.contentLength)) {
                is DashIndexScan.Complete -> return DashIndexData(scan.index, prefix.bytes)
                is DashIndexScan.NeedMore -> {
                    if (prefix.bytes.size <= previousSize || prefix.bytes.size >= MAX_DASH_INDEX_BYTES ||
                        prefix.contentLength?.let { prefix.bytes.size.toLong() >= it } == true) {
                        throw IOException("DASH 索引不完整")
                    }
                    val required = maxOf(target * 2, scan.length)
                    target = ((required + INITIAL_INDEX_BYTES - 1) / INITIAL_INDEX_BYTES * INITIAL_INDEX_BYTES)
                        .coerceAtMost(MAX_DASH_INDEX_BYTES)
                }
            }
        }
    }

    private suspend fun readRange(
        url: String,
        spec: PlaybackRequestSpec,
        previous: Prefix,
        target: Int,
        metrics: PlaybackMetricsRecorder?
    ): Prefix {
        val start = previous.bytes.size
        val request = Request.Builder().url(url)
            .header("User-Agent", spec.userAgent)
            .apply { spec.headers.forEach(::header) }
            .header("Range", "bytes=$start-${target - 1}")
            .header("Accept-Encoding", "identity")
            .build()
        metrics?.onNetworkRequest()
        return client.newCall(request).executeCancellable { response ->
            if (response.code != 200 && response.code != 206) throw PlaybackHttpException(response.code)
            val body = response.body ?: throw IOException("DASH 索引响应为空")
            val partial = response.code == 206
            val range = response.header("Content-Range")?.let(CONTENT_RANGE::matchEntire)
            val rangeEnd = range?.groupValues?.get(2)?.toLongOrNull()
            val totalLength = if (partial) range?.groupValues?.get(3)?.toLongOrNull()
                else body.contentLength().takeIf { it >= 0 }
            val knownLength = totalLength ?: previous.contentLength
            if (partial && (range?.groupValues?.get(1)?.toLongOrNull() != start.toLong() ||
                    rangeEnd == null || rangeEnd < start || rangeEnd >= target ||
                    (knownLength != null && rangeEnd >= knownLength))) {
                throw IOException("DASH 索引 Range 响应不匹配")
            }
            if (partial && body.contentLength().let { it >= 0 && it != rangeEnd!! - start + 1 }) {
                throw IOException("DASH 索引 Range 响应长度不匹配")
            }
            if (previous.contentLength != null && totalLength != null && previous.contentLength != totalLength) {
                throw IOException("DASH 文件长度在加载中发生变化")
            }
            val offset = if (partial) start else 0
            val data = previous.bytes.copyOf(target)
            var count = offset
            body.byteStream().use { input ->
                while (count < target) {
                    val read = input.read(data, count, target - count)
                    if (read < 0) break
                    count += read
                    metrics?.onNetworkBytes(read)
                }
            }
            val expectedEnd = if (partial) rangeEnd!! + 1 else totalLength?.coerceAtMost(target.toLong())
            if (expectedEnd != null && count.toLong() != expectedEnd) throw IOException("DASH 索引响应不完整")
            if (!partial && start > 0 && (count < start || !previous.bytes.indices.all { data[it] == previous.bytes[it] })) {
                throw IOException("DASH 文件内容在加载中发生变化")
            }
            Prefix(data.copyOf(count), totalLength ?: previous.contentLength)
        }
    }

    private companion object {
        const val INITIAL_INDEX_BYTES = 16 * 1024
        val CONTENT_RANGE = Regex("bytes (\\d+)-(\\d+)/(\\d+|\\*)", RegexOption.IGNORE_CASE)
    }
}
