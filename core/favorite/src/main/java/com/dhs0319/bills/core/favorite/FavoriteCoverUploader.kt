package com.dhs0319.bills.core.favorite

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import com.dhs0319.bills.core.common.AuthSession
import com.dhs0319.bills.core.common.BiliConstants
import com.dhs0319.bills.core.common.media.httpsImageUrl
import com.dhs0319.bills.infra.network.executeCancellable
import com.dhs0319.bills.infra.network.requireApiSuccess
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class FavoriteCoverUploader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val client: OkHttpClient
) {
    suspend fun upload(uri: String, account: AuthSession): String {
        val request = ImageRequest.Builder(context)
            .data(Uri.parse(uri))
            .size(1280, 1280)
            .scale(Scale.FIT)
            .allowHardware(false)
            .build()
        val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
            ?: error("无法读取封面，请重新选择图片")
        val bytes = withContext(Dispatchers.Default) {
            val output = ByteArrayOutputStream()
            check(result.image.toBitmap().compress(Bitmap.CompressFormat.JPEG, 88, output)) {
                "封面压缩失败，请更换图片"
            }
            output.toByteArray()
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("biz", "new_dyn")
            .addFormDataPart("category", "daily")
            .addFormDataPart("pos", "0")
            .addFormDataPart("access_key", account.accessToken)
            .addFormDataPart("file_up", "cover.jpg", bytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        val upload = Request.Builder()
            .url("${BiliConstants.BASE_URL_API}/x/dynamic/feed/draw/upload_bfs")
            .post(body)
            .build()
        return client.newCall(upload).executeCancellable { response ->
            check(response.isSuccessful) { "封面上传失败，请重试" }
            val json = JSONObject(response.body?.string() ?: error("封面上传失败"))
            json.requireApiSuccess(account, "封面上传失败")
            val url = json.optJSONObject("data")?.optString("image_url").orEmpty()
            val cover = if (url.startsWith("//")) "https:$url" else url.httpsImageUrl()
            check(cover.startsWith("https://") && cover.length > 8) { "封面上传失败，请重试" }
            cover
        }
    }
}
