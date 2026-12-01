package com.dhs0319.bills.infra.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.DefaultDashChunkSource
import androidx.media3.exoplayer.dash.manifest.AdaptationSet
import androidx.media3.exoplayer.dash.manifest.BaseUrl
import androidx.media3.exoplayer.dash.manifest.DashManifest
import androidx.media3.exoplayer.dash.manifest.Period
import androidx.media3.exoplayer.dash.manifest.Representation
import androidx.media3.exoplayer.dash.manifest.RangedUri
import androidx.media3.exoplayer.dash.manifest.SegmentBase
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

@Suppress("UnsafeOptInUsageError")
@UnstableApi
internal class SingleFileDashMediaSourceFactory(private val indexRepository: DashIndexRepository) {

    suspend fun create(
        source: EngineSource.SingleFileDash,
        metadata: MediaMetadata,
        dataSources: PlaybackDataSources
    ): DashMediaSource {
        val manifestDurationMs = source.durationMs?.takeIf { it > 0 }
            ?: error("single-file dash 时长无效")
        val streams = coroutineScope {
            buildList {
                add(async { buildStream(source.videoUrl, source.videoSampleMimeType, false, dataSources) })
                source.audioUrl?.let { url ->
                    add(async { buildStream(url, source.audioSampleMimeType, true, dataSources) })
                }
            }.awaitAll()
        }
        val dataSourceFactory = dataSources.factory(streams.associate { it.url to it.index.prefix })
        val adaptationSets = streams.mapIndexed { index, stream ->
            AdaptationSet(
                index.toLong(),
                if (stream.isAudio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_VIDEO,
                listOf(stream.representation),
                emptyList(),
                emptyList(),
                emptyList()
            )
        }
        val manifest = DashManifest(
            C.TIME_UNSET, manifestDurationMs, 0, false,
            C.TIME_UNSET, C.TIME_UNSET, C.TIME_UNSET, C.TIME_UNSET,
            null, null, null, null,
            listOf(Period(null, 0, adaptationSets))
        )
        return DashMediaSource.Factory(
            DefaultDashChunkSource.Factory(dataSourceFactory, DASH_MAX_SEGMENTS_PER_LOAD),
            dataSourceFactory
        ).createMediaSource(
            manifest,
            MediaItem.Builder().setUri(source.videoUrl).setMediaMetadata(metadata).build()
        )
    }

    private suspend fun buildStream(
        url: String,
        mimeType: String?,
        isAudio: Boolean,
        dataSources: PlaybackDataSources
    ): DashStream {
        val result = indexRepository.read(dataSources.groups.getValue(url), dataSources.requestSpec, dataSources.metrics)
        val index = result.index
        val format = Format.Builder()
            .setContainerMimeType(if (isAudio) MimeTypes.AUDIO_MP4 else MimeTypes.VIDEO_MP4)
            .setSampleMimeType(mimeType)
            .build()
        return DashStream(
            url, isAudio, result,
            Representation.SingleSegmentRepresentation(
                0L, format, listOf(BaseUrl(url)),
                SegmentBase.SingleSegmentBase(
                    RangedUri(null, 0, index.initLength), 1, 0, index.indexStart, index.indexLength
                ),
                null, emptyList(), emptyList(), null, C.LENGTH_UNSET.toLong()
            )
        )
    }

    private data class DashStream(
        val url: String,
        val isAudio: Boolean,
        val index: DashIndexData,
        val representation: Representation.SingleSegmentRepresentation
    )

    private companion object {
        const val DASH_MAX_SEGMENTS_PER_LOAD = 4
    }
}
