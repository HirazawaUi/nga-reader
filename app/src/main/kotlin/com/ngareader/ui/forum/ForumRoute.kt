package com.ngareader.ui.forum

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ngareader.core.model.Forum
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.ForumSort
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.ThreadSummary
import com.ngareader.data.nga.addForumFilters
import com.ngareader.data.prefs.LastForum
import com.ngareader.di.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ForumRoute(
    container: AppContainer,
    thumbnails: ThreadThumbnailLoader,
    forum: Forum,
    parent: Forum?,
    page: Int,
    scrollIndex: Int,
    visible: Boolean,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onOpenSubForum: (Forum) -> Unit,
    onOpenThread: (ThreadSummary) -> Unit,
    onPageChange: (Int) -> Unit,
    onScrollChange: (Int) -> Unit,
    onStidResolved: (Int) -> Unit,
    onOpenGuestWeb: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val prefs = container.preferences
    val signedIn = (container.sessionProvider.uid() ?: 0L) > 0L
    var appliedQuery by rememberSaveable(forum.fid, stateSaver = ForumQuerySaver) {
        mutableStateOf(ForumQuery())
    }
    var queryOpen by rememberSaveable(forum.fid) { mutableStateOf(false) }
    val query = appliedQuery
    val favorites by container.forumFavorites.favorites.collectAsStateWithLifecycle()
    var activeStid by remember(forum.fid) { mutableStateOf(forum.stid) }
    var content by remember(forum.fid) { mutableStateOf<ForumPage?>(null) }
    var loading by remember(forum.fid) { mutableStateOf(true) }
    var error by remember(forum.fid) { mutableStateOf<NgaError?>(null) }
    var retry by remember(forum.fid) { mutableIntStateOf(0) }
    var pendingScrollIndex by remember(forum.fid) { mutableStateOf(scrollIndex.takeIf { it >= 0 }) }
    val listState = remember(forum.fid) {
        LazyListState(
            cacheWindow = LazyLayoutCacheWindow(aheadFraction = 0.4f, behindFraction = 0.35f),
            firstVisibleItemIndex = scrollIndex.coerceAtLeast(0),
        )
    }
    val scope = rememberCoroutineScope()
    val boardVisible = rememberUpdatedState(visible)
    val cachedThumbnails = remember(thumbnails) { thumbnails::cached }
    val loadThumbnails: suspend (Long) -> List<String> = remember(thumbnails, listState, boardVisible) {
        { tid ->
            val visibleAtRest = snapshotFlow {
                boardVisible.value && !listState.isScrollInProgress &&
                    listState.layoutInfo.visibleItemsInfo.any { it.key == tid }
            }
            visibleAtRest.first { it }
            val urls = thumbnails.load(tid)
            visibleAtRest.first { it }
            urls
        }
    }
    val isFavorite = favorites.any { it.fid == forum.fid }

    suspend fun saveReadingPosition(page: Int, index: Int, stid: Int?) {
        if (signedIn && query == ForumQuery()) {
            prefs.saveLastForum(LastForum(forum.fid, page, index, stid))
        }
    }

    LaunchedEffect(forum.stid) {
        val stid = forum.stid
        if (stid != null && stid > 0) activeStid = stid
    }

    val loadPage = visible || content != null
    LaunchedEffect(forum.fid, page, retry, query, loadPage) {
        if (!loadPage) return@LaunchedEffect
        loading = true
        error = null
        when (
            val result = container.ngaApi.forumThreads(
                fid = forum.fid,
                page = page,
                stid = activeStid,
                query = query,
            )
        ) {
            is NgaResult.Success -> {
                content = result.value
                loading = false
                val actualPage = result.value.page.coerceAtLeast(1)
                val actualStid = result.value.forum?.stid?.takeIf { it > 0 }
                if (actualStid != null && actualStid != activeStid) {
                    activeStid = actualStid
                    onStidResolved(actualStid)
                }
                if (actualPage != page) onPageChange(actualPage)
                val index = pendingScrollIndex ?: listState.firstVisibleItemIndex
                saveReadingPosition(actualPage, index, actualStid ?: activeStid)
            }

            is NgaResult.Failure -> {
                error = result.error
                loading = false
                if (signedIn && result.error is NgaError.Unauthorized) {
                    scope.launch { container.authRepository.refreshIdentity() }
                }
            }
        }
    }

    LaunchedEffect(content, forum.fid, visible) {
        if (!visible) return@LaunchedEffect
        val loaded = content ?: return@LaunchedEffect
        val index = pendingScrollIndex ?: return@LaunchedEffect
        listState.scrollToItem(index.coerceAtMost(loaded.threads.lastIndex.coerceAtLeast(0)))
        pendingScrollIndex = null
    }

    LaunchedEffect(listState, forum.fid, visible, query) {
        if (!visible) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .collectLatest { index ->
                delay(250)
                if (pendingScrollIndex != null) return@collectLatest
                onScrollChange(index)
                val visible = content ?: return@collectLatest
                saveReadingPosition(visible.page, index, activeStid)
            }
    }

    fun goToPage(target: Int) {
        if (target < 1 || target == page) return
        pendingScrollIndex = 0
        onPageChange(target)
    }

    fun openThread(thread: ThreadSummary) {
        val savedPage = content?.page ?: page
        val savedScroll = listState.firstVisibleItemIndex
        val savedStid = activeStid
        onScrollChange(savedScroll)
        scope.launch {
            saveReadingPosition(savedPage, savedScroll, savedStid)
        }
        onOpenThread(thread)
    }

    fun toggleFavorite() {
        scope.launch { container.forumFavorites.toggle(forum) }
    }

    if (!visible && content == null) return
    BackHandler(enabled = visible, onBack = onBack)

    // Move the retained list offscreen while a detail screen covers it.
    val boardLayer = modifier.graphicsLayer {
        translationY = if (boardVisible.value) 0f else size.height * 2f
    }
    val boardModifier = if (visible) boardLayer else boardLayer
        .focusProperties { canFocus = false }
        .clearAndSetSemantics { hideFromAccessibility() }
    Box(modifier = boardModifier) {
        ForumScreen(
            forum = forum,
            parent = parent,
            content = content,
            page = page,
            loading = loading,
            error = error,
            isFavorite = isFavorite,
            onBack = onBack,
            onHome = onHome,
            onToggleFavorite = ::toggleFavorite,
            onOpenSubForum = onOpenSubForum,
            onRetry = {
                thumbnails.invalidate(content?.threads.orEmpty().map { it.tid })
                loading = true
                retry++
            },
            onOpenThread = ::openThread,
            onPageSelected = ::goToPage,
            listState = listState,
            query = query,
            loadThumbnails = loadThumbnails.takeUnless { loading || error != null },
            cachedThumbnails = cachedThumbnails,
            thumbnailRefresh = retry,
            onEditQuery = { queryOpen = true },
            onOpenGuestWeb = onOpenGuestWeb?.let { open ->
                {
                    val url = "https://bbs.nga.cn/thread.php".toHttpUrl().newBuilder()
                        .addQueryParameter(if (activeStid != null) "stid" else "fid", (activeStid ?: forum.fid).toString())
                        .addQueryParameter("page", page.toString())
                    url.addForumFilters(query)
                    open(url.build().toString())
                }
            },
        )
    }
    if (visible && queryOpen) {
        ForumQueryDialog(query, onDismiss = { queryOpen = false }) { next ->
            queryOpen = false
            if (next != query) {
                appliedQuery = next
                pendingScrollIndex = 0
                content = null
                error = null
                loading = true
                onPageChange(1)
                onScrollChange(0)
            }
        }
    }
}

private val ForumQuerySaver = listSaver<ForumQuery, Any>(
    save = { query -> listOf(query.keyword, query.searchContent, query.featuredOnly, query.sort.name) },
    restore = { saved ->
        ForumQuery(
            keyword = saved[0] as String,
            searchContent = saved[1] as Boolean,
            featuredOnly = saved[2] as Boolean,
            sort = ForumSort.valueOf(saved[3] as String),
        )
    },
)
