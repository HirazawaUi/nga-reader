package com.ngareader.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ngareader.core.model.Forum
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.UserIdentity
import com.ngareader.di.AppContainer
import kotlinx.coroutines.launch

@Composable
fun HomeRoute(
    container: AppContainer,
    identity: UserIdentity?,
    forums: List<Forum>,
    loading: Boolean,
    error: NgaError?,
    onRetry: () -> Unit,
    listState: LazyListState,
    onOpenBoard: (Forum, Int, Int) -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenProfile: () -> Unit = {},
    guest: Boolean = false,
    onOpenGuestWeb: () -> Unit = {},
) {
    val favorites by container.forumFavorites.favorites.collectAsStateWithLifecycle()
    val lastForum by container.preferences.lastForum.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    HomeScreen(
        identity = identity,
        forums = forums,
        favorites = favorites,
        lastForum = lastForum,
        loading = loading,
        error = error,
        query = query,
        listState = listState,
        onQueryChange = {
            query = it
            listState.requestScrollToItem(0)
        },
        onToggleFavorite = { forum ->
            scope.launch { container.forumFavorites.toggle(forum) }
        },
        onOpenBoard = onOpenBoard,
        onRetry = onRetry,
        onLogout = onLogout,
        onOpenProfile = onOpenProfile,
        guest = guest,
        onOpenGuestWeb = onOpenGuestWeb,
        modifier = modifier,
    )
}
