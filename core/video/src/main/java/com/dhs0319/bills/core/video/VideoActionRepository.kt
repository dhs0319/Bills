package com.dhs0319.bills.core.video

import com.bapis.bilibili.relation.interfaces.Act
import com.bapis.bilibili.relation.interfaces.FollowingReq
import com.bapis.bilibili.relation.interfaces.ModifyRelationReply
import com.dhs0319.bills.core.auth.AccountRelationChanges
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.infra.crypto.BiliSessionId
import com.dhs0319.bills.infra.grpc.BiliGrpcClient
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.appProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

data class VideoFavoriteFolder(
    val id: Long,
    val title: String,
    val mediaCount: Int,
    val selected: Boolean
)

internal fun mapVideoFavoriteFolders(list: JSONArray?): List<VideoFavoriteFolder> {
    if (list == null || list.length() == 0) return emptyList()
    val ids = HashSet<Long>(list.length())
    return buildList(list.length()) {
        for (index in 0 until list.length()) {
            val item = list.optJSONObject(index) ?: continue
            val id = item.optLong("id")
            val title = item.optString("title")
            if (id <= 0L || title.isBlank() || item.isNull("title") || !ids.add(id)) continue
            add(
                VideoFavoriteFolder(
                    id = id,
                    title = title,
                    mediaCount = item.optInt("media_count"),
                    selected = item.optInt("fav_state") > 0
                )
            )
        }
    }
}

@Singleton
class VideoActionRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authStore: AuthStore,
    private val grpcClient: BiliGrpcClient,
    private val relationChanges: AccountRelationChanges
) {
    private val versions = VideoDetailVersions()

    fun playbackDetailVersion(aid: Long): PlaybackDetailVersion =
        versions.current(aid, currentMid(), relationChanges.revision)

    fun isLoggedIn(): Boolean = authStore.accessToken.isNotBlank()

    fun currentMid(): Long = authStore.mid

    suspend fun setFollowing(fid: Long, following: Boolean) {
        check(fid > 0L) { "用户信息无效" }
        check(authStore.accessToken.isNotBlank()) { "请先登录" }
        val req = FollowingReq.newBuilder()
            .setFid(fid)
            .setAct(if (following) Act.ACT_ADD_FOLLOWING else Act.ACT_DEL_FOLLOWING)
            .setSource(FOLLOW_SOURCE)
            .setSpmid(VideoTargetTool.SPMID)
            .setExtendContent("{\"entity\":\"user\",\"entity_id\":\"$fid\"}")
            .setActionId(BiliSessionId.polarisAction())
            .build()
        grpcClient.call(
            endpoint = MODIFY_RELATION_ENDPOINT,
            requestBytes = req.toByteArray(),
            parser = ModifyRelationReply.parser()
        )
        relationChanges.markChanged()
    }

    suspend fun setLiked(aid: Long, liked: Boolean): String? {
        val account = requireAidAndToken(aid)
        val json = restClient.postSigned(
            url = "${BiliConstants.BASE_URL_APP}$LIKE_ENDPOINT",
            params = appParams(account) + mapOf(
                "aid" to aid.toString(),
                "like" to if (liked) "0" else "1"
            ),
            profile = account.appProfile
        )
        versions.invalidate(aid)
        return json.optJSONObject("data")
            ?.optString("toast")
            ?.takeIf(String::isNotBlank)
    }

    suspend fun setDisliked(aid: Long, disliked: Boolean): String? {
        val account = requireAidAndToken(aid)
        val json = restClient.postSigned(
            url = "${BiliConstants.BASE_URL_APP}$DISLIKE_ENDPOINT",
            params = appParams(account) + mapOf(
                "aid" to aid.toString(),
                "dislike" to if (disliked) "0" else "1"
            ),
            profile = account.appProfile
        )
        versions.invalidate(aid)
        return json.optJSONObject("data")
            ?.optString("toast")
            ?.takeIf(String::isNotBlank)
    }

    suspend fun addCoins(aid: Long, amount: Int) {
        val account = requireAidAndToken(aid)
        require(amount in 1..2) { "投币数量无效" }
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_APP}$COIN_ENDPOINT",
            params = appParams(account) + mapOf(
                "aid" to aid.toString(),
                "multiply" to amount.toString(),
                "select_like" to "0"
            ),
            profile = account.appProfile
        )
        versions.invalidate(aid)
    }

    suspend fun fetchFavoriteFolders(aid: Long): List<VideoFavoriteFolder> {
        val account = requireAidAndToken(aid)
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$FAVORITE_FOLDERS_ENDPOINT",
            params = appParams(account) + mapOf(
                "up_mid" to account.mid.toString(),
                "type" to VIDEO_RESOURCE_TYPE,
                "rid" to aid.toString()
            ),
            profile = account.appProfile,
            cancelWithCaller = true
        )
        return withContext(Dispatchers.Default) {
            mapVideoFavoriteFolders(json.optJSONObject("data")?.optJSONArray("list"))
        }
    }

    suspend fun updateFavorites(
        aid: Long,
        addFolderIds: Set<Long>,
        removeFolderIds: Set<Long>
    ) {
        val account = requireAidAndToken(aid)
        if (addFolderIds.isEmpty() && removeFolderIds.isEmpty()) return
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$FAVORITE_DEAL_ENDPOINT",
            params = appParams(account) + buildMap {
                put("rid", aid.toString())
                put("type", VIDEO_RESOURCE_TYPE)
                if (addFolderIds.isNotEmpty()) {
                    put("add_media_ids", addFolderIds.joinToString(","))
                }
                if (removeFolderIds.isNotEmpty()) {
                    put("del_media_ids", removeFolderIds.joinToString(","))
                }
            },
            profile = account.appProfile
        )
        versions.invalidate(aid)
    }

    private fun requireAidAndToken(aid: Long): AuthSession {
        check(aid > 0L) { "视频信息无效" }
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        return account
    }

    private fun appParams(account: AuthSession): Map<String, String> {
        return restParamBuilder.app(
            profile = account.appProfile,
            ts = System.currentTimeMillis() / 1000,
            accessKey = account.accessToken
        )
    }

    private companion object {
        const val LIKE_ENDPOINT = "/x/v2/view/like"
        const val DISLIKE_ENDPOINT = "/x/v2/view/dislike"
        const val COIN_ENDPOINT = "/x/v2/view/coin/add"
        const val FAVORITE_FOLDERS_ENDPOINT = "/x/v3/fav/folder/created/list-all"
        const val FAVORITE_DEAL_ENDPOINT = "/medialist/gateway/coll/resource/deal"
        const val VIDEO_RESOURCE_TYPE = "2"
        const val MODIFY_RELATION_ENDPOINT = "bilibili.relation.interface.v1.RelationInterface/ModifyRelation"
        const val FOLLOW_SOURCE = 31
    }
}

// Identity changes on mutation or eviction. No video data is held outside its navigation entry.
class PlaybackDetailVersion(val viewer: Long, internal val relation: Long)

internal class VideoDetailVersions {
    private val versions = object : LinkedHashMap<Long, PlaybackDetailVersion>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, PlaybackDetailVersion>) = size > 32
    }

    @Synchronized
    fun current(aid: Long, viewer: Long, relation: Long): PlaybackDetailVersion {
        val version = versions[aid]
        if (version != null && version.viewer == viewer && version.relation == relation) return version
        return PlaybackDetailVersion(viewer, relation).also { versions[aid] = it }
    }

    @Synchronized
    fun invalidate(aid: Long) {
        versions.remove(aid)
    }
}
