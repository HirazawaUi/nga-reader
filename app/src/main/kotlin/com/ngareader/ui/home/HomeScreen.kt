package com.ngareader.ui.home

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ngareader.R
import com.ngareader.core.model.Forum
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.UserIdentity
import com.ngareader.data.prefs.LastForum
import com.ngareader.ui.ReaderNavigation
import com.ngareader.ui.ReaderTab
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import com.ngareader.ui.common.ReaderErrorBanner
import com.ngareader.ui.common.ReaderIconButton
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.ReaderLoadingBar
import com.ngareader.ui.common.ReaderTopBar
import com.ngareader.ui.common.userMessage
import com.ngareader.ui.theme.NGAReaderTheme

@Composable
fun HomeScreen(
    identity: UserIdentity?,
    forums: List<Forum>,
    favorites: List<Forum>,
    lastForum: LastForum?,
    loading: Boolean,
    error: NgaError?,
    query: String,
    catalogState: LazyGridState,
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
    val categories = remember(forums) { buildHomeCatalog(forums) }
    val favoriteIds = remember(favorites) { favorites.mapTo(mutableSetOf()) { it.fid } }
    val last = remember(forums, favorites, lastForum) {
        lastForum?.let { saved ->
            val known = forums.firstOrNull { it.fid == saved.fid }
                ?: favorites.firstOrNull { it.fid == saved.fid }
            known?.copy(stid = known.stid ?: saved.stid)
                ?: Forum(saved.fid, "版面 ${saved.fid}", stid = saved.stid)
        }
    }
    var categoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var groupName by rememberSaveable { mutableStateOf<String?>(null) }
    var categoryPickerOpen by rememberSaveable { mutableStateOf(false) }
    val category = categories.firstOrNull { it.name == categoryName } ?: categories.firstOrNull()
    val selectedGroup = category?.groups?.firstOrNull { it.name == groupName && category.name == categoryName }
    val groups = selectedGroup?.let(::listOf) ?: category?.groups.orEmpty()
    val shortcutsCount = (if (last != null) 1 else 0) + (if (favorites.isNotEmpty()) 1 else 0)
    val columns = GridCells.Adaptive(152.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))

    val searching = query.isNotBlank()
    val searchResults = remember(forums, favorites, query) { searchHomeForums(forums, favorites, query) }
    val searchState = rememberLazyGridState()
    var searchActive by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    fun updateQuery(value: String) {
        searchState.requestScrollToItem(0)
        onQueryChange(value)
    }
    fun closeSearch() {
        focusManager.clearFocus()
        searchActive = false
        if (query.isNotEmpty()) updateQuery("")
    }
    fun openBoard(forum: Forum) {
        focusManager.clearFocus()
        onOpenBoard(forum, 1, 0)
    }
    fun chooseCategory(name: String) {
        categoryPickerOpen = false
        if (category?.name != name) {
            categoryName = name
            groupName = null
        }
        catalogState.requestScrollToItem(shortcutsCount)
    }
    BackHandler(enabled = searchActive, onBack = ::closeSearch)

    Column(modifier = modifier.fillMaxSize()) {
        HomeTopBar(identity, guest, onOpenProfile, onOpenGuestWeb, onRetry, onLogout)
        BoardSearch(query, searchActive, { searchActive = true }, ::updateQuery, ::closeSearch)

        val hasDirectory = if (searching) forums.isNotEmpty() || searchResults.isNotEmpty() else categories.isNotEmpty()
        if (loading && hasDirectory) ReaderLoadingBar()
        if (error != null && hasDirectory) {
            ReaderErrorBanner("板块列表加载失败：${error.userMessage()}", onRetry)
        }

        if (searching) {
            if (searchResults.isEmpty()) {
                when {
                    loading && forums.isEmpty() -> ReaderLoading("正在加载板块…", Modifier.weight(1f))
                    error != null && forums.isEmpty() ->
                        ReaderError("板块列表加载失败：${error.userMessage()}", onRetry, Modifier.weight(1f))
                    else -> ReaderEmpty("没有匹配的版面", Modifier.weight(1f), "清除搜索") { updateQuery("") }
                }
            } else {
                LazyVerticalGrid(
                    columns = columns,
                    state = searchState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        BoardSectionTitle("搜索结果", "${searchResults.size} 个版面")
                    }
                    items(searchResults, key = { it.fid }) { forum ->
                        HomeForumTile(
                            forum = forum,
                            isFavorite = forum.fid in favoriteIds,
                            showLocation = true,
                            onClick = { openBoard(forum) },
                            onToggleFavorite = { onToggleFavorite(forum) },
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = columns,
                state = catalogState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (last != null && lastForum != null) {
                    item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                        ContinueReadingCard(last, lastForum.page.coerceAtLeast(1)) {
                            focusManager.clearFocus()
                            onOpenBoard(last, lastForum.page.coerceAtLeast(1), lastForum.scrollIndex.coerceAtLeast(0))
                        }
                    }
                }
                if (favorites.isNotEmpty()) {
                    item(key = "favorites", span = { GridItemSpan(maxLineSpan) }) {
                        FavoriteBoardShortcuts(favorites, ::openBoard, onToggleFavorite)
                    }
                }
                if (category != null) {
                    stickyHeader(key = "directory") {
                        BoardDirectoryHeader(
                            categories = categories,
                            category = category,
                            selectedGroup = selectedGroup?.name,
                            onSelectCategory = ::chooseCategory,
                            onOpenCategoryPicker = { categoryPickerOpen = true },
                            onSelectGroup = { name ->
                                categoryName = category.name
                                groupName = name
                                catalogState.requestScrollToItem(shortcutsCount)
                            },
                        )
                    }
                    groups.forEach { group ->
                        if (groups.size > 1) {
                            item(key = "group:${category.name}:${group.name}", span = { GridItemSpan(maxLineSpan) }) {
                                BoardSectionTitle(group.name)
                            }
                        }
                        items(group.forums, key = { it.fid }) { forum ->
                            HomeForumTile(
                                forum = forum,
                                isFavorite = forum.fid in favoriteIds,
                                onClick = { openBoard(forum) },
                                onToggleFavorite = { onToggleFavorite(forum) },
                            )
                        }
                    }
                } else {
                    item(key = "empty-directory", span = { GridItemSpan(maxLineSpan) }) {
                        val status = Modifier.heightIn(min = 180.dp)
                        when {
                            loading -> ReaderLoading("正在加载板块…", status)
                            error != null -> ReaderError("板块列表加载失败：${error.userMessage()}", onRetry, status)
                            else -> ReaderEmpty("没有可用版面", status, "重新加载", onRetry)
                        }
                    }
                }
            }
        }
    }
    if (categoryPickerOpen && category != null && !searching) {
        BoardCategoryPicker(categories, category.name, ::chooseCategory) { categoryPickerOpen = false }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    identity: UserIdentity?,
    guest: Boolean,
    onOpenProfile: () -> Unit,
    onOpenGuestWeb: () -> Unit,
    onRetry: () -> Unit,
    onLogout: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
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
}

private val previewForums = listOf(
    Forum(-7, "网事杂谈", "综合讨论", "网事杂谈"),
    Forum(101, "大漩涡", "综合讨论", "网事杂谈"),
    Forum(102, "视听娱乐", "综合讨论", "网事杂谈"),
    Forum(103, "读书版", "综合讨论", "网事杂谈"),
    Forum(104, "美食厨房", "生活兴趣", "网事杂谈"),
    Forum(105, "运动健身", "生活兴趣", "网事杂谈"),
    Forum(7, "艾泽拉斯议事厅", "魔兽世界", "魔兽世界"),
    Forum(202, "前瞻资讯", "魔兽世界", "魔兽世界"),
    Forum(-447601, "二次元国家地理", "特约专区", "特约专区"),
    Forum(301, "手游综合讨论", "手游综合", "手机游戏"),
    Forum(401, "主机游戏", "传统游戏", "传统游戏"),
    Forum(501, "网络游戏综合讨论", "网络游戏", "网络游戏"),
    Forum(601, "社区公告", "社区管理", "社区事务"),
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
                    favorites = listOf(previewForums[6], previewForums[0], previewForums[8]),
                    lastForum = LastForum(fid = 7, page = 3, scrollIndex = 0),
                    loading = false,
                    error = null,
                    query = "",
                    catalogState = rememberLazyGridState(),
                    onQueryChange = {},
                    onToggleFavorite = {},
                    onOpenBoard = { _, _, _ -> },
                    onRetry = {},
                    onLogout = {},
                )
            }
        }
    }
}
