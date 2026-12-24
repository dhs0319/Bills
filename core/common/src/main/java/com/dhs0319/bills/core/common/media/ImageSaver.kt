package com.dhs0319.bills.core.common.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.util.Locale

object ImageSaver {
    fun saveUrl(
        context: Context,
        url: String,
        album: String = "Bills",
        prefix: String = "bills"
    ): Uri {
        val rawUrl = originImageUrl(url) ?: url
        val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                error("下载图片失败 $code")
            }
            val mime = resolveMimeType(rawUrl, conn.contentType)
            val ext = resolveExt(rawUrl, mime)
            val name = "${prefix}_${System.currentTimeMillis()}.$ext"
            saveImage(context, album, name, mime) { output ->
                conn.inputStream.use { input -> input.copyTo(output) }
            }
        } finally {
            conn.disconnect()
        }
    }

    fun saveBitmap(context: Context, bitmap: Bitmap, prefix: String = "bills"): Uri {
        val name = "${prefix}_${System.currentTimeMillis()}.png"
        return saveImage(context, "Bills", name, "image/png") { output ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "编码图片失败" }
        }
    }

    private fun saveImage(
        context: Context,
        album: String,
        name: String,
        mime: String,
        write: (OutputStream) -> Unit
    ): Uri {
        val resolver = context.contentResolver
        var outUri: Uri? = null
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/$album"
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }
            val savedUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("创建图片失败")
            outUri = savedUri
            resolver.openOutputStream(savedUri, "w")?.use(write) ?: error("打开图片文件失败")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                check(resolver.update(savedUri, done, null, null) > 0) { "保存图片失败" }
            }
            savedUri
        }.onFailure {
            outUri?.let { resolver.delete(it, null, null) }
        }.getOrThrow()
    }

    private fun resolveMimeType(
        url: String,
        contentType: String?
    ): String {
        val mime = contentType
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf(String::isNotBlank)
        if (mime != null) {
            return mime
        }
        return URLConnection.guessContentTypeFromName(url.substringBefore('?')) ?: "image/jpeg"
    }

    private fun resolveExt(
        url: String,
        mime: String
    ): String {
        val ext = url
            .substringBefore('?')
            .substringAfterLast('.', "")
            .lowercase(Locale.ROOT)
        if (ext in SUPPORTED_EXT) {
            return ext
        }
        return when (mime.lowercase(Locale.ROOT)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/bmp" -> "bmp"
            else -> "jpg"
        }
    }

    private val SUPPORTED_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
}
