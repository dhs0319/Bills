package com.dhs0319.bills.infra.player

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

@UnstableApi
internal class FallbackDataSource(
    private val upstream: DataSource,
    private val groups: Map<String, PlaybackUrls>,
    private val metrics: PlaybackMetricsRecorder? = null
) : DataSource {
    private var currentGroup: PlaybackUrls? = null
    private var currentUrl: String? = null
    private var requestedUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val group = groups[dataSpec.uri.toString()]
        currentGroup = group
        requestedUri = dataSpec.uri
        var failure: IOException? = null
        for (url in group?.candidates() ?: listOf(dataSpec.uri.toString())) {
            currentUrl = url
            if (failure != null) metrics?.onCdnFallback()
            metrics?.onNetworkRequest()
            try {
                val length = upstream.open(dataSpec.buildUpon().setUri(url).build())
                if (group?.onSuccess(url) == true && failure == null) metrics?.onCdnFallback()
                return length
            } catch (error: IOException) {
                try { upstream.close() } catch (closeError: IOException) { error.addSuppressed(closeError) }
                if (!error.isRecoverablePlaybackFailure() || group == null || Thread.currentThread().isInterrupted) throw error
                group.onFailure(url)
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
        }
        throw checkNotNull(failure)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = try {
        upstream.read(buffer, offset, length).also { metrics?.onNetworkBytes(it) }
    } catch (error: IOException) {
        // Media3 resumes the failed load at its current byte offset, using the next URL on open.
        if (error.isRecoverablePlaybackFailure()) currentUrl?.let { currentGroup?.onFailure(it) }
        throw error
    }

    // Keep the logical resource identity stable when CacheDataSource stores redirect metadata.
    override fun getUri(): Uri? = requestedUri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
    override fun close() { currentGroup = null; currentUrl = null; requestedUri = null; upstream.close() }
}

@UnstableApi
internal fun IOException.isRecoverablePlaybackFailure(): Boolean {
    var error: Throwable? = this
    while (error != null) {
        if (error is ParserException ||
            (error is DataSourceException && error.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)) return false
        if (error is HttpDataSource.InvalidResponseCodeException) {
            return PlaybackHttpException(error.responseCode).canFallback()
        }
        error = error.cause
    }
    return canFallback()
}
