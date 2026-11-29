package com.ngareader.ui.thread

import com.ngareader.core.model.NgaError
import com.ngareader.core.model.Post
import com.ngareader.core.model.PostComment
import com.ngareader.core.model.ThreadPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ThreadPagerStateTest {

    @Test
    fun authorFilterStartsAtPageOneAndReturnsToTheOriginalPosition() {
        var state = ThreadPagerState().beginRequest(10_000)
        state = state.acceptSuccess(state.generation, page(requested = 10_000)).withScroll(12)

        state = state.selectAuthor(AuthorFilter(42L, "作者甲"))

        assertEquals(42L, state.author?.uid)
        assertEquals(1, state.active.requestedPage)
        assertNull(state.content)
        val filtered = state.beginRequest(3)
        state = filtered.acceptSuccess(filtered.generation, page(requested = 3, authorOnly = true))
        state = state.withScroll(7)

        assertEquals(3, state.active.page)
        assertEquals(7, state.active.scrollIndex)
        state = state.showAll()

        assertNull(state.author)
        assertEquals(10_000, state.active.requestedPage)
        assertEquals(12, state.active.scrollIndex)
    }

    @Test
    fun latestGenerationWinsAndStaleSuccessIsIgnored() {
        var state = ThreadPagerState().beginRequest(10_000)
        val staleGeneration = state.generation

        state = state.beginRequest(10_001)
        val latestGeneration = state.generation

        state = state.acceptSuccess(
            staleGeneration,
            page(requested = 10_000, actual = 10_000),
        )
        assertNull(state.active.content)
        assertEquals(10_001, state.active.requestedPage)

        state = state.acceptSuccess(
            latestGeneration,
            page(requested = 10_001, actual = 10_001),
        )
        assertEquals(10_001, state.active.page)
        assertEquals(10_001, state.content?.actualPage)
    }

    @Test
    fun staleFailureIsIgnored() {
        var state = ThreadPagerState().beginRequest(2)
        val staleGeneration = state.generation
        state = state.beginRequest(3)

        state = state.acceptFailure(
            staleGeneration,
            NgaError.Timeout("stale"),
        )
        assertNull(state.error)
        assertTrue(state.isLoading)

        state = state.acceptFailure(
            state.generation,
            NgaError.Network("latest"),
        )
        assertNotNull(state.error)
        assertFalse(state.isLoading)
    }

    @Test
    fun changingAuthorIgnoresPreviousResultsAndStartsAtPageOne() {
        val first = ThreadPagerState().selectAuthor(AuthorFilter(42L, "作者甲")).beginRequest(3)
        val second = first.selectAuthor(AuthorFilter(43L, "作者乙"))
        val late = second.acceptSuccess(first.generation, page(requested = 3, authorOnly = true))

        assertSame(second, late)
        assertEquals(43L, late.author?.uid)
        assertEquals(1, late.active.requestedPage)
        assertNull(late.content)
    }

    @Test
    fun restoresOldOnlyOpNavigationToTheSavedAllRepliesPosition() {
        val restored = requireNotNull(ThreadPagerStateSaver.restore(
            listOf("OnlyOp", 8, 8, 4, 3, 3, 7, 12L, 42L),
        ))
        assertNull(restored.author)
        assertEquals(8, restored.active.requestedPage)
        assertEquals(4, restored.active.scrollIndex)
        assertTrue(restored.isLoading)
    }

    @Test
    fun restoresSelectedAuthorAndOriginalPositionFromSavedState() {
        val restored = requireNotNull(ThreadPagerStateSaver.restore(
            listOf(8, 8, 4, 42L, "作者甲", 3, 4, 7, 12L),
        ))
        assertEquals(42L, restored.author?.uid)
        assertEquals(4, restored.active.requestedPage)
        assertEquals(7, restored.active.scrollIndex)
        assertEquals(4, restored.allReplies.scrollIndex)
    }

    @Test
    fun clampedResponseDisplaysActualPageAndNeverClaimsRequestedPage() {
        var state = ThreadPagerState().beginRequest(10_000)
        state = state.acceptSuccess(
            state.generation,
            page(requested = 10_000, actual = 12_037, total = 12_037),
        )

        assertEquals(12_037, state.active.page)
        assertEquals(12_037, state.content?.actualPage)
        assertTrue(state.isClamped)
        assertEquals("服务端返回第 12037 页", ThreadPageLabels.clampedNotice(state.content))
        assertEquals(
            "第 12037 页 / 共 12037 页",
            ThreadPageLabels.pageIndicator(
                actualPage = state.content!!.actualPage,
                totalPages = state.content!!.totalPages,
            ),
        )
        assertFalse(
            ThreadPageLabels.pageIndicator(
                actualPage = state.content!!.actualPage,
                totalPages = state.content!!.totalPages,
            ).contains("10000"),
        )
    }

    @Test
    fun unclampedResponseHasNoClampedNotice() {
        assertNull(ThreadPageLabels.clampedNotice(10_000, 10_000))
        assertNull(
            ThreadPageLabels.clampedNotice(
                page(requested = 10_000, actual = 10_000),
            ),
        )
    }

    @Test
    fun failurePreservesVisibleContentAndOffersTargetRetry() {
        var state = ThreadPagerState().beginRequest(5)
        state = state.acceptSuccess(
            state.generation,
            page(requested = 5, actual = 5, total = 20),
        )
        val visible = state.content
        assertNotNull(visible)

        state = state.beginRequest(10_000)
        state = state.acceptFailure(
            state.generation,
            NgaError.Timeout("synthetic timeout"),
        )

        assertSame(visible, state.active.content)
        assertEquals(5, state.active.page)
        assertEquals(10_000, state.active.requestedPage)
        assertNotNull(state.error)
        assertEquals(5, state.active.displayedPage)
    }

    @Test
    fun retryKeepsFailedTargetPage() {
        var state = ThreadPagerState().beginRequest(100)
        state = state.acceptFailure(
            state.generation,
            NgaError.Network("synthetic network"),
        )

        state = state.retry()
        assertEquals(100, state.active.requestedPage)
        // The visible page stays at the last server-confirmed page (1) until the
        // target page actually succeeds.
        assertEquals(1, state.active.page)
        assertTrue(state.isLoading)
    }

    @Test
    fun authorFilterKeepsFloorsContainingTheAuthorsComments() {
        val authorComment = PostComment(11L, OP_ID, "楼主", "补充说明")
        val otherComment = PostComment(12L, 2L, "其他人", "回复")
        val first = post(OP_ID, isOp = true).copy(comments = listOf(otherComment))
        val second = post(2L, isOp = false).copy(comments = listOf(authorComment, otherComment))
        val third = post(3L, isOp = false)

        val filtered = page(requested = 1, posts = listOf(first, second, third))
            .withAuthorContributions(OP_ID)

        assertEquals(listOf(first.pid, second.pid), filtered.posts.map { it.pid })
        assertEquals(emptyList<PostComment>(), filtered.posts.first().comments)
        assertEquals(listOf(authorComment), filtered.posts.last().comments)
    }

    @Test
    fun locatedCommentTakesPriorityOverTheSavedScrollIndex() {
        val comment = PostComment(31L, OP_ID, "楼主", "一条回复")
        val first = post(OP_ID, isOp = true)
        val second = post(2L, isOp = false).copy(comments = listOf(comment))
        val loaded = page(requested = 3, posts = listOf(first, second))

        assertEquals(1, loaded.scrollIndexAfterLoad(replyId = comment.pid, pendingIndex = 0))
        assertEquals(0, loaded.scrollIndexAfterLoad(replyId = 100L, pendingIndex = 0))
        assertEquals(1, loaded.scrollIndexAfterLoad(replyId = null, pendingIndex = 80))
        assertNull(loaded.scrollIndexAfterLoad(replyId = null, pendingIndex = null))
        assertEquals(0, loaded.copy(posts = emptyList()).scrollIndexAfterLoad(replyId = null, pendingIndex = 80))
    }

    @Test
    fun pageIndicatorUsesUnknownTotalForm() {
        assertEquals("第 3 页", ThreadPageLabels.pageIndicator(3, null))
        assertEquals("第 3 页 / 共 9 页", ThreadPageLabels.pageIndicator(3, 9))
    }

    private fun page(
        requested: Int,
        actual: Int = requested,
        total: Int? = null,
        authorOnly: Boolean = false,
        posts: List<Post> = listOf(
            post(
                authorId = if (authorOnly) OP_ID else 2L,
                isOp = authorOnly,
            ),
        ),
    ): ThreadPage = ThreadPage(
        tid = TID,
        title = "合成测试帖子",
        requestedPage = requested,
        actualPage = actual,
        totalPages = total,
        totalPosts = total?.times(20),
        authorOnly = authorOnly,
        opAuthorId = OP_ID,
        opAuthorName = "合成楼主",
        posts = posts,
    )

    private fun post(
        authorId: Long,
        isOp: Boolean,
    ): Post = Post(
        pid = authorId * 100L,
        tid = TID,
        floor = if (isOp) 0 else 1,
        authorId = authorId,
        authorName = "合成用户",
        contentHtml = "合成内容",
        isOp = isOp,
    )

    private companion object {
        const val TID = 123_456_789L
        const val OP_ID = 7L
    }
}
