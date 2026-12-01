package com.ngareader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import com.ngareader.core.model.Forum
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.UserIdentity
import com.ngareader.core.model.ThreadTarget
import com.ngareader.ui.ReaderDestination.Kind
import com.ngareader.data.auth.AuthState
import com.ngareader.di.AppContainer
import com.ngareader.ui.common.ReaderErrorBanner
import com.ngareader.ui.common.ReaderLoading
import com.ngareader.ui.forum.ForumRoute
import com.ngareader.ui.forum.ThreadThumbnailLoader
import com.ngareader.ui.home.HomeRoute
import com.ngareader.ui.login.LoginRoute
import com.ngareader.ui.thread.FavoritePostsScreen
import com.ngareader.ui.thread.ThreadRoute
import com.ngareader.ui.account.AuthorScreen
import com.ngareader.ui.account.CloudFavoritesScreen
import com.ngareader.ui.account.HistoryScreen
import com.ngareader.ui.account.GuestWebScreen
import kotlinx.coroutines.launch

@Composable
fun NgaReaderApp(container: AppContainer) {
    var guest by rememberSaveable { mutableStateOf(false) }
    val authState by container.authRepository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    fun logout() {
        guest = false
        scope.launch {
            container.authRepository.logout()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        val state = authState
        val sessionError = (state as? AuthState.Error)?.takeIf { it.hasSession }
        when {
            state is AuthState.Restoring -> ReaderLoading("正在恢复登录状态…")
            state is AuthState.LoggedIn || sessionError != null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (sessionError != null) {
                        ReaderErrorBanner(
                            message = sessionError.message.ifBlank { "登录校验失败，仍可继续阅读" },
                            onRetry = {
                                scope.launch { container.authRepository.refreshIdentity() }
                            },
                        )
                    }
                    ReaderShell(
                        container = container,
                        onLogout = ::logout,
                        modifier = Modifier.weight(1f),
                        identity = (state as? AuthState.LoggedIn)?.identity,
                        accountUid = container.sessionProvider.uid() ?: 0L,
                    )
                }
            }
            guest -> ReaderShell(
                container = container, onLogout = { guest = false }, accountUid = 0L, guest = true,
            )
            else -> ReaderContent(
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                maxWidth = 720.dp,
            ) {
                LoginRoute(
                    authRepository = container.authRepository,
                    onLoggedIn = { guest = false },
                    onBrowseAsGuest = { guest = true },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun ReaderShell(
    container: AppContainer,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    identity: UserIdentity? = null,
    accountUid: Long,
    guest: Boolean = false,
) {
    var board by rememberSaveable(stateSaver = BoardPosition.StateSaver) {
        mutableStateOf<BoardPosition?>(null)
    }
    var parentBoard by rememberSaveable(stateSaver = BoardPosition.StateSaver) {
        mutableStateOf<BoardPosition?>(null)
    }
    var destinations by rememberSaveable(accountUid, stateSaver = ReaderDestination.StackSaver) {
        mutableStateOf(emptyList<ReaderDestination>())
    }
    var tab by rememberSaveable(accountUid) { mutableStateOf(ReaderTab.Boards) }
    val screenStates = rememberSaveableStateHolder()
    val thumbnails = remember(container.ngaApi, accountUid, guest) { ThreadThumbnailLoader(container.ngaApi) }
    fun open(destination: ReaderDestination) { destinations = destinations + destination }
    fun openThread(target: ThreadTarget, title: String = "") = open(ReaderDestination.thread(target, title))
    fun pop(destination: ReaderDestination) {
        if (destinations.lastOrNull()?.entryId == destination.entryId) {
            screenStates.removeState(destination.stateKey)
            destinations = destinations.dropLast(1)
        }
    }

    var forums by remember { mutableStateOf<List<Forum>>(emptyList()) }
    var forumsLoading by remember { mutableStateOf(true) }
    var forumsError by remember { mutableStateOf<NgaError?>(null) }
    var forumsRetry by remember { mutableIntStateOf(0) }
    val homeCatalogState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(forumsRetry) {
        forumsLoading = true
        forumsError = null
        when (val result = container.ngaApi.forums()) {
            is NgaResult.Success -> {
                forums = result.value
                forumsLoading = false
            }

            is NgaResult.Failure -> {
                forumsError = result.error
                forumsLoading = false
                if (!guest && result.error is NgaError.Unauthorized) {
                    scope.launch { container.authRepository.refreshIdentity() }
                }
            }
        }
    }

    fun openBoard(forum: Forum, page: Int, scrollIndex: Int) {
        board = BoardPosition.open(forum, page, scrollIndex)
        parentBoard = null
    }

    fun openSubForum(sub: Forum) {
        parentBoard = board
        board = BoardPosition.open(sub)
    }

    fun home() {
        board?.let { screenStates.removeState("board-${it.fid}") }
        parentBoard?.let { screenStates.removeState("board-${it.fid}") }
        board = null
        parentBoard = null
    }

    fun backFromBoard() {
        val parent = parentBoard
        if (parent == null) {
            home()
        } else {
            board?.let { screenStates.removeState("board-${it.fid}") }
            board = parent
            parentBoard = null
        }
    }

    val localFavorites: @Composable ((() -> Unit)?) -> Unit = { onBack ->
        FavoritePostsScreen(
            favorites = container.postFavorites,
            uid = accountUid,
            onBack = onBack,
            onOpenPost = { post ->
                val page = post.page ?: 1.takeIf { post.link.pid == 0L }
                openThread(ThreadTarget(post.link.tid, post.link.pid, page), post.threadTitle)
            },
            onOpenCloud = if (guest) null else { { open(ReaderDestination(Kind.CloudFavorites)) } },
            onUpload = if (guest) null else { { post ->
                open(ReaderDestination(Kind.CloudFavorites, post.link.tid, pid = post.link.pid, page = post.page))
            } },
        )
    }

    val destination = destinations.lastOrNull()
    val currentBoard = board?.takeUnless { it.fid == 0 }
    if (destination != null || currentBoard != null) {
        ReaderContent(
            modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
        ) {
            if (currentBoard != null) {
                screenStates.SaveableStateProvider("board-${currentBoard.fid}") {
                    ForumRoute(
                        container = container,
                        thumbnails = thumbnails,
                        forum = currentBoard.forum,
                        parent = parentBoard?.takeUnless { it.fid == 0 }?.forum,
                        page = currentBoard.page,
                        scrollIndex = currentBoard.scrollIndex,
                        visible = destination == null,
                        onBack = ::backFromBoard,
                        onHome = ::home,
                        onOpenSubForum = ::openSubForum,
                        onOpenThread = { thread ->
                            if (destinations.isEmpty()) openThread(ThreadTarget(thread.tid), thread.title)
                        },
                        onPageChange = { page -> board = board?.copy(page = page) },
                        onScrollChange = { index -> board = board?.copy(scrollIndex = index) },
                        onStidResolved = { stid -> if (stid > 0) board = board?.copy(stid = stid) },
                        onOpenGuestWeb = if (guest) {
                            { url -> open(ReaderDestination(Kind.GuestWeb, title = url)) }
                        } else null,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (destination != null) {
                val onBack = { pop(destination) }
                screenStates.SaveableStateProvider(destination.stateKey) {
                    when (destination.kind) {
                        Kind.Thread -> ThreadRoute(
                            container = container,
                            tid = destination.id,
                            initialTitle = destination.title,
                            target = destination.target,
                            onBack = onBack,
                            onOpenAuthor = { uid, name -> open(ReaderDestination(Kind.Author, uid, name)) },
                            onOpenReference = { target -> openThread(target, destination.title.takeIf { target.tid == destination.id }.orEmpty()) },
                            onOpenGuestWeb = if (guest) {
                                { url -> open(ReaderDestination(Kind.GuestWeb, title = url)) }
                            } else null,
                            onCloudFavorite = { target ->
                                open(ReaderDestination(Kind.CloudFavorites, target.tid, pid = target.pid, page = target.page))
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        Kind.LocalFavorites -> localFavorites(onBack)
                        Kind.History -> HistoryScreen(
                            history = container.threadHistory, uid = accountUid,
                            onBack = onBack, onOpen = { visit -> openThread(ThreadTarget(visit.tid), visit.title) },
                            modifier = Modifier,
                        )
                        Kind.Author -> AuthorScreen(
                            api = container.ngaApi, uid = destination.id, name = destination.title,
                            ownAccount = accountUid == destination.id,
                            onOpenFavorites = { open(ReaderDestination(Kind.LocalFavorites)) },
                            onOpenHistory = { open(ReaderDestination(Kind.History)) },
                            onBack = onBack, onOpen = ::openThread, modifier = Modifier,
                        )
                        Kind.GuestWeb -> GuestWebScreen(
                            url = destination.title, onBack = onBack, onLogin = onLogout, modifier = Modifier,
                        )
                        Kind.CloudFavorites -> CloudFavoritesScreen(
                            api = container.ngaApi, onBack = onBack, onOpen = ::openThread,
                            saveLocally = { post -> container.postFavorites.setFavorite(accountUid, post, favorite = true) },
                            addTarget = destination.target.takeIf { it.tid > 0 }, modifier = Modifier,
                        )
                    }
                }
            }
        }
    } else {
        ReaderNavigation(selected = tab, onSelect = { tab = it }, modifier = modifier) {
            screenStates.SaveableStateProvider(tab.name) {
                when (tab) {
                    ReaderTab.Boards -> HomeRoute(
                        container = container,
                        identity = identity,
                        forums = forums,
                        loading = forumsLoading,
                        error = forumsError,
                        onRetry = { forumsRetry++ },
                        catalogState = homeCatalogState,
                        onOpenBoard = ::openBoard,
                        onLogout = onLogout,
                        onOpenProfile = { open(ReaderDestination(Kind.Author, accountUid, identity?.username.orEmpty())) },
                        onOpenGuestWeb = {
                            open(ReaderDestination(Kind.GuestWeb, title = "https://bbs.nga.cn/thread.php?fid=7"))
                        },
                        guest = guest,
                        modifier = Modifier.fillMaxSize(),
                    )
                    ReaderTab.Favorites -> localFavorites(null)
                    ReaderTab.History -> HistoryScreen(
                        history = container.threadHistory, uid = accountUid,
                        onBack = null, onOpen = { visit -> openThread(ThreadTarget(visit.tid), visit.title) },
                    )
                }
            }
        }
    }
}
