package com.dhs0319.bills.core.playback.repository

import com.bapis.bilibili.app.playerunite.v1.PlayViewUniteReply
import com.bapis.bilibili.app.playerunite.v1.PlayViewUniteReq
import com.bapis.bilibili.playershared.CodeType
import com.bapis.bilibili.playershared.DashItem
import com.bapis.bilibili.playershared.DolbyItem
import com.bapis.bilibili.playershared.DashVideo
import com.bapis.bilibili.playershared.PlayCtrl
import com.bapis.bilibili.playershared.ResponseUrl
import com.bapis.bilibili.playershared.Stream
import com.bapis.bilibili.playershared.StreamInfo
import com.bapis.bilibili.playershared.VideoVod
import com.dhs0319.bills.core.common.AuthProvider
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.settings.PlaybackApiSettings
import com.dhs0319.bills.core.playback.VideoPlayerRepository
import com.dhs0319.bills.core.model.PlaybackAudio
import com.dhs0319.bills.core.model.PlaybackControlMode
import com.dhs0319.bills.core.model.PlaybackRequest
import com.dhs0319.bills.core.model.PlaybackSource
import com.dhs0319.bills.core.model.PlaybackStream
import com.dhs0319.bills.core.model.ProgressiveSegment
import com.dhs0319.bills.core.model.QualityOption
import com.dhs0319.bills.core.model.StreamLimitInfo
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import com.dhs0319.bills.infra.grpc.GrpcClientIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VideoPlayerRepositoryImpl @Inject constructor(
    private val grpcClient: BiliGrpcClient,
    private val appSettings: AppSettings,
    private val authProvider: AuthProvider,
    private val webPlaybackResolver: VideoWebPlaybackResolver
) : VideoPlayerRepository {

    override suspend fun fetchPlaybackSource(request: PlaybackRequest): PlaybackSource {
        val settings = appSettings.playbackApiSettings.first()
        if (shouldUseWebPlayback(request, settings)) {
            return webPlaybackResolver.fetchPlaybackSource(request, settings.preferredCodec)
        }
        val reply = withContext(Dispatchers.IO) {
            val req = buildRequest(request, settings)
            grpcClient.call(
                endpoint = ENDPOINT,
                requestBytes = req.toByteArray(),
                parser = PlayViewUniteReply.parser(),
                cancelWithCaller = true,
                clientIdentity = GrpcClientIdentity.AndroidPhone
            )
        }
        return withContext(Dispatchers.Default) { mapReply(request, reply) }
    }

    private fun shouldUseWebPlayback(request: PlaybackRequest, settings: PlaybackApiSettings): Boolean {
        return authProvider.accessToken.isBlank() &&
            settings.enableWebPlayback &&
            request.ids.aid > 0L &&
            request.ids.cid > 0L
    }

    private fun buildRequest(request: PlaybackRequest, settings: PlaybackApiSettings): PlayViewUniteReq {
        val playable = request.playable
        val ids = playable.ids
        val fnval = if (settings.enableHdrAnd8k) 4048 else 272

        val codecType = when (settings.preferredCodec) {
            2 -> CodeType.CODE265
            3 -> CodeType.CODEAV1
            else -> CodeType.CODE264
        }

        val vod = VideoVod.newBuilder()
            .setAid(ids.aid)
            .setCid(ids.cid)
            .setQn(80)
            .setFnval(fnval)
            .setFnver(0)
            .setDownload(0)
            .setPreferCodecType(codecType)
            .setIsNeedTrial(settings.needTrial)
            .setForceHost(settings.forceHost)
            .build()

        val playCtrl = when (request.controlMode) {
            PlaybackControlMode.Simple -> PlayCtrl.PLAY_CTRL_SIMPLE
            PlaybackControlMode.Default -> PlayCtrl.PLAY_CTRL_DEFAULT
        }

        val builder = PlayViewUniteReq.newBuilder()
            .setVod(vod)
            .setSpmid(VideoTargetTool.SPMID)
            .setFromSpmid(playable.src.fromSpmid)
            .setFromScene(playable.fromScene)
            .setPlayCtrl(playCtrl)
            .putAllExtraContent(
                playable.getResolveExtraContent() + mapOf(
                    "short_edge" to SHORT_EDGE,
                    "long_edge" to LONG_EDGE
                )
            )

        ids.epId.takeIf { it > 0L }?.let { builder.putExtraContent("ep_id", it.toString()) }
        ids.seasonId.takeIf { it > 0L }?.let { builder.putExtraContent("season_id", it.toString()) }

        playable.adExtra
            ?.takeIf(String::isNotBlank)
            ?.let(builder::setAdExtra)

        ids.bvid
            ?.takeIf(String::isNotBlank)
            ?.let(builder::setBvid)

        return builder.build()
    }

    private fun mapReply(request: PlaybackRequest, reply: PlayViewUniteReply): PlaybackSource {
        val vodInfo = reply.vodInfo
        val biz = request.playable.biz.biz
        val audios = buildList {
            addAll(vodInfo.dashAudioList.mapNotNull(::mapAudio))
            if (vodInfo.hasDolby() && vodInfo.dolby.type != DolbyItem.Type.NONE) {
                addAll(vodInfo.dolby.audioList.mapNotNull(::mapAudio))
            }
            if (vodInfo.hasLossLessItem() && vodInfo.lossLessItem.isLosslessAudio &&
                vodInfo.lossLessItem.hasAudio()
            ) {
                mapAudio(vodInfo.lossLessItem.audio)?.let { add(it) }
            }
        }
        val streams = vodInfo.streamListList.mapNotNull { mapStream(it, audios) }
        val options = vodInfo.qnPanel.qnItemsList.mapNotNull { item ->
            when {
                item.hasStreamInfo() -> mapQuality(item.streamInfo)
                item.hasQnGroup() -> item.qnGroup.streamInfosList.firstOrNull()?.let(::mapQuality)
                else -> null
            }
        }.ifEmpty {
            vodInfo.streamListList.map { mapQuality(it.streamInfo) }
        }

        // 打印完整响应体用于调试
        Logger.d(TAG) { "Response biz=$biz videos=${streams.size} audios=${audios.size} supplement=${reply.supplement.typeUrl}" }
        streams.forEach { stream ->
            Logger.d(TAG) { "Stream - Q: ${stream.quality}, Format: ${stream.format}, Desc: ${stream.description}, W: ${stream.width}, H: ${stream.height}" }
        }
        audios.forEach { audio ->
            Logger.d(TAG) { "Audio - ID: ${audio.id}, Bandwidth: ${audio.bandwidth}, MimeType: ${audio.mimeType}" }
        }

        return PlaybackSource(
            biz = biz,
            durationMs = if (reply.hasPlayArc() && reply.playArc.durationMs > 0) {
                reply.playArc.durationMs
            } else {
                vodInfo.timelength
            },
            streams = streams,
            audios = audios,
            qualityOptions = options.distinctBy(QualityOption::quality),
            resumePositionMs = if (reply.hasHistory() && reply.history.hasCurrentVideo()) {
                reply.history.currentVideo.progress
            } else {
                request.seekToMs
            },
            isPreview = reply.hasPlayArc() && reply.playArc.isPreview,
            supportProject = vodInfo.supportProject,
            supplementType = reply.supplement.typeUrl.takeIf { reply.hasSupplement() && it.isNotBlank() }
        )
    }

    private fun mapStream(stream: Stream, audios: List<PlaybackAudio>): PlaybackStream? {
        val info = stream.streamInfo
        return when {
            stream.hasDashVideo() -> mapDashStream(info, stream.dashVideo, audios)
            stream.hasSegmentVideo() -> mapProgressiveStream(
                info,
                stream.segmentVideo.segmentList.mapNotNull(::mapResponseUrl)
            )
            stream.hasMultiDashVideo() -> stream.multiDashVideo.dashVideosList.firstOrNull()?.let {
                mapDashStream(info, it, audios)
            }
            else -> null
        }
    }

    private fun mapDashStream(
        info: StreamInfo,
        dash: DashVideo,
        audios: List<PlaybackAudio>
    ): PlaybackStream? {
        if (dash.baseUrl.isBlank()) return null
        return PlaybackStream.Dash(
            quality = info.quality,
            format = info.format,
            description = info.description.ifBlank { info.displayDesc },
            width = dash.width,
            height = dash.height,
            mimeType = "video/mp4",
            needVip = info.needVip,
            needLogin = info.needLogin,
            supportDrm = info.supportDrm,
            videoUrl = dash.baseUrl,
            videoBackupUrls = dash.backupUrlList,
            audioId = dash.audioId.takeIf { it > 0 && audios.any { audio -> audio.id == it } },
            bandwidth = dash.bandwidth,
            codecId = dash.codecid,
            frameRate = dash.frameRate.takeIf(String::isNotBlank)
        )
    }

    private fun mapProgressiveStream(
        info: StreamInfo,
        segments: List<ProgressiveSegment>
    ): PlaybackStream? {
        if (segments.isEmpty()) return null
        return PlaybackStream.Progressive(
            quality = info.quality,
            format = info.format,
            description = info.description.ifBlank { info.displayDesc },
            width = null,
            height = null,
            mimeType = "video/mp4",
            needVip = info.needVip,
            needLogin = info.needLogin,
            supportDrm = info.supportDrm,
            segments = segments
        )
    }

    private fun mapAudio(item: DashItem): PlaybackAudio? {
        if (item.id <= 0) return null
        val url = item.baseUrl.takeIf(String::isNotBlank)
            ?: item.backupUrlList.firstOrNull(String::isNotBlank)
            ?: return null
        return PlaybackAudio(
            id = item.id,
            url = url,
            backupUrls = item.backupUrlList.filter { it.isNotBlank() && it != url },
            bandwidth = item.bandwidth,
            codecId = item.codecid,
            mimeType = "audio/mp4"
        )
    }

    private fun mapResponseUrl(item: ResponseUrl): ProgressiveSegment? {
        val url = item.url.takeIf(String::isNotBlank) ?: return null
        return ProgressiveSegment(
            url = url,
            durationMs = item.length.takeIf { it > 0 },
            backupUrls = item.backupUrlList.filter { it.isNotBlank() && it != url }.distinct()
        )
    }

    private fun mapQuality(info: StreamInfo): QualityOption {
        return QualityOption(
            quality = info.quality,
            format = info.format,
            description = info.description.ifBlank { info.displayDesc },
            displayDescription = info.displayDesc,
            needVip = info.needVip,
            needLogin = info.needLogin,
            vipFree = info.vipFree,
            supportDrm = info.supportDrm,
            limit = if (info.hasLimit()) {
                StreamLimitInfo(
                    title = info.limit.title,
                    message = info.limit.msg,
                    uri = info.limit.uri
                )
            } else {
                null
            }
        )
    }

    private companion object {
        const val TAG = "PlayViewUnite"
        const val ENDPOINT = "bilibili.app.playerunite.v1.Player/PlayViewUnite"
        const val SHORT_EDGE = "1080"
        const val LONG_EDGE = "1920"
    }
}
