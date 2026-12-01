package com.dhs0319.bills.infra.web

import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.UserAgentBuilder
import com.dhs0319.bills.infra.crypto.WbiSigner
import com.dhs0319.bills.infra.network.executeCancellable
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

@Singleton
class WebPlayUrlClient @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val dmParamsFactory: WebDmParamsFactory
) {
    @Volatile
    private var buvid3 = ""

    @Volatile
    private var wbiKeys: WbiKeys? = null
    private val buvidMutex = Mutex()
    private val wbiMutex = Mutex()

    suspend fun fetchPlayback(request: WebPlayUrlRequest): JSONObject = withContext(Dispatchers.IO) {
        val dmParams = dmParamsFactory.create()
        val buvidJob = async { getBuvid3() }
        val keysJob = async { getWbiKeys() }
        val webBuvid3 = buvidJob.await()
        val keys = keysJob.await()
        val signedParams = WbiSigner.sign(
            params = buildParams(request, dmParams),
            imgKey = keys.imgKey,
            subKey = keys.subKey
        )
        val url = "${BiliConstants.BASE_URL_API}$PLAY_URL_ENDPOINT?${WbiSigner.encodeQuery(signedParams)}"
        val httpRequest = Request.Builder()
            .url(url)
            .get()
            .addHeader("accept", "application/json, text/plain, */*")
            .addHeader("origin", BiliConstants.BASE_URL_API.replace("api.", "www."))
            .addHeader("referer", request.referer())
            .addHeader("user-agent", UserAgentBuilder.buildWebUserAgent())
            .addHeader("cookie", "buvid3=$webBuvid3")
            .build()
        val json = executeJson(httpRequest)
        ensureSuccess(json, "web playurl")
        json
    }

    private fun buildParams(
        request: WebPlayUrlRequest,
        dmParams: WebDmParams
    ): Map<String, String> {
        return buildMap {
            put("avid", request.aid.toString())
            put("cid", request.cid.toString())
            request.bvid?.takeIf(String::isNotBlank)?.let { put("bvid", it) }
            put("qn", WEB_QN)
            put("fnver", "0")
            put("fnval", "4048")
            put("fourk", "1")
            put("gaia_source", "")
            put("from_client", "BROWSER")
            put("is_main_page", "true")
            put("need_fragment", "false")
            put("isGaiaAvoided", "false")
            put("client_attr", "0")
            put("version_name", "4.9.78")
            put("app_id", "100")
            put("voice_balance", "1")
            put("try_look", "1")
            put("web_location", "1315873")
            put("dm_img_list", dmParams.dmImgList)
            put("dm_img_str", dmParams.dmImgStr)
            put("dm_cover_img_str", dmParams.dmCoverImgStr)
            put("dm_img_inter", dmParams.dmImgInter)
        }
    }

    private suspend fun getBuvid3(): String = buvidMutex.withLock {
        buvid3.takeIf(String::isNotBlank)?.let { return@withLock it }
        val request = Request.Builder()
            .url("${BiliConstants.BASE_URL_API}$GET_BUVID_ENDPOINT")
            .get()
            .addHeader("referer", "https://www.bilibili.com/")
            .addHeader("user-agent", UserAgentBuilder.buildWebUserAgent())
            .build()
        val json = executeJson(request)
        ensureSuccess(json, "getbuvid")
        val value = json.optJSONObject("data")
            ?.optString("buvid")
            .orEmpty()
            .takeIf(String::isNotBlank)
            ?: error("getbuvid 缺少 buvid")
        buvid3 = value
        value
    }

    private suspend fun getWbiKeys(): WbiKeys = wbiMutex.withLock {
        wbiKeys?.let { return@withLock it }
        val request = Request.Builder()
            .url("${BiliConstants.BASE_URL_API}$NAV_ENDPOINT")
            .get()
            .addHeader("referer", "https://www.bilibili.com/")
            .addHeader("user-agent", UserAgentBuilder.buildWebUserAgent())
            .build()
        val json = executeJson(request)
        val wbiImg = json.optJSONObject("data")
            ?.optJSONObject("wbi_img")
            ?: error("nav 缺少 wbi_img")
        val keys = WbiKeys(
            imgKey = wbiImg.optString("img_url").extractWbiKey(),
            subKey = wbiImg.optString("sub_url").extractWbiKey()
        )
        wbiKeys = keys
        keys
    }

    private suspend fun executeJson(request: Request): JSONObject {
        val body = okHttpClient.newCall(request).executeCancellable { response ->
            response.body?.string() ?: error("empty response")
        }
        return JSONObject(body)
    }

    private fun ensureSuccess(json: JSONObject, api: String) {
        val code = json.optInt("code", -1)
        if (code == 0) return
        val msg = json.optString("message").ifBlank { "code=$code" }
        error("$api 失败: $msg")
    }

    private fun String.extractWbiKey(): String {
        return substringAfterLast('/')
            .substringBefore('.')
            .takeIf(String::isNotBlank)
            ?: error("wbi key 为空")
    }

    private fun WebPlayUrlRequest.referer(): String {
        val bvid = bvid?.takeIf(String::isNotBlank)
        return if (bvid != null) {
            "https://www.bilibili.com/video/$bvid/"
        } else {
            "https://www.bilibili.com/video/av$aid/"
        }
    }

    private companion object {
        const val GET_BUVID_ENDPOINT = "/x/web-frontend/getbuvid"
        const val NAV_ENDPOINT = "/x/web-interface/nav"
        const val PLAY_URL_ENDPOINT = "/x/player/wbi/playurl"
        const val WEB_QN = "120"
    }
}

data class WebPlayUrlRequest(
    val aid: Long,
    val bvid: String? = null,
    val cid: Long
)

private data class WbiKeys(
    val imgKey: String,
    val subKey: String
)
