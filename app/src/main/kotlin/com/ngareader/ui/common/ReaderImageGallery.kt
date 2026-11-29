package com.ngareader.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Scale
import com.ngareader.core.model.PostImage

@Composable
internal fun ReaderImageGallery(
    images: List<PostImage>,
    initialPage: Int,
    imageLoader: ImageLoader,
    onDismiss: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = initialPage) { images.size }
    var zoomedPage by remember { mutableIntStateOf(-1) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = images.size > 1 && zoomedPage != pager.currentPage,
            ) { page ->
                GalleryImage(
                    url = images[page].originalUrl,
                    description = "第 ${page + 1} 张图片",
                    imageLoader = imageLoader,
                    onZoomChanged = { zoomed ->
                        if (zoomed) zoomedPage = page
                        else if (zoomedPage == page) zoomedPage = -1
                    },
                )
            }
            if (images.size > 1) {
                Text(
                    text = "${pager.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp),
                )
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Text("关闭", color = Color.White)
            }
        }
    }
}

@Composable
private fun GalleryImage(
    url: String,
    description: String,
    imageLoader: ImageLoader,
    onZoomChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val available = remember(url) { HtmlText.isRemoteImageUrl(url) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(url) { mutableStateOf(Size.Zero) }
    var scale by remember(url) { mutableFloatStateOf(1f) }
    var offset by remember(url) { mutableStateOf(Offset.Zero) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    var loading by remember(url, attempt) { mutableStateOf(available) }
    var failed by remember(url, attempt) { mutableStateOf(false) }

    fun transform(centroid: Offset, targetScale: Float, pan: Offset = Offset.Zero) {
        val frame = viewport.toSize()
        if (frame.isEmpty() || imageSize.isEmpty()) return
        val nextScale = targetScale.coerceIn(1f, 5f).let { if (it < 1.02f) 1f else it }
        val anchor = (if (centroid.isSpecified) centroid else frame.center) - frame.center
        val targetOffset = anchor + (offset - anchor) * (nextScale / scale) + pan
        val fit = ContentScale.Fit.computeScaleFactor(imageSize, frame).scaleX
        val maxX = ((imageSize.width * fit * nextScale - frame.width) / 2).coerceAtLeast(0f)
        val maxY = ((imageSize.height * fit * nextScale - frame.height) / 2).coerceAtLeast(0f)
        offset = Offset(targetOffset.x.coerceIn(-maxX, maxX), targetOffset.y.coerceIn(-maxY, maxY))
        if ((scale > 1f) != (nextScale > 1f)) onZoomChanged(nextScale > 1f)
        scale = nextScale
    }

    val gestures = rememberTransformableState { zoom, pan, _ ->
        transform(Offset.Unspecified, scale * zoom, pan)
    }
    Box(
        modifier = Modifier.fillMaxSize().clipToBounds()
            .onSizeChanged {
                viewport = it
                if (scale > 1f) onZoomChanged(false)
                scale = 1f
                offset = Offset.Zero
            }
            .transformable(gestures, canPan = { scale > 1f }, enabled = imageSize.isSpecified && !imageSize.isEmpty())
            .pointerInput(url) {
                detectTapGestures(onDoubleTap = { point -> transform(point, if (scale > 1f) 1f else 2.5f) })
            },
        contentAlignment = Alignment.Center,
    ) {
        if (!available || failed) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (available) "原图加载失败" else "图片不可用", color = Color.White)
                if (failed) {
                    TextButton(onClick = { attempt++ }) { Text("重试", color = Color.White) }
                }
            }
        } else if (viewport.width > 0 && viewport.height > 0) {
            // Load the original file and bound its decoded size for the viewing device.
            val request = remember(url, viewport, attempt) {
                val size = (maxOf(viewport.width, viewport.height) * 2).coerceAtMost(4096)
                ImageRequest.Builder(context).data(url).size(size).scale(Scale.FIT)
                    .precision(Precision.INEXACT).build()
            }
            key(attempt) {
                AsyncImage(
                    model = request,
                    contentDescription = description,
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                    onSuccess = {
                        val size = it.painter.intrinsicSize
                        imageSize = if (size.isSpecified && !size.isEmpty()) size else viewport.toSize()
                        loading = false
                    },
                    onError = { failed = true },
                )
            }
        }
        if (loading && !failed) CircularProgressIndicator(color = Color.White)
    }
}
