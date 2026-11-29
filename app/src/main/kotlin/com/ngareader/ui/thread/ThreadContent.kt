package com.ngareader.ui.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.ThreadPage
import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.prefs.PostLink
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import com.ngareader.ui.common.ReaderErrorBanner
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.ReaderLoadingBar
import com.ngareader.ui.common.userMessage

@Composable
internal fun ThreadContent(
    pager: ThreadPagerState,
    tid: Long,
    targetPid: Long,
    locateTarget: Boolean,
    imageLoader: ImageLoader,
    listState: LazyListState,
    onRetry: () -> Unit,
    onOpenGuestWeb: ((String) -> Unit)?,
    onOpenAuthor: (Long, String) -> Unit,
    onOpenReference: (ThreadTarget) -> Unit,
    modifier: Modifier = Modifier,
    postActions: @Composable (ThreadPage, Long, String, Long?, String) -> Unit,
) {
    val content = pager.content
    val displayPage = content?.actualPage ?: pager.active.page
    Box(modifier = modifier) {
        val error = pager.error
        when {
            content == null && pager.isLoading -> {
                ReaderLoading(if (locateTarget) "正在定位原帖发言…" else "正在加载第 ${pager.active.requestedPage} 页…")
            }

            content == null && error is NgaError.ForumClosed -> {
                ReaderEmpty(error.userMessage())
            }

            content == null && onOpenGuestWeb != null &&
                (error is NgaError.Forbidden || error is NgaError.Unauthorized) -> {
                ReaderEmpty(
                    message = "可以在 NGA 网页中查看此帖的访客访问权限",
                    actionLabel = "游客网页浏览",
                    onAction = {
                        val url = if (tid > 0) PostLink(tid, targetPid).url
                        else "https://bbs.nga.cn/read.php?pid=$targetPid"
                        onOpenGuestWeb(url)
                    },
                )
            }

            content == null && error != null -> {
                ReaderError(
                    message = if (locateTarget) {
                        if (error is NgaError.InvalidPage) error.message else "发言定位失败：${error.userMessage()}"
                    } else "第 ${pager.active.requestedPage} 页加载失败：${error.userMessage()}",
                    onRetry = onRetry,
                    retryLabel = if (locateTarget) "重试定位" else "重试目标页",
                )
            }

            content == null -> {
                ReaderError(
                    message = "帖子内容为空",
                    onRetry = onRetry,
                    retryLabel = "重试目标页",
                )
            }

            else -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (pager.isLoading) ReaderLoadingBar()
                    if (error != null) {
                        ReaderErrorBanner(
                            message = "第 ${pager.active.requestedPage} 页加载失败：" +
                                "${error.userMessage()}；仍显示第 $displayPage 页",
                            onRetry = onRetry,
                            retryLabel = "重试目标页",
                        )
                    }

                    if (content.posts.isEmpty()) {
                        val emptyNotice = if (pager.author == null) "本页没有帖子" else "本页没有该作者的发言"
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Text(
                                text = emptyNotice,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(content.posts, key = { index, post -> "${post.pid}:$index" }) { _, post ->
                                PostCard(
                                    post = post,
                                    imageLoader = imageLoader,
                                    showPost = pager.author == null || post.authorId == pager.author.uid,
                                    focusPid = targetPid.takeIf { locateTarget && pager.author == null },
                                    onOpenAuthor = onOpenAuthor,
                                    onOpenReference = onOpenReference,
                                ) { uid, name, pid, location ->
                                    postActions(content, uid, name, pid, location)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
