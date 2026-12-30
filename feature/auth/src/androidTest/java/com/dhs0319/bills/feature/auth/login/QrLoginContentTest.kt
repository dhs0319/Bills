package com.dhs0319.bills.feature.auth.login

import android.content.ContentUris
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class QrLoginContentTest {
    @get:Rule val compose = createComposeRule()

    private fun code() = QrUiState.Active(
        generateQrCode("test-only"),
        LoginCountdown(SystemClock.elapsedRealtime(), 90L)
    )

    @Test
    fun scanKeepsCountdownAndRefreshShowsNewCode() {
        var active by mutableStateOf(code())
        compose.setContent { QrLoginContent(active) { active = code() } }
        val indicator = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        fun progress() = indicator.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
        val initial = progress()
        compose.runOnIdle { active = active.copy(scanned = true) }
        compose.onNodeWithText("保存到相册").assertDoesNotExist()
        compose.onNodeWithText("剩余有效时间").assertIsDisplayed()
        compose.waitUntil(4_000) { progress() < initial }
        val previous = progress()
        compose.onNodeWithText("刷新二维码").performClick()
        compose.onNodeWithText("保存到相册").assertIsDisplayed()
        compose.waitUntil(2_000) { progress() > previous }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun saveButtonWritesDecodablePngToPictures() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        fun savedImages() = resolver.query(
            images, arrayOf(MediaColumns._ID),
            "${MediaColumns.OWNER_PACKAGE_NAME} = ? AND ${MediaColumns.RELATIVE_PATH} = ? AND " +
                "${MediaColumns.MIME_TYPE} = ? AND ${MediaColumns.IS_PENDING} = 0",
            arrayOf(context.packageName, "Pictures/Bills/", "image/png"), null
        )!!.use { cursor ->
            buildSet { while (cursor.moveToNext()) add(ContentUris.withAppendedId(images, cursor.getLong(0))) }
        }
        val active = code()
        compose.setContent { QrLoginContent(active) {} }
        val before = savedImages()
        try {
            compose.onNodeWithText("保存到相册").performClick()
            compose.waitUntil(5_000) { (savedImages() - before).isNotEmpty() }
            val uri = (savedImages() - before).single()
            val image = resolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it)!! }
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            val source = RGBLuminanceSource(image.width, image.height, pixels)
            assertEquals("test-only", QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
        } finally {
            (savedImages() - before).forEach { resolver.delete(it, null, null) }
        }
    }
}
