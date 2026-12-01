package com.dhs0319.bills.infra.player

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.dhs0319.bills.core.common.log.Logger
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** A process-wide cache, initialized on I/O and kept across player/decoder recreation. */
@UnstableApi
private object PlaybackDiskCache {
    private val mutex = Mutex()
    private var initialized = false
    private var cache: SimpleCache? = null

    suspend fun get(context: Context): SimpleCache? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!initialized) {
                initialized = true
                try {
                    val instance = SimpleCache(
                        File(context.cacheDir, "player-media"),
                        LeastRecentlyUsedCacheEvictor(128L * 1024 * 1024),
                        StandaloneDatabaseProvider(context)
                    )
                    try { instance.checkInitialization() } catch (error: IOException) {
                        instance.release()
                        throw error
                    }
                    cache = instance
                } catch (error: IOException) {
                    Logger.w("PlaybackCache") { "播放缓存不可用，使用网络读取: ${error.message}" }
                }
            }
            cache
        }
    }
}

@UnstableApi
internal class PlaybackDataSources(
    private val context: Context,
    private val client: OkHttpClient,
    private val source: EngineSource,
    private val transferListener: TransferListener,
    val metrics: PlaybackMetricsRecorder? = null
) {
    val requestSpec = source.toPlaybackRequestSpec()
    val groups: Map<String, PlaybackUrls> = buildMap {
        fun add(url: String, backups: List<String>) {
            put(url, PlaybackUrls(url, backups, SystemClock::elapsedRealtime))
        }
        when (source) {
            is EngineSource.LiveFlv -> add(source.url, source.backupUrls)
            is EngineSource.SingleFileDash -> {
                add(source.videoUrl, source.videoBackupUrls)
                source.audioUrl?.let { add(it, source.audioBackupUrls) }
            }
            is EngineSource.Progressive -> source.segments.forEach { add(it.url, it.backupUrls) }
            is EngineSource.LocalMerged -> Unit
        }
    }

    suspend fun factory(prefixes: Map<String, ByteArray> = emptyMap()): DataSource.Factory {
        val http = OkHttpDataSource.Factory(client)
            .setUserAgent(requestSpec.userAgent)
            .setDefaultRequestProperties(requestSpec.headers)
            .setTransferListener(transferListener)
        val fallback = DataSource.Factory {
            FallbackDataSource(http.createDataSource(), groups, metrics)
        }
        val network = if (prefixes.isEmpty()) fallback
            else DataSource.Factory { PrefixDataSource(fallback.createDataSource(), prefixes) }
        val upstream = DefaultDataSource.Factory(context, network)
        val cacheable = when (source) {
            is EngineSource.SingleFileDash -> true
            is EngineSource.Progressive -> source.segments.all {
                it.url.startsWith("https://", true) || it.url.startsWith("http://", true)
            }
            else -> false
        }
        val cache = if (cacheable) PlaybackDiskCache.get(context) else null
        return if (cache == null) upstream else CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            // Signed URLs are the identity; do not merge different tokens, users or encodings.
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .apply {
                if (metrics != null) setEventListener(object : CacheDataSource.EventListener {
                    override fun onCachedBytesRead(cacheSizeBytes: Long, cachedBytesRead: Long) = metrics.onDiskCacheRead(cachedBytesRead)
                    override fun onCacheIgnored(reason: Int) = Unit
                })
            }
    }
}
