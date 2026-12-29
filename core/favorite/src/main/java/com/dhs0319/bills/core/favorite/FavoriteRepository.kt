package com.dhs0319.bills.core.favorite

import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.media.httpsImageUrlOrNull
import com.dhs0319.bills.core.auth.AuthStore
import com.dhs0319.bills.core.model.FavoriteContentCursor
import com.dhs0319.bills.core.model.FavoriteContentItem
import com.dhs0319.bills.core.model.FavoriteContentPage
import com.dhs0319.bills.core.model.FavoriteContentTarget
import com.dhs0319.bills.core.model.FavoriteFolder
import com.dhs0319.bills.core.model.FavoriteFolderContentPage
import com.dhs0319.bills.core.model.FavoritePage
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.VideoTargetTool
import com.dhs0319.bills.infra.network.BiliRestClient
import com.dhs0319.bills.infra.network.BiliRestParamBuilder
import com.dhs0319.bills.infra.network.appProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Singleton
class FavoriteRepository @Inject constructor(
    private val restClient: BiliRestClient,
    private val restParamBuilder: BiliRestParamBuilder,
    private val authStore: AuthStore
) {

    suspend fun fetchMyFavorites(): FavoritePage {
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$MY_FAV_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken),
            profile = account.appProfile
        )
        return withContext(Dispatchers.Default) {
            val data = json.getJSONObject("data")
            FavoritePage(
                folders = buildList {
                    val list = data.optJSONArray("list") ?: return@buildList
                    for (i in 0 until list.length()) {
                        mapFolder(list.optJSONObject(i))?.let(::add)
                    }
                }
            )
        }
    }

    suspend fun fetchFavoriteContents(cursor: FavoriteContentCursor): FavoriteContentPage {
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$FAV_CONTENT_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken) + mapOf(
                "start_oid" to cursor.startOid.toString(),
                "start_otype" to cursor.startOtype.toString(),
                "tab_id" to ALL_FAVORITE_TAB_ID.toString(),
                "start_score" to cursor.startScore.toString(),
                "page_type" to PAGE_TYPE.toString()
            ),
            profile = account.appProfile
        )
        return withContext(Dispatchers.Default) {
            val data = json.getJSONObject("data")
            FavoriteContentPage(
                items = mapContentItems(
                    data = data,
                    pageKey = cursor.startScore.toString()
                ),
                cursor = FavoriteContentCursor(
                    startOid = data.optLong("next_oid"),
                    startOtype = data.optInt("next_otype"),
                    startScore = data.optLong("next_score")
                ),
                hasMore = data.optBoolean("has_more")
            )
        }
    }

    suspend fun removeFromFavorites(item: FavoriteContentItem) {
        check(item.oid > 0L && item.otype > 0) { "收藏内容信息无效" }
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000
        val folderJson = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$FAVORITE_FOLDERS_FOR_CONTENT_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken) + mapOf(
                "up_mid" to account.mid.toString(),
                "type" to item.otype.toString(),
                "rid" to item.oid.toString()
            ),
            profile = account.appProfile
        )
        val folders = folderJson.optJSONObject("data")?.optJSONArray("list")
        val selectedFolderIds = buildList {
            if (folders == null) return@buildList
            for (index in 0 until folders.length()) {
                val folder = folders.optJSONObject(index) ?: continue
                val id = folder.optLong("id")
                if (id > 0L && folder.optInt("fav_state") > 0) add(id)
            }
        }
        check(selectedFolderIds.isNotEmpty()) { "找不到该内容所在的收藏夹" }
        removeFromFolders(item, selectedFolderIds, account)
    }

    suspend fun removeFromFavoriteFolder(item: FavoriteContentItem, fid: Long) {
        check(item.oid > 0L && item.otype > 0) { "收藏内容信息无效" }
        check(fid > 0L) { "收藏夹不存在" }
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        removeFromFolders(item, listOf(fid), account)
    }

    private suspend fun removeFromFolders(
        item: FavoriteContentItem,
        folderIds: List<Long>,
        account: AuthSession
    ) {
        check(authStore.session === account) { "账号已切换，请重试" }
        restClient.postSigned(
            url = "${BiliConstants.BASE_URL_API}$FAVORITE_DEAL_ENDPOINT",
            params = restParamBuilder.app(
                profile = account.appProfile,
                ts = System.currentTimeMillis() / 1000,
                accessKey = account.accessToken
            ) + mapOf(
                "rid" to item.oid.toString(),
                "type" to item.otype.toString(),
                "del_media_ids" to folderIds.joinToString(",")
            ),
            profile = account.appProfile
        )
    }

    suspend fun fetchFavoriteFolderContents(
        fid: Long,
        page: Int
    ): FavoriteFolderContentPage {
        check(fid > 0L) { "收藏夹不存在" }
        check(page > 0) { "分页参数无效" }
        val account = authStore.session
        check(account.accessToken.isNotBlank()) { "请先登录" }
        val ts = System.currentTimeMillis() / 1000
        val json = restClient.getSigned(
            url = "${BiliConstants.BASE_URL_API}$FAV_FOLDER_RESOURCES_ENDPOINT",
            params = restParamBuilder.app(account.appProfile, ts, account.accessToken) + mapOf(
                "media_id" to fid.toString(),
                "pn" to page.toString()
            ),
            profile = account.appProfile
        )
        return withContext(Dispatchers.Default) {
            val data = json.getJSONObject("data")
            FavoriteFolderContentPage(
                items = mapContentItems(
                    data = data,
                    pageKey = "$fid:$page"
                ),
                hasMore = data.optBoolean("has_more"),
                totalCount = data.optInt("total"),
                hasInvalid = data.optBoolean("has_invalid")
            )
        }
    }

    private fun mapFolder(item: JSONObject?): FavoriteFolder? {
        item ?: return null
        val fid = item.optLong("fid")
        val title = item.optString("title").blankToNull() ?: return null
        return FavoriteFolder(
            fid = fid,
            title = title,
            cover = item.optString("cover").blankToNull().httpsImageUrlOrNull(),
            attrDesc = item.optString("attr_desc").cleanAttrDesc(),
            mediaCount = item.optInt("media_count"),
            createdAtSec = item.optLong("ctime"),
            isTop = item.optBoolean("is_top")
        )
    }

    private fun mapContentItems(
        data: JSONObject,
        pageKey: String
    ): List<FavoriteContentItem> {
        return buildList {
            val list = data.optJSONArray("list") ?: return@buildList
            for (i in 0 until list.length()) {
                mapContentItem(list.optJSONObject(i), pageKey, i)?.let(::add)
            }
        }
    }

    private fun mapContentItem(
        item: JSONObject?,
        pageKey: String,
        index: Int
    ): FavoriteContentItem? {
        item ?: return null
        val oid = item.optLong("oid")
        val otype = item.optInt("otype")
        val title = item.optString("title").blankToNull()
            ?: item.optString("intro").blankToNull()
            ?: return null
        val upper = item.optJSONObject("upper")
        val cntInfo = item.optJSONObject("cnt_info")
        return FavoriteContentItem(
            key = "$otype:$oid:$pageKey:$index",
            oid = oid,
            otype = otype,
            title = title,
            cover = item.optString("cover").blankToNull().httpsImageUrlOrNull(),
            ownerName = upper?.optString("name").blankToNull(),
            viewText = cntInfo?.optString("view_text_1").blankToNull(),
            danmakuText = item.optString("right_text").blankToNull(),
            playbackDesc = item.optString("playback_desc").blankToNull(),
            typeDesc = item.optString("otype_desc").blankToNull(),
            isInvalid = item.optBoolean("is_invalid"),
            target = buildTarget(
                item = item,
                oid = oid,
                otype = otype,
                title = title,
                ownerName = upper?.optString("name").blankToNull(),
                ownerMid = upper?.optLong("mid")?.takeIf { it > 0L }
            )
        )
    }

    private fun buildTarget(
        item: JSONObject,
        oid: Long,
        otype: Int,
        title: String,
        ownerName: String?,
        ownerMid: Long?
    ): FavoriteContentTarget? {
        if (item.optBoolean("is_invalid")) return null
        return when (otype) {
            TYPE_UGC -> {
                val aid = oid.takeIf { it > 0L } ?: return null
                val cid = item.optJSONObject("ugc")?.optLong("first_cid")?.takeIf { it > 0L }
                    ?: return null
                FavoriteContentTarget.Video(
                    VideoTarget.Ugc(
                        aid = aid,
                        cid = cid,
                        src = VideoTargetTool.favorite().copy(
                            titleHint = title,
                            ownerNameHint = ownerName,
                            ownerMidHint = ownerMid,
                            coverHint = item.optString("cover").blankToNull().httpsImageUrlOrNull()
                        )
                    )
                )
            }

            TYPE_PGC -> {
                val aid = oid.takeIf { it > 0L } ?: 0L
                val ogv = item.optJSONObject("ogv")
                val seasonId = ogv?.optLong("season_id")?.takeIf { it > 0L }
                if (aid <= 0L && seasonId == null) return null
                FavoriteContentTarget.Video(
                    VideoTarget.Pgc(
                        aid = aid,
                        seasonId = seasonId,
                        subType = ogv?.optInt("type_id")?.takeIf { it > 0 },
                        src = VideoTargetTool.favorite().copy(
                            titleHint = title,
                            ownerNameHint = ownerName,
                            ownerMidHint = ownerMid,
                            coverHint = item.optString("cover").blankToNull().httpsImageUrlOrNull()
                        )
                    )
                )
            }

            TYPE_OPUS -> {
                val opusId = oid.takeIf { it > 0L }?.toString() ?: return null
                FavoriteContentTarget.DynamicDetail(opusId = opusId)
            }

            else -> null
        }
    }

    private fun String?.blankToNull(): String? = this?.takeIf { it.isNotBlank() }

    private fun String?.cleanAttrDesc(): String? {
        return this?.trim()
            ?.trim('·')
            ?.trim()
            .blankToNull()
    }

    private companion object {
        const val MY_FAV_ENDPOINT = "/x/v3/fav/tab/my_fav"
        const val FAV_CONTENT_ENDPOINT = "/x/v3/fav/tab/fav"
        const val FAVORITE_FOLDERS_FOR_CONTENT_ENDPOINT = "/x/v3/fav/folder/created/list-all"
        const val FAV_FOLDER_RESOURCES_ENDPOINT = "/x/v3/fav/folder/resources"
        const val FAVORITE_DEAL_ENDPOINT = "/medialist/gateway/coll/resource/deal"
        const val ALL_FAVORITE_TAB_ID = 101
        const val PAGE_TYPE = 1
        const val TYPE_UGC = 2
        const val TYPE_PGC = 42
        const val TYPE_OPUS = 302
    }
}
