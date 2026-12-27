package com.dhs0319.bills.core.designsystem.component

import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dhs0319.bills.core.common.log.Logger
import com.dhs0319.bills.core.common.media.ImageSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

@Immutable
data class PreviewImage(
    val url: String,
    val width: Float = 0f,
    val height: Float = 0f
) {
    val aspectRatio: Float?
        get() {
            if (!width.isFinite() || !height.isFinite() || width <= 0f || height <= 0f) return null
            return (width / height).takeIf { it.isFinite() && it > 0f }
        }

    val isLongImage: Boolean
        get() = aspectRatio?.let { it <= 1f / 3f } == true

    val isWideImage: Boolean
        get() = aspectRatio?.let { it >= 3f } == true
}

@Composable
fun PreviewImageGrid(
    images: List<PreviewImage>,
    modifier: Modifier = Modifier,
    singleImageWidthFraction: Float = 0.72f,
    imageShape: Shape = MaterialTheme.shapes.large,
    singleImageVariant: BiliImageVariant = BiliImageVariant.PreviewThumb
) {
    if (images.isEmpty()) return

    var previewIdx by remember { mutableIntStateOf(-1) }
    val columns = previewGridColumns(images.size)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (rowStart in images.indices step columns) {
            val rowEnd = minOf(rowStart + columns, images.size)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (index in rowStart until rowEnd) {
                    PreviewGridItem(
                        image = images[index],
                        single = images.size == 1,
                        singleImageVariant = singleImageVariant,
                        shape = imageShape,
                        onClick = { previewIdx = index },
                        modifier = if (images.size == 1) {
                            Modifier.fillMaxWidth(singleImageWidthFraction)
                        } else {
                            Modifier.weight(1f)
                        }
                    )
                }
                if (images.size > 1) {
                    repeat(columns - (rowEnd - rowStart)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }

    if (previewIdx in images.indices) {
        PreviewImageDialog(
            images = images,
            startIdx = previewIdx,
            onDismiss = { previewIdx = -1 }
        )
    }
}

@Composable
private fun PreviewGridItem(
    image: PreviewImage,
    single: Boolean,
    singleImageVariant: BiliImageVariant,
    shape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ratio = if (single) previewSingleImageRatio(image) else 1f
    BiliAsyncImage(
        url = image.url,
        contentDescription = "图片",
        modifier = modifier
            .aspectRatio(ratio)
            .clip(shape)
            .clickable(onClick = onClick),
        contentScale = ContentScale.Crop,
        variant = if (single) singleImageVariant else BiliImageVariant.GridThumb
    )
}

@Composable
fun PreviewImageDialog(
    images: List<PreviewImage>,
    startIdx: Int,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = startIdx,
        pageCount = { images.size }
    )
    var isCurrentPageZoomed by remember(startIdx) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.CenterStart)
                    ) {
                        Text(
                            text = "关闭",
                            color = Color.White
                        )
                    }
                    Text(
                        text = "${pagerState.currentPage + 1}/${images.size}",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    TextButton(
                        onClick = {
                            val currentImage = images.getOrNull(pagerState.currentPage)
                            if (currentImage != null) {
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            ImageSaver.saveUrl(
                                                context,
                                                currentImage.url
                                            )
                                        }
                                    }
                                    result.onSuccess {
                                        context.showAppToast("已保存到相册")
                                    }.onFailure { err ->
                                        Logger.e("PreviewImageDialog", err as? Exception) { "save image failed url=${currentImage.url}" }
                                        context.showAppToast(err.message ?: "保存图片失败")
                                    }
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.CenterEnd)
                    ) {
                        Text(
                            text = "保存",
                            color = Color.White
                        )
                    }
                }

                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isCurrentPageZoomed,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) { page ->
                    PreviewImagePage(
                        image = images[page],
                        active = pagerState.currentPage == page,
                        onDismiss = onDismiss,
                        onZoomChange = { zoomed ->
                            if (pagerState.currentPage == page) {
                                isCurrentPageZoomed = zoomed
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewImagePage(
    image: PreviewImage,
    active: Boolean,
    onDismiss: () -> Unit,
    onZoomChange: (Boolean) -> Unit
) {
    var requestVersion by remember(image.url) { mutableIntStateOf(0) }
    key(image.url, requestVersion) {
        val scope = rememberCoroutineScope()
        val zoomableState = rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 5f))
        val imageState = rememberZoomableImageState(zoomableState)
        var loadFailed by remember { mutableStateOf(false) }
        val originalRequest = rememberBiliImageRequest(image.url, BiliImageVariant.Original)
        val request = remember(originalRequest) {
            originalRequest?.newBuilder()
                ?.listener(onError = { _, _ -> loadFailed = true })
                ?.build()
        }

        LaunchedEffect(active, zoomableState) {
            if (active) {
                snapshotFlow { (zoomableState.zoomFraction ?: 0f) > 0.01f }
                    .collect { onZoomChange(it) }
            } else {
                zoomableState.resetZoom(animationSpec = snap())
            }
        }

        Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
            ZoomableAsyncImage(
                model = request,
                contentDescription = when {
                    image.isLongImage -> "长图预览，可上下拖动和缩放"
                    image.isWideImage -> "宽图预览，可左右拖动和缩放"
                    else -> "图片预览，可缩放"
                },
                state = imageState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                contentScale = when {
                    image.isLongImage -> ContentScale.FillWidth
                    image.isWideImage -> ContentScale.FillHeight
                    else -> ContentScale.Fit
                },
                alignment = when {
                    image.isLongImage -> Alignment.TopCenter
                    image.isWideImage -> Alignment.CenterStart
                    else -> Alignment.Center
                },
                onClick = {
                    if ((zoomableState.zoomFraction ?: 0f) > 0.01f) {
                        scope.launch { zoomableState.resetZoom() }
                    } else {
                        onDismiss()
                    }
                }
            )
            if (loadFailed || request == null) {
                TextButton(
                    onClick = { requestVersion++ },
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text("图片加载失败，点击重试", color = Color.White)
                }
            } else if (!imageState.isImageDisplayed) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White
                )
            }
        }
    }
}

private fun previewGridColumns(count: Int): Int {
    return when (count) {
        1 -> 1
        2, 4 -> 2
        else -> 3
    }
}

private fun previewSingleImageRatio(image: PreviewImage): Float {
    return image.aspectRatio?.coerceIn(0.75f, 1.8f) ?: (4f / 3f)
}
