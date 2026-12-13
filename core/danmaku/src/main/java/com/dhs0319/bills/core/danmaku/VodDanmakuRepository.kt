package com.dhs0319.bills.core.danmaku

import com.bapis.bilibili.community.service.dm.v1.DmSegMobileReply
import com.bapis.bilibili.community.service.dm.v1.DmSegMobileReq
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.settings.AppSettings
import com.dhs0319.bills.core.model.VodDanmakuRequest
import com.dhs0319.bills.core.model.VodDanmakuSegment
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
class VodDanmakuRepository @Inject constructor(
    private val grpcClient: BiliGrpcClient,
    private val playerSettings: AppSettings
) {

    suspend fun fetchSegment(request: VodDanmakuRequest): VodDanmakuSegment {
        val reply = withContext(Dispatchers.IO) {
            grpcClient.call(
                endpoint = ENDPOINT,
                requestBytes = buildRequest(request).toByteArray(),
                parser = DmSegMobileReply.parser(),
                cancelWithCaller = true
            )
        }
        val weightFilterLevel = playerSettings.state.first().danmaku.weightFilterLevel
        return withContext(Dispatchers.Default) {
            mapReply(request, reply, weightFilterLevel)
        }
    }

    private fun buildRequest(request: VodDanmakuRequest): DmSegMobileReq {
        return DmSegMobileReq.newBuilder()
            .setPid(request.ids.aid)
            .setOid(request.ids.cid)
            .setType(TYPE_VIDEO)
            .setSegmentIndex(request.segmentIndex)
            .setTeenagersMode(0)
            .setPs(request.positionMs.coerceAtLeast(0L))
            .setPe(0L)
            .setPullMode(PULL_MODE)
            .setFromScene(FROM_SCENE)
            .setSpmid(SPMID)
            .setContextExt("""{"duration":${request.durationMs.coerceAtLeast(0L)}}""")
            .build()
    }

    private fun mapReply(
        request: VodDanmakuRequest,
        reply: DmSegMobileReply,
        weightFilterLevel: Int
    ): VodDanmakuSegment {
        val elems = reply.elemsList.asSequence()
            .filter { elem -> elem.weight >= weightFilterLevel }
            .map { it.toDanmakuItem() }
            .toList()

        Logger.d(TAG) {
            "Loaded danmaku segment aid=${request.ids.aid}, cid=${request.ids.cid}, segment=${request.segmentIndex}, elems=${elems.size}"
        }

        return VodDanmakuSegment(
            request = request,
            items = elems,
            state = reply.state,
            segmentRules = reply.segmentRulesList,
            colorfulSources = reply.colorfulSrcList.associate { colorful ->
                colorful.typeValue to colorful.src
            },
            contextSrc = reply.contextSrc
        )
    }

    private companion object {
        const val TAG = "VodDanmakuRepo"
        const val ENDPOINT = "bilibili.community.service.dm.v1.DM/DmSegMobile"
        const val TYPE_VIDEO = 1
        const val PULL_MODE = 1
        const val FROM_SCENE = 11
        const val SPMID = "united.player-video-detail.0.0"
    }
}
