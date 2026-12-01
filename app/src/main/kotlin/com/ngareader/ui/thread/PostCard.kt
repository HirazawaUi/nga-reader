package com.ngareader.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.ngareader.R
import com.ngareader.core.model.Post
import com.ngareader.core.model.PostComment
import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.nga.NgaAttachmentImages
import com.ngareader.data.nga.NgaPostTime
import com.ngareader.ui.common.HtmlText
import com.ngareader.ui.common.ReaderAvatar
import com.ngareader.ui.common.ReaderIconButton
import com.ngareader.ui.common.ReaderImageGrid
import com.ngareader.ui.common.ReaderImageLoader
import com.ngareader.ui.theme.NGAReaderTheme

@Composable
internal fun PostCard(
    post: Post,
    imageLoader: ImageLoader,
    showPost: Boolean,
    focusPid: Long?,
    onOpenAuthor: (Long, String) -> Unit,
    onOpenReference: (ThreadTarget) -> Unit,
    actions: @Composable (uid: Long, name: String, pid: Long?, location: String) -> Unit,
) {
    val floorLabel = if (post.floor == 0) "主楼" else "${post.floor}楼"
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = if (post.pid == focusPid) {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showPost) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PostAuthor(post.authorId, post.authorName, post.avatarUrl, post.postTime, onOpenAuthor, Modifier.weight(1f))
                    if (post.isOp) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            shape = MaterialTheme.shapes.small,
                        ) {
                            Text(
                                text = "楼主",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = floorLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    actions(
                        post.authorId,
                        post.authorName,
                        post.pid.takeIf { it > 0 || (it == 0L && post.floor == 0) },
                        floorLabel,
                    )
                }

                PostRichText(post.richContent, post.tid, onOpenReference, onOpenAuthor, imageLoader)

                val images = remember(post.images, post.contentHtml) {
                    post.images.ifEmpty { HtmlText.imageUrls(post.contentHtml).map { NgaAttachmentImages.image(it) } }
                }
                if (images.isNotEmpty()) {
                    ReaderImageGrid(images = images, imageLoader = imageLoader)
                }
            }

            if (post.comments.isNotEmpty()) {
                if (showPost) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    post.comments.forEach { comment ->
                        CommentRow(
                            comment, post.tid, comment.pid == focusPid, onOpenAuthor, onOpenReference, imageLoader,
                        ) {
                            actions(
                                comment.authorId,
                                comment.authorName,
                                comment.pid.takeIf { it > 0 },
                                "${floorLabel}的回复",
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun canOpenProfile(uid: Long, name: String) = uid > 0 && name != "匿名用户"

@Composable
private fun PostAuthor(
    uid: Long,
    name: String,
    avatar: String?,
    postTime: Long?,
    open: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val label = name.ifBlank { if (uid > 0) "UID $uid" else "未知用户" }
    Box(modifier) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).then(
                if (canOpenProfile(uid, name)) Modifier.clickable(onClickLabel = "查看作者主页") { open(uid, label) }
                else Modifier
            ).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ReaderAvatar(label, avatar, if (compact) 28.dp else 36.dp)
            Column {
                Text(label, style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val date = remember(postTime) { postTime?.let(NgaPostTime::format) }
                if (date != null) {
                    Text(
                        text = date,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: PostComment,
    tid: Long,
    focused: Boolean,
    onOpenAuthor: (Long, String) -> Unit,
    onOpenReference: (ThreadTarget) -> Unit,
    imageLoader: ImageLoader,
    actions: @Composable () -> Unit,
) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(focused) {
        if (focused) {
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(requester)
            .background(
                color = if (focused) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(6.dp),
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PostAuthor(
                comment.authorId, comment.authorName, comment.avatarUrl, comment.postTime, onOpenAuthor,
                Modifier.weight(1f), compact = true,
            )
            actions()
        }
        PostRichText(comment.richContent, tid, onOpenReference, onOpenAuthor, imageLoader, MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun PostActionsMenu(
    label: String,
    canFilter: Boolean,
    canFavorite: Boolean,
    isFavorite: Boolean,
    onFilter: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    onCloudFavorite: (() -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        ReaderIconButton(R.drawable.ic_reader_more, label, { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("只看作者") },
                enabled = canFilter,
                onClick = {
                    expanded = false
                    onFilter()
                },
            )
            DropdownMenuItem(
                text = { Text(if (isFavorite) "取消本地收藏" else "收藏到本地") },
                enabled = canFavorite,
                onClick = {
                    expanded = false
                    onFavorite()
                },
            )
            if (onCloudFavorite != null) DropdownMenuItem(
                text = { Text("收藏到 NGA") },
                onClick = {
                    expanded = false
                    onCloudFavorite()
                },
            )
            DropdownMenuItem(
                text = { Text("转发") },
                onClick = {
                    expanded = false
                    onShare()
                },
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 480)
@Composable
private fun PostCardPreview() {
    NGAReaderTheme {
        val context = LocalContext.current
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(12.dp)) {
                PostCard(
                    post = Post(
                        pid = 14, tid = 42, floor = 3, authorId = 123, authorName = "灰羽",
                        contentHtml = "新版本的实测结果在下面。",
                        richContent = "[quote][pid=11,42,1]查看原回复[/pid] 这里记录了第一轮测试[/quote]" +
                            "[b]新版本的实测结果在下面。[/b]\n[collapse=附加数据]统计明细[/collapse]",
                        comments = listOf(PostComment(15, 124, "风起时", "感谢整理，已经复现。")),
                    ),
                    imageLoader = remember(context) { ReaderImageLoader.get(context) },
                    showPost = true,
                    focusPid = 14,
                    onOpenAuthor = { _, _ -> },
                    onOpenReference = {},
                ) { _, _, _, _ ->
                    PostActionsMenu("更多操作", true, true, false, {}, {}, {}, {})
                }
            }
        }
    }
}
