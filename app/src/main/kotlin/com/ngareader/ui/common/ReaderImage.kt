package com.ngareader.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage

/** One remote image with a visible failure placeholder. */
@Composable
fun ReaderImage(
    url: String,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val remote = HtmlText.isRemoteImageUrl(url)
    var failed by remember(url) { mutableStateOf(false) }
    var zoomed by remember(url) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(
                enabled = remote && !failed,
                onClickLabel = "查看大图",
                role = Role.Button,
            ) { zoomed = true },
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
                    text = "图片加载失败",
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

    if (zoomed) {
        Dialog(
            onDismissRequest = { zoomed = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { zoomed = false },
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "大图",
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                    onError = {
                        failed = true
                        zoomed = false
                    },
                )
                TextButton(
                    onClick = { zoomed = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                ) {
                    Text("关闭", color = Color.White)
                }
            }
        }
    }
}

/** Fixed-size image grid used inside a post; never scrolls independently. */
@Composable
fun ReaderImageGrid(
    urls: List<String>,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    val safeUrls = remember(urls) {
        urls.map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }
    if (safeUrls.isEmpty()) return

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = 3,
    ) {
        safeUrls.forEach { url ->
            ReaderImage(
                url = url,
                imageLoader = imageLoader,
                modifier = Modifier.size(96.dp),
            )
        }
    }
}
