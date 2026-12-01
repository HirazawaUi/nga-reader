package com.ngareader.ui.thread

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.prefs.FavoritePost
import com.ngareader.data.prefs.LastThread
import com.ngareader.data.prefs.PostLink
import com.ngareader.di.AppContainer
import com.ngareader.ui.common.PageJump
import com.ngareader.ui.common.PageJumpValidation
import com.ngareader.ui.common.ReaderImageLoader
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.common.ReaderTopBar
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Composable
fun ThreadRoute(
    container: AppContainer,
    tid: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialTitle: String = "",
    target: ThreadTarget = ThreadTarget(tid),
    onOpenAuthor: (Long, String) -> Unit,
    onOpenReference: (ThreadTarget) -> Unit,
    onCloudFavorite: (ThreadTarget) -> Unit,
    onOpenGuestWeb: ((String) -> Unit)? = null,
) {
    val accountUid = container.sessionProvider.uid() ?: 0L
    val explicitTarget = target.pid > 0 || target.page != null
    val position by produceState<LastThread?>(
        initialValue = if (explicitTarget) LastThread(tid, target.page ?: 1, 0) else null,
        container, tid, accountUid, target,
    ) {
        if (!explicitTarget) {
            val visit = container.threadHistory.find(accountUid, tid)
            value = visit?.let { LastThread(tid, it.page, it.scrollIndex) }
                ?: container.preferences.lastThread.value?.takeIf { accountUid > 0 && it.tid == tid }
                ?: LastThread(tid, 1, 0)
        }
    }
    val saved = position
    if (saved == null) {
        BackHandler(onBack = onBack)
        ReaderLoading("正在打开帖子…", modifier = modifier)
    } else {
        ThreadReader(container, tid, onBack, modifier, initialTitle, target, saved, accountUid,
            onOpenAuthor, onOpenReference, onCloudFavorite, onOpenGuestWeb)
    }
}

/** The pager owns one latest-wins request for each page or author change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThreadReader(
    container: AppContainer,
    tid: Long,
    onBack: () -> Unit,
    modifier: Modifier,
    initialTitle: String,
    target: ThreadTarget,
    saved: LastThread,
    accountUid: Long,
    onOpenAuthor: (Long, String) -> Unit,
    onOpenReference: (ThreadTarget) -> Unit,
    onCloudFavorite: (ThreadTarget) -> Unit,
    onOpenGuestWeb: ((String) -> Unit)?,
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { ReaderImageLoader.get(context) }

    val initialPage = saved.page
    val initialScroll = saved.scrollIndex
    var locateTarget by rememberSaveable(tid, target.pid) { mutableStateOf(target.pid > 0L) }
    var resolvedTid by rememberSaveable(tid) { mutableLongStateOf(tid) }
    val activeTid = if (tid > 0L) tid else resolvedTid
    val favorites by remember(container, accountUid) {
        container.postFavorites.observe(accountUid)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val favoriteLinks = remember(favorites) { favorites.mapTo(hashSetOf()) { it.link } }

    var pager by rememberSaveable(tid, stateSaver = ThreadPagerStateSaver) {
        val allReplies = PageState(page = initialPage, scrollIndex = initialScroll)
        mutableStateOf(ThreadPagerState(allReplies = allReplies).beginRequest(initialPage))
    }
    var pendingScrollIndex by remember(tid) {
        val savedIndex = if (pager.active.requestedPage == pager.active.page) pager.active.scrollIndex else 0
        mutableStateOf(savedIndex.takeIf { it >= 0 })
    }
    var showJumpDialog by rememberSaveable { mutableStateOf(false) }
    var jumpText by rememberSaveable { mutableStateOf("") }
    var jumpError by rememberSaveable { mutableStateOf("") }

    val listState = rememberLazyListState()
    val appBar = TopAppBarDefaults.enterAlwaysScrollBehavior(rememberTopAppBarState())
    val scope = rememberCoroutineScope()
    val content = pager.content
    val displayPage = pager.active.displayedPage
    val totalPages = content?.totalPages
    val hasPrevious = content?.hasPreviousPage == true && !pager.isLoading
    val hasNext = !pager.isLoading && (content?.hasNextPage == true)
    val canJumpToLast = totalPages != null && totalPages > 0 && displayPage < totalPages

    LaunchedEffect(tid, pager.generation) {
        val generation = pager.generation
        val authorUid = pager.author?.uid
        val findingReply = locateTarget && authorUid == null
        val result = if (findingReply) container.ngaApi.reply(target)
        else container.ngaApi.thread(activeTid, pager.active.requestedPage, authorUid)
        if (generation != pager.generation) return@LaunchedEffect

        when (result) {
            is NgaResult.Success -> {
                val page = result.value
                if (tid == 0L) resolvedTid = page.tid
                val visiblePage = if (authorUid == null) page else page.withAuthorContributions(authorUid)
                val replyId = target.pid.takeIf { findingReply }
                val scrollIndex = visiblePage.scrollIndexAfterLoad(replyId, pendingScrollIndex)
                val loadedPager = pager.acceptSuccess(generation, visiblePage)
                if (scrollIndex != null) listState.requestScrollToItem(scrollIndex)

                pendingScrollIndex = null
                pager = if (scrollIndex != null) loadedPager.withScroll(scrollIndex) else loadedPager
                if (authorUid == null) {
                    container.threadHistory.recordReadingPosition(
                        accountUid, visiblePage, pager.active.scrollIndex, initialTitle,
                    )
                }
            }
            is NgaResult.Failure -> {
                pendingScrollIndex = null
                pager = pager.acceptFailure(generation, result.error)
                if (accountUid > 0 && result.error is NgaError.Unauthorized) container.authRepository.refreshIdentity()
            }
        }
    }

    LaunchedEffect(listState, tid) {
        snapshotFlow { pager.generation to listState.firstVisibleItemIndex }
            .collectLatest { (generation, index) ->
                delay(250)
                if (generation != pager.generation || pendingScrollIndex != null) return@collectLatest
                val visible = pager.content ?: return@collectLatest
                if (pager.active.scrollIndex == index) return@collectLatest
                pager = pager.withScroll(index)
                if (pager.author == null && !visible.standalone) {
                    container.threadHistory.recordReadingPosition(accountUid, visible, index, initialTitle)
                }
            }
    }

    fun requestPage(target: Int) {
        if (target < 1) return
        locateTarget = false
        appBar.state.heightOffset = 0f
        pendingScrollIndex = 0
        pager = pager.beginRequest(target)
    }

    fun selectAuthor(uid: Long, name: String) {
        if (uid <= 0 || pager.author?.uid == uid) return
        appBar.state.heightOffset = 0f
        pendingScrollIndex = 0
        pager = pager.withScroll(listState.firstVisibleItemIndex).selectAuthor(AuthorFilter(uid, name))
    }

    fun showAllReplies() {
        appBar.state.heightOffset = 0f
        val scrollIndex = pager.allReplies.scrollIndex
        pendingScrollIndex = scrollIndex
        if (pager.allReplies.content != null) listState.requestScrollToItem(scrollIndex)
        pager = pager.showAll()
    }

    fun retryTargetPage() {
        pendingScrollIndex = pager.active.scrollIndexForRetry
        pager = pager.retry()
    }

    fun closeThread() {
        if (pager.author != null) {
            showAllReplies()
            return
        }
        val visible = pager.content
        if (visible == null) {
            onBack()
            return
        }
        val position = listState.firstVisibleItemIndex
        scope.launch {
            container.threadHistory.recordReadingPosition(accountUid, visible, position, initialTitle)
            onBack()
        }
    }

    fun sharePost(link: PostLink) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, link.url)
        try {
            context.startActivity(Intent.createChooser(send, null))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "暂时无法打开分享面板", Toast.LENGTH_SHORT).show()
        }
    }

    val threadTitle = content?.title?.takeIf { it.isNotBlank() }
        ?: initialTitle.ifBlank { if (activeTid > 0L) "帖子 $activeTid" else "发言详情" }
    BackHandler { closeThread() }

    Column(modifier = modifier.fillMaxSize().nestedScroll(appBar.nestedScrollConnection)) {
        ReaderTopBar(title = threadTitle, onBack = ::closeThread, scrollBehavior = appBar)
        pager.author?.let { author ->
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "只看 ${author.name.ifBlank { "UID ${author.uid}" }}",
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = ::showAllReplies) { Text("查看全部") }
                }
            }
        }

        ThreadContent(
            pager = pager,
            tid = tid,
            targetPid = target.pid,
            locateTarget = locateTarget,
            imageLoader = imageLoader,
            listState = listState,
            onRetry = ::retryTargetPage,
            onOpenGuestWeb = onOpenGuestWeb,
            onOpenAuthor = onOpenAuthor,
            onOpenReference = onOpenReference,
            modifier = Modifier.weight(1f),
        ) { content, uid, name, pid, location ->
            val link = pid?.let { PostLink(content.tid, it) }
            val directPage = content.actualPage.takeIf { !content.authorOnly && !content.standalone }
            val isFavorite = link in favoriteLinks
            PostActionsMenu(
                label = "${name.ifBlank { "未知用户" }}，${location}，更多操作",
                canFilter = canOpenProfile(uid, name) && uid != pager.author?.uid,
                canFavorite = link != null,
                isFavorite = isFavorite,
                onFilter = { selectAuthor(uid, name) },
                onFavorite = {
                    if (link != null) scope.launch {
                        val saved = FavoritePost(link, threadTitle, name, location, directPage)
                        if (!container.postFavorites.setFavorite(accountUid, saved, !isFavorite)) {
                            Toast.makeText(context, "收藏更新失败，请重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onShare = { sharePost(link ?: PostLink(content.tid, 0L)) },
                onCloudFavorite = if (accountUid > 0 && link != null) {
                    { onCloudFavorite(ThreadTarget(link.tid, link.pid, directPage)) }
                } else null,
            )
        }

        if (content?.standalone == true) {
            Surface(tonalElevation = 2.dp) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = { onOpenReference(ThreadTarget(content.tid, page = 1)) }) {
                        Text("查看完整帖子")
                    }
                }
            }
        } else if (content != null) {
            ThreadPageBar(
                pageLabel = ThreadPageLabels.pageIndicator(content.actualPage, content.totalPages),
                clampedNotice = ThreadPageLabels.clampedNotice(content),
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                canJumpToLast = canJumpToLast,
                onPrevious = { requestPage(displayPage - 1) },
                onNext = { requestPage(displayPage + 1) },
                onLast = { totalPages?.let { requestPage(it) } },
                onJump = {
                    jumpText = ""
                    jumpError = ""
                    showJumpDialog = true
                },
            )
        }
    }

    if (showJumpDialog) {
        ThreadJumpDialog(
            jumpText = jumpText,
            jumpError = jumpError,
            onTextChange = {
                jumpText = it
                jumpError = ""
            },
            onDismiss = {
                showJumpDialog = false
                jumpError = ""
            },
            onConfirm = {
                when (val validation = PageJump.validate(jumpText)) {
                    is PageJumpValidation.Valid -> {
                        showJumpDialog = false
                        jumpError = ""
                        requestPage(validation.page)
                    }

                    is PageJumpValidation.Invalid -> {
                        jumpError = PageJump.errorMessage(validation.reason)
                    }
                }
            },
        )
    }
}
