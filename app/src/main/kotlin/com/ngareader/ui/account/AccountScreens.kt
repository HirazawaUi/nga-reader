package com.ngareader.ui.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.ThreadSummary
import com.ngareader.core.model.ThreadTarget
import com.ngareader.core.model.UserIdentity
import com.ngareader.data.nga.NgaApi
import com.ngareader.data.nga.PagePolicy
import com.ngareader.data.prefs.ThreadHistory
import com.ngareader.data.prefs.ThreadVisit
import com.ngareader.ui.common.ReaderAvatar
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.ReaderTopBar
import com.ngareader.ui.common.userMessage
import com.ngareader.ui.thread.ThreadPageLabels
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AccountToolbar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    ReaderTopBar(title, onBack, actions = { actions() })
}

@Composable
internal fun HistoryScreen(
    history: ThreadHistory,
    uid: Long,
    onBack: (() -> Unit)?,
    onOpen: (ThreadVisit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visits by remember(history, uid) { history.observe(uid) }.collectAsStateWithLifecycle(null)
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    if (onBack != null) BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize()) {
        AccountToolbar("浏览历史", onBack)
        Box(Modifier.weight(1f)) {
            val entries = visits
            when {
                entries == null -> ReaderLoading("正在读取浏览历史…")
                entries.isEmpty() -> ReaderEmpty("读过的帖子会出现在这里")
                else -> LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.tid }) { visit ->
                        AccountListRow(
                            title = visit.title.ifBlank { "帖子 ${visit.tid}" },
                            detail = "第 ${visit.page} 页 · ${format.format(Date(visit.visitedAt))}",
                            onClick = { onOpen(visit) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuthorScreen(
    api: NgaApi,
    uid: Long,
    name: String,
    ownAccount: Boolean,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onBack: () -> Unit,
    onOpen: (ThreadTarget, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var profile by remember(uid) { mutableStateOf<NgaResult<UserIdentity>?>(null) }
    var page by rememberSaveable(uid) { mutableIntStateOf(1) }
    var tab by rememberSaveable(uid) { mutableIntStateOf(0) }
    var retry by remember { mutableIntStateOf(0) }

    LaunchedEffect(uid, retry) { profile = api.profile(uid) }
    val identity = profile?.getOrNull()
    val title = identity?.username ?: name.ifBlank { "UID $uid" }
    BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize()) {
        AccountToolbar(if (ownAccount) "个人中心" else "作者主页", onBack) {
            if (ownAccount) {
                TextButton(onClick = onOpenFavorites) { Text("收藏") }
                TextButton(onClick = onOpenHistory) { Text("历史") }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReaderAvatar(title, identity?.avatarUrl, 52.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text("UID $uid", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    identity?.signature?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (profile is NgaResult.Failure) TextButton(onClick = { retry++ }) { Text("重试资料") }
            }
        }
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(tab == 0, onClick = { if (tab != 0) { tab = 0; page = 1 } }, text = { Text("主题") })
            Tab(tab == 1, onClick = { if (tab != 1) { tab = 1; page = 1 } }, text = { Text("回复") })
        }
        key(tab) {
            PagedTopicList(
                requestKey = "$uid:$tab",
                page = page,
                onPageChange = { page = it },
                emptyMessage = if (tab == 0) "暂无可见主题" else "暂无可见回复",
                loadPage = { api.authorActivity(uid, it, tab == 1) },
                onOpen = onOpen,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun PagedTopicList(
    requestKey: String,
    page: Int,
    onPageChange: (Int) -> Unit,
    emptyMessage: String,
    loadPage: suspend (Int) -> NgaResult<ForumPage>,
    onOpen: (ThreadTarget, String) -> Unit,
    modifier: Modifier = Modifier,
    refresh: Int = 0,
    endAction: (@Composable (ThreadSummary, Int) -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    var result by remember(requestKey, page, refresh) { mutableStateOf<NgaResult<ForumPage>?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(requestKey, page, refresh, retry) {
        result = null
        result = loadPage(page)
    }
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            when (val current = result) {
                null -> ReaderLoading("正在加载…")
                is NgaResult.Failure -> ReaderError(current.error.userMessage(), onRetry = { retry++ })
                is NgaResult.Success -> if (current.value.threads.isEmpty()) {
                    ReaderEmpty(emptyMessage)
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(current.value.threads.distinctBy { it.tid to it.pid }, key = { "${it.tid}:${it.pid}" }) { topic ->
                            val detail = topic.excerpt.ifBlank { topic.authorName }
                            AccountListRow(
                                title = topic.title.ifBlank { "帖子 ${topic.tid}" },
                                detail = detail,
                                onClick = {
                                    onOpen(ThreadTarget(topic.tid, topic.pid, 1.takeIf { topic.pid == 0L }), topic.title)
                                },
                                endAction = { endAction?.invoke(topic, current.value.page) },
                            )
                        }
                    }
                }
            }
        }
        val visible = result?.getOrNull()
        if (visible != null && (visible.page > 1 || visible.threads.isNotEmpty())) {
            val canGoNext = visible.page < PagePolicy.MAX_PAGE &&
                (visible.totalPages?.let { visible.page < it } ?: visible.threads.isNotEmpty())
            AccountPageBar(
                label = ThreadPageLabels.pageIndicator(visible.page, visible.totalPages),
                previous = (visible.page - 1).takeIf { it >= 1 }?.let { previous ->
                    {
                        listState.requestScrollToItem(0)
                        onPageChange(previous)
                    }
                },
                next = if (canGoNext) {
                    {
                        listState.requestScrollToItem(0)
                        onPageChange(visible.page + 1)
                    }
                } else null,
            )
        }
    }
}

@Composable
internal fun AccountPageBar(label: String, previous: (() -> Unit)?, next: (() -> Unit)?) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { previous?.invoke() }, enabled = previous != null) { Text("上一页") }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(label) }
            TextButton(onClick = { next?.invoke() }, enabled = next != null) { Text("下一页") }
        }
    }
}

@Composable
internal fun AccountListRow(
    title: String,
    detail: String,
    onClick: () -> Unit,
    endAction: @Composable () -> Unit = {},
) {
    Card(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onClick).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail.isNotBlank()) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
                }
            }
            endAction()
        }
    }
}
