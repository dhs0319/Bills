package com.dhs0319.bills.feature.video.player

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.SuccessResult
import com.dhs0319.bills.core.common.media.coverThumbnailUrl
import com.dhs0319.bills.core.model.PlayBiz
import com.dhs0319.bills.core.model.VideoDetail
import com.dhs0319.bills.core.model.VideoPlaybackState
import com.dhs0319.bills.core.model.VideoSrc
import com.dhs0319.bills.core.model.VideoTarget
import com.dhs0319.bills.core.model.previewDetail
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(DelicateCoilApi::class)
class VideoCoverTest {
    @get:Rule val compose = createComposeRule()

    @Test fun croppedCardIsNeverEnlargedAndOnlyTheDetailCoverIsLoaded() {
        checkCover("https://i0.hdslb.com/bfs/archive/detail.jpg")
    }

    @Test fun matchingDetailUrlLoadsBeforeInteractionStateAndSkipsTheCachedThumbnail() {
        checkCover("https://i0.hdslb.com/bfs/archive/card.jpg")
    }

    @Test fun exitingCoverPassesTapsThroughBothImageAndPlayIcon() {
        var plays = 0
        var cards = 0
        val active = mutableStateOf(true)
        compose.setContent {
            Box(Modifier.size(240.dp, 135.dp).testTag("stack")) {
                Box(Modifier.fillMaxSize().clickable { cards++ })
                VideoCoverOverlay(
                    url = null, title = null, detailLoading = false, waitingForPlay = true,
                    showCoverImage = true, showBeforeFirstFrame = false, showBuffering = false,
                    isFull = false, interactive = active.value, onPlay = { plays++ }
                )
            }
        }
        val stack = compose.onNodeWithTag("stack")
        stack.performTouchInput { click(center) }
        compose.runOnIdle {
            assertEquals(1, plays)
            active.value = false
        }
        stack.performTouchInput { click(center) }
        stack.performTouchInput { click(percentOffset(0.82f, 0.67f)) }
        compose.runOnIdle {
            assertEquals(1, plays)
            assertEquals(2, cards)
        }
    }

    private fun checkCover(detailUrl: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = SingletonImageLoader.get(context)
        val ready = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val loader = ImageLoader.Builder(context).components {
            add(Interceptor { chain ->
                requests.incrementAndGet()
                ready.await()
                SuccessResult(image(320, 180, Color.GREEN), chain.request)
            })
        }.build()
        val hint = "https://i0.hdslb.com/bfs/archive/card.jpg"
        val target = VideoTarget.Ugc(1, 2, src = VideoSrc(coverHint = hint))
        val initial = VideoPlaybackState(
            biz = PlayBiz.UGC, target = target, detail = target.previewDetail(), detailLoading = true
        )
        val state = mutableStateOf(initial)
        val resolved = VideoDetail("Video", cover = detailUrl)
        val key = MemoryCache.Key(coverThumbnailUrl(hint, 320, 200)!!)
        loader.memoryCache!![key] = MemoryCache.Value(image(320, 200, Color.RED))
        SingletonImageLoader.setUnsafe(loader)
        try {
            compose.setContent {
                Box(Modifier.size(240.dp, 135.dp).testTag("player")) {
                    VideoCoverOverlay(
                        url = state.value.playerCover,
                        title = "Video",
                        detailLoading = state.value.detailLoading,
                        waitingForPlay = true,
                        showCoverImage = true,
                        showBeforeFirstFrame = false,
                        showBuffering = false,
                        isFull = false,
                        interactive = true,
                        onPlay = {}
                    )
                }
            }
            assertEquals(Color.BLACK, edgeColor())
            assertEquals(0, requests.get())
            compose.runOnIdle { state.value = initial.copy(detail = resolved) }
            compose.waitUntil(5_000) { requests.get() == 1 }
            assertEquals(Color.BLACK, edgeColor())
            ready.complete(Unit)
            compose.waitUntil(5_000) { edgeColor() == Color.GREEN }
            compose.runOnIdle { state.value = state.value.copy(detailLoading = false) }
            assertEquals(Color.GREEN, edgeColor())
            assertEquals(1, requests.get())
        } finally {
            SingletonImageLoader.setUnsafe(original)
            loader.shutdown()
        }
    }

    private fun edgeColor(): Int {
        val bitmap = compose.onNodeWithTag("player").captureToImage().asAndroidBitmap()
        return bitmap.getPixel(2, bitmap.height / 2)
    }

    private fun image(width: Int, height: Int, color: Int) =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.asImage()
}
