package com.dhs0319.bills.core.feed

import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.model.FeedDislikeContext
import com.dhs0319.bills.core.model.ThreePointReason
import com.dhs0319.bills.core.model.ThreePointReasonKind
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.appProfile
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FeedDislikeRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authStore: AuthStore,
    private val pageActionTracker: PageActionTracker
) {

    // 撤回时沿用原卡片的上报参数，无需附带原因。
    suspend fun updateDislike(context: FeedDislikeContext, reason: ThreePointReason?): String {
        val ts = System.currentTimeMillis() / 1000
        val account = authStore.session
        val params = restParamBuilder.app(account.appProfile, ts, account.accessToken) + buildMap {
            putBaseContext(context)
            put("action_id", pageActionTracker.currentActionId())
            if (reason != null) {
                putReason(reason)
                reason.extra?.takeIf(String::isNotBlank)?.let { put("extra", it) }
            }
        }
        val endpoint = if (reason == null) FEED_DISLIKE_CANCEL_ENDPOINT else FEED_DISLIKE_ENDPOINT
        restClient.getSigned(
            url = BiliConstants.BASE_URL_APP + endpoint,
            params = params,
            profile = account.appProfile,
            cancelWithCaller = true
        )
        return reason?.toast?.ifBlank { "已提交" } ?: "已撤销"
    }

    private fun MutableMap<String, String>.putBaseContext(context: FeedDislikeContext) {
        put("id", context.id)
        put("goto", context.goto)
        put("is_light_panel", "false")
        put("from_spmid", VideoTargetTool.FROM_SPMID_FEED)
        put("spmid", VideoTargetTool.FROM_SPMID_FEED)
        context.trackId?.takeIf(String::isNotBlank)?.let { put("track_id", it) }
        context.reportData?.takeIf(String::isNotBlank)?.let { put("report_data", it) }
        context.mid?.takeIf { it > 0L }?.let { put("mid", it.toString()) }
        context.rid?.takeIf { it > 0L }?.let { put("rid", it.toString()) }
        context.tagId?.takeIf { it > 0L }?.let { put("tag_id", it.toString()) }
    }

    private fun MutableMap<String, String>.putReason(reason: ThreePointReason) {
        when (reason.kind) {
            ThreePointReasonKind.DISLIKE -> put("reason_id", reason.id.toString())
            ThreePointReasonKind.FEEDBACK -> put("feedback_id", reason.id.toString())
        }
    }

    private companion object {
        const val FEED_DISLIKE_ENDPOINT = "/x/feed/dislike"
        const val FEED_DISLIKE_CANCEL_ENDPOINT = "/x/feed/dislike/cancel"
    }
}
