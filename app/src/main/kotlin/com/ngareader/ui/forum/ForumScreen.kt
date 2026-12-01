package com.ngareader.ui.forum

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ngareader.R
import com.ngareader.core.model.Forum
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.ForumSort
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.ThreadSummary
import com.ngareader.ui.common.ReaderBookmarkButton
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import com.ngareader.ui.common.ReaderErrorBanner
import com.ngareader.ui.common.ReaderIcon
import com.ngareader.ui.common.ReaderIconButton
import com.ngareader.ui.common.ReaderImageLoader
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.ReaderLoadingBar
import com.ngareader.ui.common.ReaderTopBar
import com.ngareader.ui.common.userMessage
import com.ngareader.ui.theme.NGAReaderTheme
import com.ngareader.ui.thread.ThreadPageLabels

@Composable
fun ForumScreen(
    forum: Forum,
    parent: Forum?,
    content: ForumPage?,
    page: Int,
    loading: Boolean,
    error: NgaError?,
    isFavorite: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenSubForum: (Forum) -> Unit,
    onRetry: () -> Unit,
    onOpenThread: (ThreadSummary) -> Unit,
    onPageSelected: (Int) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    query: ForumQuery = ForumQuery(),
    onEditQuery: () -> Unit = {},
    onOpenGuestWeb: (() -> Unit)? = null,
    loadThumbnails: (suspend (Long) -> List<String>)? = null,
    thumbnailRefresh: Int = 0,
    cachedThumbnails: ((Long) -> List<String>?)? = null,
) {
    val displayPage = content?.page ?: page
    val totalPages = content?.totalPages
    val hasPrevious = displayPage > 1 && !loading
    val hasNext = !loading && (
        totalPages?.let { displayPage < it }
            ?: (content?.threads?.isNotEmpty() == true)
        )
    val subForums = content?.forum?.subForums.orEmpty()
    val threads = remember(content) { content?.threads.orEmpty().distinctBy { it.tid } }

    Column(modifier = modifier.fillMaxSize()) {
        ForumTopBar(
            forum = forum,
            parent = parent,
            subForums = subForums,
            isFavorite = isFavorite,
            onBack = onBack,
            onHome = onHome,
            onToggleFavorite = onToggleFavorite,
            onOpenSubForum = onOpenSubForum,
            onRefresh = onRetry,
            onEditQuery = onEditQuery,
        )
        if (query != ForumQuery()) {
            val querySummary = listOfNotNull(
                query.keyword.takeIf { it.isNotBlank() }?.let {
                    if (query.searchContent) "标题和正文：$it" else "标题：$it"
                },
                "精华".takeIf { query.featuredOnly },
                query.sort.label.takeIf { query.sort != ForumSort.Default },
            ).joinToString(" · ")
            SuggestionChip(
                onClick = onEditQuery,
                label = { Text(querySummary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                icon = { ReaderIcon(R.drawable.ic_reader_search) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            when {
                content == null && loading -> {
                    ReaderLoading("正在加载帖子列表…")
                }

                content == null && error != null -> {
                    if (onOpenGuestWeb != null && (error is NgaError.Forbidden || error is NgaError.Unauthorized)) {
                        ReaderEmpty(
                            message = "这个版面需要通过 NGA 网页完成访客验证",
                            actionLabel = "游客网页浏览",
                            onAction = onOpenGuestWeb,
                        )
                    } else ReaderError(
                        message = "帖子列表加载失败：${error.userMessage()}",
                        onRetry = onRetry,
                    )
                }

                content == null -> {
                    ReaderEmpty(
                        message = "帖子列表为空",
                        actionLabel = "刷新",
                        onAction = onRetry,
                    )
                }

                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (loading) ReaderLoadingBar()
                        if (error != null) {
                            ReaderErrorBanner(
                                message = "帖子列表加载失败：${error.userMessage()}",
                                onRetry = onRetry,
                            )
                        }

                        if (threads.isEmpty() && !loading) {
                            ReaderEmpty(
                                message = when {
                                    error != null -> "暂无内容"
                                    query != ForumQuery() -> "没有符合条件的帖子"
                                    else -> "本页没有帖子"
                                },
                                modifier = Modifier.weight(1f),
                                actionLabel = "刷新",
                                onAction = onRetry,
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(threads, key = { it.tid }) { thread ->
                                    ThreadRow(
                                        thread = thread,
                                        loadThumbnails = loadThumbnails,
                                        thumbnailRefresh = thumbnailRefresh,
                                        cachedThumbnails = cachedThumbnails,
                                        onClick = { onOpenThread(thread) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        ForumPageBar(
            pageLabel = ThreadPageLabels.pageIndicator(
                actualPage = displayPage,
                totalPages = totalPages,
            ),
            hasPrevious = hasPrevious,
            hasNext = hasNext,
            onPrevious = { onPageSelected(displayPage - 1) },
            onNext = { onPageSelected(displayPage + 1) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForumTopBar(
    forum: Forum,
    parent: Forum?,
    subForums: List<Forum>,
    isFavorite: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenSubForum: (Forum) -> Unit,
    onRefresh: () -> Unit,
    onEditQuery: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }

    ReaderTopBar(title = forum.name, onBack = onBack) {
        ReaderIconButton(R.drawable.ic_reader_search, "搜索与筛选帖子", onEditQuery)
        ReaderBookmarkButton(bookmarked = isFavorite, onToggle = onToggleFavorite)
        Box {
            ReaderIconButton(R.drawable.ic_reader_more, "更多", { menuOpen = true })
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                if (parent != null) {
                    DropdownMenuItem(
                        text = { Text("返回上级：${parent.name}") },
                        onClick = {
                            menuOpen = false
                            onBack()
                        },
                    )
                }
                if (subForums.isNotEmpty()) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "子版",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        onClick = {},
                        enabled = false,
                    )
                    subForums.forEach { sub ->
                        DropdownMenuItem(
                            text = { Text(sub.name) },
                            onClick = {
                                menuOpen = false
                                onOpenSubForum(sub)
                            },
                        )
                    }
                    HorizontalDivider()
                }
                DropdownMenuItem(
                    text = { Text("刷新") },
                    onClick = {
                        menuOpen = false
                        onRefresh()
                    },
                )
                DropdownMenuItem(
                    text = { Text("全部板块") },
                    onClick = {
                        menuOpen = false
                        onHome()
                    },
                )
            }
        }
    }
}

@Composable
private fun ThreadRow(
    thread: ThreadSummary,
    loadThumbnails: (suspend (Long) -> List<String>)?,
    thumbnailRefresh: Int,
    cachedThumbnails: ((Long) -> List<String>?)?,
    onClick: () -> Unit,
) {
    var thumbnails by remember(thread.tid, cachedThumbnails) {
        mutableStateOf(cachedThumbnails?.invoke(thread.tid).orEmpty())
    }
    LaunchedEffect(thread.tid, loadThumbnails, thumbnailRefresh) {
        if (loadThumbnails != null) thumbnails = loadThumbnails(thread.tid)
    }

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                if (thread.isPinned) {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        shape = MaterialTheme.shapes.small,
                    ) {
                        Text(
                            text = "置顶",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.size(6.dp))
                }
                Text(
                    text = thread.title.ifBlank { "（无标题）" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            key(thumbnailRefresh) { ThreadThumbnails(thumbnails) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = thread.authorName.ifBlank { "未知作者" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${thread.replyCount} 回复",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ThreadThumbnails(urls: List<String>) {
    if (urls.isEmpty()) return

    var failedUrls by remember(urls) { mutableStateOf(emptySet<String>()) }
    val visibleUrls = urls.filterNot { it in failedUrls }
    if (visibleUrls.isEmpty()) return

    val context = LocalContext.current
    val imageLoader = remember(context) { ReaderImageLoader.get(context) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        visibleUrls.forEach { url ->
            key(url) {
                val size = if (visibleUrls.size == 1) {
                    Modifier.widthIn(max = 208.dp).fillMaxWidth().aspectRatio(1.6f)
                } else {
                    Modifier.weight(1f, fill = false).widthIn(max = 96.dp).aspectRatio(1f)
                }
                val request = remember(context, url) {
                    ImageRequest.Builder(context).data(url).crossfade(false).build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = "首楼缩略图",
                    imageLoader = imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = size.clip(MaterialTheme.shapes.small),
                    onError = { failedUrls = failedUrls + url },
                )
            }
        }
    }
}

@Composable
private fun ForumPageBar(
    pageLabel: String,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                enabled = hasPrevious,
                onClick = onPrevious,
            ) {
                Text("上一页")
            }
            Text(
                text = pageLabel,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                enabled = hasNext,
                onClick = onNext,
            ) {
                Text("下一页")
            }
        }
    }
}

private val previewForum = Forum(
    fid = 7,
    name = "艾泽拉斯议事厅",
    group = "魔兽世界",
    category = "游戏",
    subForums = listOf(
        Forum(fid = 101, name = "前瞻资讯"),
        Forum(fid = 102, name = "职业讨论"),
    ),
)

private val previewThreads = listOf(
    ThreadSummary(
        tid = 47288722L,
        fid = 7,
        title = "关于新版本的一些讨论和整理",
        authorId = 1L,
        authorName = "reader",
        replyCount = 129100,
        isPinned = true,
    ),
    ThreadSummary(
        tid = 37678803L,
        fid = 7,
        title = "一个普通玩家的日常记录",
        authorId = 2L,
        authorName = "another-reader",
        replyCount = 205766,
    ),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ForumScreenPreview() {
    NGAReaderTheme {
        ForumScreen(
            forum = previewForum,
            parent = null,
            content = ForumPage(
                forum = previewForum,
                page = 1,
                totalPages = 6455,
                threads = previewThreads,
            ),
            page = 1,
            loading = false,
            error = null,
            isFavorite = true,
            onBack = {},
            onHome = {},
            onToggleFavorite = {},
            onOpenSubForum = {},
            onRetry = {},
            onOpenThread = {},
            onPageSelected = {},
            listState = remember { LazyListState() },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
