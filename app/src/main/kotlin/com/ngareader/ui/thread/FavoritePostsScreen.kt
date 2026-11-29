package com.ngareader.ui.thread

import android.widget.Toast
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ngareader.R
import com.ngareader.data.prefs.FavoritePost
import com.ngareader.data.prefs.PostFavorites
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderIconButton
import com.ngareader.ui.common.ReaderTopBar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritePostsScreen(
    favorites: PostFavorites,
    uid: Long,
    onBack: (() -> Unit)?,
    onOpenPost: (FavoritePost) -> Unit,
    onOpenCloud: (() -> Unit)?,
    onUpload: ((FavoritePost) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val posts by remember(favorites, uid) { favorites.observe(uid) }.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (onBack != null) BackHandler(onBack = onBack)
    Column(modifier.fillMaxSize()) {
        ReaderTopBar("本地收藏", onBack) {
            if (onOpenCloud != null) TextButton(onClick = onOpenCloud) { Text("NGA 收藏") }
        }
        if (posts.isEmpty()) {
            Box(Modifier.weight(1f)) { ReaderEmpty("还没有收藏的发言") }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(posts, key = { it.link.url }) { post ->
                    var menu by remember { mutableStateOf(false) }
                    Card(
                        onClick = { onOpenPost(post) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    post.threadTitle.ifBlank { "帖子 ${post.link.tid}" },
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    listOf(post.authorName.ifBlank { "未知用户" }, post.location)
                                        .filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Box {
                                ReaderIconButton(R.drawable.ic_reader_more, "收藏操作", { menu = true })
                                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                                    if (onUpload != null) DropdownMenuItem(
                                        text = { Text("同步到 NGA") },
                                        onClick = {
                                            menu = false
                                            onUpload(post)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("取消本地收藏") },
                                        onClick = {
                                            menu = false
                                            scope.launch {
                                                if (!favorites.setFavorite(uid, post, favorite = false)) {
                                                    Toast.makeText(context, "收藏更新失败，请重试", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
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
