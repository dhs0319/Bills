package com.dhs0319.bills.infra.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/** Only a complete, explicitly bounded range can be satisfied by an index prefix. */
@UnstableApi
internal class PrefixDataSource(
    private val upstream: DataSource,
    private val prefixes: Map<String, ByteArray>
) : DataSource {
    private var prefix: ByteArray? = null
    private var currentUri: Uri? = null
    private var position = 0
    private var remaining = 0

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val data = prefixes[dataSpec.uri.toString()]
        if (data != null && dataSpec.length != C.LENGTH_UNSET.toLong() && dataSpec.position >= 0 &&
            dataSpec.position <= data.size && dataSpec.length <= data.size - dataSpec.position) {
            prefix = data
            currentUri = dataSpec.uri
            position = dataSpec.position.toInt()
            remaining = dataSpec.length.toInt()
            return dataSpec.length
        }
        return upstream.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val data = prefix ?: return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (remaining == 0) return C.RESULT_END_OF_INPUT
        val count = minOf(length, remaining)
        data.copyInto(buffer, offset, position, position + count)
        position += count
        remaining -= count
        return count
    }

    override fun getUri(): Uri? = if (prefix != null) currentUri else upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = if (prefix != null) emptyMap() else upstream.responseHeaders
    override fun close() {
        if (prefix == null) upstream.close()
        prefix = null
        currentUri = null
        position = 0
        remaining = 0
    }
}
