package com.dhs0319.bills.core.playback

import android.os.SystemClock
import com.dhs0319.bills.core.common.network.RequestCache
import com.dhs0319.bills.core.model.SegmentCategory
import com.dhs0319.bills.core.model.SponsorBlockServer
import com.dhs0319.bills.infra.network.executeCancellable
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.longOrNull
import okhttp3.EventListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

private const val MAX_STATUS_BYTES = 64 * 1024L
private const val MAX_SEGMENT_BYTES = 1024 * 1024L

private data class SegmentQuery(val server: SponsorBlockServer, val bvid: String, val cid: Long)

data class SponsorSegment(val category: SegmentCategory, val startMs: Long, val endMs: Long)

@Singleton
class SponsorBlockRepository internal constructor(client: OkHttpClient, now: () -> Long) {
    @Inject constructor(client: OkHttpClient) : this(client, SystemClock::elapsedRealtime)

    private val segmentCache = RequestCache<SegmentQuery, List<SponsorSegment>>(
        capacity = 16, ttlMs = TimeUnit.MINUTES.toMillis(5), now = now
    )

    // 社区服务不可用时保持正常播放，不触发主站的全局网络错误提示。
    private val http by lazy {
        client.newBuilder().eventListener(EventListener.NONE).callTimeout(6, TimeUnit.SECONDS).build()
    }

    internal suspend fun fetchServerList(url: String): String? = optionalRequest {
        val request = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
        http.newCall(request).executeCancellable { it.readBody(MAX_CATALOG_BYTES) }
    }

    suspend fun checkConnection(server: SponsorBlockServer): Long? = optionalRequest {
        val request = Request.Builder().url("https://${server.host}/api/status").build()
        val call = http.newCall(request)
        val start = TimeSource.Monotonic.markNow()
        call.executeCancellable { response ->
            val body = response.readBody(MAX_STATUS_BYTES) ?: return@executeCancellable null
            val status = Json.parseToJsonElement(body) as? JsonObject
            if (status?.containsKey("uptime") == true) start.elapsedNow().inWholeMilliseconds else null
        }
    }

    internal suspend fun segments(server: SponsorBlockServer, bvid: String, cid: Long): List<SponsorSegment> =
        segmentCache.getOrLoad(SegmentQuery(server, bvid, cid)) {
            fetchSegments(server, bvid, cid)
        }.orEmpty()

    private suspend fun fetchSegments(server: SponsorBlockServer, bvid: String, cid: Long) = optionalRequest {
        val url = "https://${server.host}/api/skipSegments".toHttpUrl().newBuilder()
            .addQueryParameter("videoID", bvid)
            .addQueryParameter("cid", cid.toString())
            .addQueryParameter("actionType", "skip")
            .addQueryParameter("actionType", "poi")
            .addQueryParameter("actionType", "full")
            .build()
        http.newCall(Request.Builder().url(url).build()).executeCancellable { response ->
            response.readBody(MAX_SEGMENT_BYTES)?.let { parseSponsorSegments(it, cid) }
        }
    }

    // 同时限制解压后的实际读取量，兼容未声明长度的分块响应。
    private fun Response.readBody(limit: Long): String? {
        if (!isSuccessful) return null
        val content = body ?: return null
        if (content.contentLength() > limit || content.source().request(limit + 1)) return null
        return content.string()
    }

    private suspend fun <T> optionalRequest(request: suspend () -> T): T? = try {
        request()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun parseSponsorSegments(body: String, cid: Long): List<SponsorSegment> {
    // 非数组响应交给 optionalRequest 按失败处理，只有有效结果才能进入缓存。
    val data = Json.parseToJsonElement(body).jsonArray
    return data.mapNotNull { entry ->
        val obj = entry as? JsonObject ?: return@mapNotNull null
        if ((obj["cid"] as? JsonPrimitive)?.longOrNull != cid) return@mapNotNull null
        if (((obj["votes"] as? JsonPrimitive)?.longOrNull ?: 0L) < 0L) return@mapNotNull null
        val key = (obj["category"] as? JsonPrimitive)?.content
        val category = SegmentCategory.entries.find { it.key == key } ?: return@mapNotNull null
        val times = obj["segment"] as? JsonArray ?: return@mapNotNull null
        fun time(index: Int) = (times.getOrNull(index) as? JsonPrimitive)?.doubleOrNull
            ?.takeIf { it.isFinite() && it >= 0 }?.let { (it * 1000).roundToLong() }
        val start = time(0) ?: return@mapNotNull null
        when ((obj["actionType"] as? JsonPrimitive)?.content) {
            "skip" -> {
                val end = time(1)?.takeIf { it > start } ?: return@mapNotNull null
                SponsorSegment(category, start, end)
            }
            "poi" -> SponsorSegment(category, start, start)
            // 整片独家标记只在起点显示，不能把整部视频跳完。
            "full" -> if (category == SegmentCategory.Exclusive) SponsorSegment(category, 0, 0) else null
            else -> null
        }
    }.distinct().sortedBy { it.startMs }
}
