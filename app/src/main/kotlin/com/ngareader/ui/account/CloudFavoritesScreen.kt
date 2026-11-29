package com.ngareader.ui.account

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ngareader.R
import com.ngareader.ui.common.ReaderIconButton
import com.ngareader.core.model.FavoriteFolders
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.nga.NgaApi
import com.ngareader.data.prefs.FavoritePost
import com.ngareader.data.prefs.PostLink
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.userMessage
import kotlinx.coroutines.launch

@Composable
internal fun CloudFavoritesScreen(
    api: NgaApi,
    onBack: () -> Unit,
    onOpen: (ThreadTarget, String) -> Unit,
    addTarget: ThreadTarget?,
    saveLocally: suspend (FavoritePost) -> Boolean,
    modifier: Modifier = Modifier,
) {
    var selectedFolder by rememberSaveable { mutableStateOf<Int?>(null) }
    var folderName by rememberSaveable { mutableStateOf("") }
    var folderPage by rememberSaveable { mutableIntStateOf(1) }
    var topicPage by rememberSaveable { mutableIntStateOf(1) }
    var refresh by remember { mutableIntStateOf(0) }
    var result by remember(folderPage, refresh) { mutableStateOf<NgaResult<FavoriteFolders>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<ThreadTarget, Int>?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val currentFolder = selectedFolder

    fun back() {
        if (busy) return
        if (selectedFolder != null) selectedFolder = null else onBack()
    }

    fun update(folder: Int, target: ThreadTarget, add: Boolean, page: Int) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                when (val update = api.updateFavorite(folder, target, add, page)) {
                    is NgaResult.Success -> {
                        Toast.makeText(context, if (add) "已收藏到 NGA" else "已从 NGA 移除", Toast.LENGTH_SHORT).show()
                        if (add) onBack() else refresh++
                    }
                    is NgaResult.Failure -> {
                        val message = if (update.error is NgaError.Parse || update.error is NgaError.Network ||
                            update.error is NgaError.Timeout
                        ) "NGA 尚未确认收藏更新，请刷新收藏夹核对" else update.error.userMessage()
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    BackHandler { back() }
    LaunchedEffect(currentFolder, folderPage, refresh) {
        if (currentFolder == null) result = api.favoriteFolders(folderPage)
    }
    Column(modifier.fillMaxSize()) {
        AccountToolbar(
            title = if (addTarget != null) "收藏到 NGA" else folderName.takeIf { currentFolder != null } ?: "NGA 收藏",
            onBack = ::back,
        ) {
            if (!busy) TextButton(onClick = { refresh++ }) { Text("刷新") }
        }

        if (currentFolder != null) {
            PagedTopicList(
                requestKey = "folder:$currentFolder",
                page = topicPage,
                onPageChange = { topicPage = it },
                emptyMessage = "收藏夹为空",
                loadPage = { api.favoriteTopics(currentFolder, it) },
                onOpen = onOpen,
                modifier = Modifier.weight(1f),
                refresh = refresh,
                endAction = { topic, page ->
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        ReaderIconButton(R.drawable.ic_reader_more, "收藏操作", { menu = true }, enabled = !busy)
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text("保存到本地") },
                                onClick = {
                                    menu = false
                                    scope.launch {
                                        val post = FavoritePost(PostLink(topic.tid, topic.pid), topic.title, topic.authorName)
                                        val saved = saveLocally(post)
                                        Toast.makeText(context, if (saved) "已保存到本地" else "本地保存失败", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("从 NGA 移除") },
                                onClick = {
                                    menu = false
                                    confirm = ThreadTarget(topic.tid, topic.pid) to page
                                },
                            )
                        }
                    }
                },
            )
        } else {
            val current = result
            Box(Modifier.weight(1f)) {
                when (current) {
                    null -> ReaderLoading("正在获取 NGA 收藏夹…")
                    is NgaResult.Failure -> ReaderError(current.error.userMessage(), onRetry = { refresh++ })
                    is NgaResult.Success -> if (busy) {
                        ReaderLoading("正在保存到 NGA…")
                    } else if (current.value.folders.isEmpty()) {
                        ReaderEmpty("没有可用的 NGA 收藏夹")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(current.value.folders.distinctBy { it.id }, key = { it.id }) { folder ->
                                AccountListRow(folder.name, "${folder.count} 项", onClick = {
                                    if (addTarget != null) {
                                        update(folder.id, addTarget, add = true, page = 1)
                                    } else {
                                        selectedFolder = folder.id
                                        folderName = folder.name
                                        topicPage = 1
                                    }
                                })
                            }
                        }
                    }
                }
            }
            if (!busy && current is NgaResult.Success && (folderPage > 1 || current.value.hasMore)) {
                AccountPageBar(
                    label = "第 $folderPage 页",
                    previous = if (folderPage > 1) { { folderPage-- } } else null,
                    next = if (current.value.hasMore) { { folderPage++ } } else null,
                )
            }
        }
    }

    val removal = confirm
    if (removal != null && currentFolder != null) {
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("从 NGA 收藏移除？") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    update(currentFolder, removal.first, add = false, page = removal.second)
                }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}
