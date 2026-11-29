package com.ngareader.ui.thread

import com.ngareader.core.model.NgaError
import com.ngareader.core.model.ThreadPage

data class AuthorFilter(val uid: Long, val name: String)

data class PageState(
    val page: Int = 1,
    val requestedPage: Int = 1,
    val scrollIndex: Int = 0,
    val content: ThreadPage? = null,
    val error: NgaError? = null,
    val loading: Boolean = false,
) {
    val displayedPage: Int get() = content?.actualPage ?: page

    internal val scrollIndexForRetry: Int
        get() = if (requestedPage == displayedPage) scrollIndex else 0
}

/** Keeps filtered pagination independent and ignores results from superseded requests. */
data class ThreadPagerState(
    val author: AuthorFilter? = null,
    val allReplies: PageState = PageState(),
    val authorReplies: PageState = PageState(),
    val generation: Long = 0L,
) {
    val active: PageState get() = if (author == null) allReplies else authorReplies
    val content: ThreadPage? get() = active.content
    val isLoading: Boolean get() = active.loading
    val error: NgaError? get() = active.error
    val isClamped: Boolean get() = content?.isServerClamped == true

    fun selectAuthor(author: AuthorFilter): ThreadPagerState {
        if (author.uid <= 0L || author.uid == this.author?.uid) return this
        return copy(author = author, authorReplies = PageState()).beginRequest(1)
    }

    fun showAll(): ThreadPagerState {
        if (author == null) return this
        return copy(author = null, authorReplies = PageState()).beginRequest(allReplies.page)
    }

    fun beginRequest(page: Int): ThreadPagerState {
        val updated = active.copy(
            requestedPage = page.coerceAtLeast(1),
            loading = true,
            error = null,
        )
        return withActive(updated).copy(generation = generation + 1)
    }

    fun retry(): ThreadPagerState = beginRequest(active.requestedPage)

    fun withScroll(index: Int): ThreadPagerState =
        withActive(active.copy(scrollIndex = index.coerceAtLeast(0)))

    fun acceptSuccess(generation: Long, page: ThreadPage): ThreadPagerState {
        if (generation != this.generation) return this
        return withActive(
            active.copy(
                page = page.actualPage.coerceAtLeast(1),
                content = page,
                error = null,
                loading = false,
            ),
        )
    }

    fun acceptFailure(generation: Long, error: NgaError): ThreadPagerState {
        if (generation != this.generation) return this
        return withActive(active.copy(error = error, loading = false))
    }

    private fun withActive(value: PageState): ThreadPagerState =
        if (author == null) copy(allReplies = value) else copy(authorReplies = value)
}

/** Keep the floor container when the selected author contributed a comment. */
internal fun ThreadPage.withAuthorContributions(uid: Long): ThreadPage = copy(
    posts = posts.mapNotNull { post ->
        val comments = post.comments.filter { it.authorId == uid }
        post.takeIf { it.authorId == uid || comments.isNotEmpty() }?.copy(comments = comments)
    },
)

internal fun ThreadPage.scrollIndexAfterLoad(replyId: Long?, pendingIndex: Int?): Int? {
    if (replyId != null) {
        val replyIndex = posts.indexOfFirst { post -> post.pid == replyId || post.comments.any { it.pid == replyId } }
        if (replyIndex >= 0) return replyIndex
    }
    return pendingIndex?.takeIf { it >= 0 }?.coerceAtMost(posts.lastIndex.coerceAtLeast(0))
}

object ThreadPageLabels {
    fun pageIndicator(actualPage: Int, totalPages: Int?): String {
        val page = actualPage.coerceAtLeast(1)
        return if (totalPages != null && totalPages > 0) {
            "第 $page 页 / 共 $totalPages 页"
        } else {
            "第 $page 页"
        }
    }

    fun clampedNotice(requestedPage: Int, actualPage: Int): String? =
        if (requestedPage != actualPage) "服务端返回第 $actualPage 页" else null

    fun clampedNotice(page: ThreadPage?): String? =
        page?.let { clampedNotice(it.requestedPage, it.actualPage) }
}
