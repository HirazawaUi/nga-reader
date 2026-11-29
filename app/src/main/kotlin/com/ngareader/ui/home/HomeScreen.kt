package com.ngareader.ui.home

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ngareader.R
import com.ngareader.core.model.Forum
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.UserIdentity
import com.ngareader.data.prefs.LastForum
import com.ngareader.ui.ReaderNavigation
import com.ngareader.ui.ReaderTab
import com.ngareader.ui.common.ReaderBookmarkButton
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import com.ngareader.ui.common.ReaderErrorBanner
import com.ngareader.ui.common.ReaderIcon
import com.ngareader.ui.common.ReaderIconButton
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.ReaderLoadingBar
import com.ngareader.ui.common.ReaderTopBar
import com.ngareader.ui.common.userMessage
import com.ngareader.ui.theme.NGAReaderTheme

/**
 * Home catalog.
 *
 * This is the app's only "everything" screen: favorites and the complete
 * category → group → forum catalog are visible before opening a board. A board
 * screen no longer repeats these lists in its header, which keeps the reading area
 * as large as possible.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    identity: UserIdentity?,
    forums: List<Forum>,
    favorites: List<Forum>,
    lastForum: LastForum?,
    loading: Boolean,
    error: NgaError?,
    query: String,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onToggleFavorite: (Forum) -> Unit,
    onOpenBoard: (Forum, Int, Int) -> Unit,
    onRetry: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenProfile: () -> Unit = {},
    guest: Boolean = false,
    onOpenGuestWeb: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    val rows = remember(forums, favorites, query) {
        buildHomeRows(forums = forums, favorites = favorites, query = query)
    }
    val last = remember(forums, favorites, lastForum) {
        lastForum?.let { saved ->
            val known = forums.firstOrNull { it.fid == saved.fid }
                ?: favorites.firstOrNull { it.fid == saved.fid }
            known?.copy(stid = known.stid ?: saved.stid)
                ?: Forum(
                    fid = saved.fid,
                    name = "版面 ${saved.fid}",
                    stid = saved.stid,
                )
        }
    }

    var searchActive by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    fun closeSearch() {
        focusManager.clearFocus()
        searchActive = false
        if (query.isNotEmpty()) onQueryChange("")
    }
    BackHandler(enabled = searchActive, onBack = ::closeSearch)

    Column(modifier = modifier.fillMaxSize()) {
        ReaderTopBar("NGA Reader") {
            Box {
                ReaderIconButton(R.drawable.ic_reader_more, "更多", { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (guest) "登录 NGA"
                                else identity?.username?.let { "个人中心 · $it" } ?: "个人中心",
                            )
                        },
                        onClick = {
                            menuOpen = false
                            if (guest) onLogout() else onOpenProfile()
                        },
                    )
                    if (guest) {
                        DropdownMenuItem(
                            text = { Text("游客网页浏览") },
                            onClick = {
                                menuOpen = false
                                onOpenGuestWeb()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("刷新板块") },
                        onClick = {
                            menuOpen = false
                            onRetry()
                        },
                    )
                    if (!guest) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("退出登录") },
                            onClick = {
                                menuOpen = false
                                onLogout()
                            },
                        )
                    }
                }
            }
        }

        BoardSearch(
            query = query,
            active = searchActive,
            onActivate = { searchActive = true },
            onQueryChange = onQueryChange,
            onClose = ::closeSearch,
        )

        if (loading && forums.isNotEmpty()) {
            ReaderLoadingBar()
        }

        if (error != null && forums.isNotEmpty()) {
            ReaderErrorBanner(
                message = "板块列表加载失败：${error.userMessage()}",
                onRetry = onRetry,
            )
        }

        Box(modifier = Modifier.weight(1f)) {
            when {
                loading && forums.isEmpty() -> {
                    ReaderLoading("正在加载全部板块…")
                }

                error != null && forums.isEmpty() -> {
                    ReaderError(
                        message = "板块列表加载失败：${error.userMessage()}",
                        onRetry = onRetry,
                    )
                }

                forums.isEmpty() -> {
                    ReaderEmpty(
                        message = "没有可用版面",
                        actionLabel = "重新加载",
                        onAction = onRetry,
                    )
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (query.isBlank() && last != null && lastForum != null) {
                            item {
                                ContinueReadingCard(
                                    forum = last,
                                    page = lastForum.page.coerceAtLeast(1),
                                    onClick = {
                                        onOpenBoard(
                                            last,
                                            lastForum.page.coerceAtLeast(1),
                                            lastForum.scrollIndex.coerceAtLeast(0),
                                        )
                                    },
                                )
                            }
                        }

                        if (rows.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "没有匹配的版面",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                    TextButton(onClick = { onQueryChange("") }) {
                                        Text("清除搜索")
                                    }
                                }
                            }
                        } else {
                            items(rows) { row ->
                                when (row) {
                                    is HomeRow.SectionHeader -> HomeSectionHeader(
                                        title = row.title,
                                        subtitle = row.subtitle,
                                    )

                                    is HomeRow.CategoryHeader -> HomeCategoryHeader(row.title)

                                    is HomeRow.GroupHeader -> HomeGroupHeader(row.title)

                                    is HomeRow.ForumItem -> HomeForumRow(
                                        forum = row.forum,
                                        isFavorite = row.isFavorite,
                                        onClick = { onOpenBoard(row.forum, 1, 0) },
                                        onToggleFavorite = { onToggleFavorite(row.forum) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingCard(
    forum: Forum,
    page: Int,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("继续阅读", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = forum.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("第 $page 页", style = MaterialTheme.typography.bodySmall)
            }
            ReaderIcon(R.drawable.ic_reader_forward)
        }
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    subtitle: String?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun HomeCategoryHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@Composable
private fun HomeGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun HomeForumRow(
    forum: Forum,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = forum.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val detail = listOfNotNull(
                    forum.group?.takeIf { it.isNotBlank() },
                    forum.category?.takeIf { it.isNotBlank() },
                    forum.stid?.takeIf { it > 0 }?.let { "合集 $it" },
                ).distinct().joinToString(" · ")
                if (detail.isNotBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ReaderBookmarkButton(bookmarked = isFavorite, onToggle = onToggleFavorite)
        }
    }
}

private val previewForums = listOf(
    Forum(
        fid = 7,
        name = "艾泽拉斯议事厅",
        group = "魔兽世界",
        category = "游戏",
    ),
    Forum(
        fid = -7,
        name = "网事杂谈",
        group = "网事杂谈",
        category = "生活",
    ),
    Forum(
        fid = -447601,
        name = "二次元国家地理",
        group = "二次元",
        category = "动漫",
    ),
)

@Preview(name = "手机", showBackground = true, widthDp = 393, heightDp = 800, locale = "zh-rCN")
@Preview(
    name = "宽屏深色", showBackground = true, widthDp = 960, heightDp = 720,
    locale = "zh-rCN", uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun HomeScreenPreview() {
    NGAReaderTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            ReaderNavigation(selected = ReaderTab.Boards, onSelect = {}) {
                HomeScreen(
                    identity = UserIdentity(uid = 1L, username = "reader"),
                    forums = previewForums,
                    favorites = listOf(previewForums.first()),
                    lastForum = LastForum(
                        fid = previewForums.first().fid,
                        page = 3,
                        scrollIndex = 0,
                    ),
                    loading = false,
                    error = null,
                    query = "",
                    listState = remember { LazyListState() },
                    onQueryChange = {},
                    onToggleFavorite = {},
                    onOpenBoard = { _, _, _ -> },
                    onRetry = {},
                    onLogout = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
