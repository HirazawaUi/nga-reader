package com.ngareader.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import com.ngareader.core.model.PostImage

@Composable
private fun ReaderImagePreview(
    image: PostImage,
    imageLoader: ImageLoader,
    onOpen: () -> Unit,
) {
    val url = image.previewUrl
    val remote = HtmlText.isRemoteImageUrl(url)
    var failed by remember(url) { mutableStateOf(false) }

    Box(
        modifier = Modifier.size(96.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(
                enabled = HtmlText.isRemoteImageUrl(image.originalUrl),
                onClickLabel = "查看大图",
                role = Role.Button,
                onClick = onOpen,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            !remote -> {
                Text(
                    text = "图片不可用",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp),
                )
            }
            failed -> {
                Text(
                    text = "预览加载失败",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp),
                )
            }
            else -> {
                AsyncImage(
                    model = url,
                    contentDescription = "帖子图片",
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { failed = false },
                    onError = { failed = true },
                )
            }
        }
    }
}

/** Fixed-size image grid used inside a post; never scrolls independently. */
@Composable
fun ReaderImageGrid(
    images: List<PostImage>,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    if (images.isEmpty()) return
    var openedImage by rememberSaveable(images) { mutableStateOf<Int?>(null) }

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = 3,
    ) {
        images.forEachIndexed { index, image ->
            ReaderImagePreview(
                image = image,
                imageLoader = imageLoader,
                onOpen = { openedImage = index },
            )
        }
    }

    openedImage?.takeIf { it in images.indices }?.let { index ->
        ReaderImageGallery(images, index, imageLoader, onDismiss = { openedImage = null })
    }
}
