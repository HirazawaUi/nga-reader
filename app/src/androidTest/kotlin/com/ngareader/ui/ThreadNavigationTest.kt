package com.ngareader.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import com.ngareader.core.model.Forum
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.Post
import com.ngareader.core.model.PostComment
import com.ngareader.core.model.ThreadPage
import com.ngareader.core.model.ThreadSummary
import com.ngareader.data.auth.AuthRepository
import com.ngareader.data.auth.AuthState
import com.ngareader.data.nga.NgaApi
import com.ngareader.di.AppContainer
import com.ngareader.di.DefaultAppContainer
import com.ngareader.ui.theme.NGAReaderTheme
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ThreadNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun reopeningAnotherThreadAfterBackgroundingKeepsItsOwnContentAndTimestamps() {
        val backing = DefaultAppContainer(compose.activity)
        val forum = Forum(fid = 7001, name = "测试版面", group = "测试分区", category = "测试分类")
        val summaries = listOf(
            ThreadSummary(8011L, forum.fid, "帖子甲", 100L, "作者", 1),
            ThreadSummary(8012L, forum.fid, "帖子乙", 100L, "作者", 1),
        )
        val forumRequests = AtomicInteger()
        val container = object : AppContainer by backing {
            override val authRepository = object : AuthRepository by backing.authRepository {
                override val state = MutableStateFlow<AuthState>(AuthState.LoggedOut)
            }
            override val ngaApi = object : NgaApi by backing.ngaApi {
                override suspend fun forums() = NgaResult.Success(listOf(forum))

                override suspend fun forumThreads(fid: Int, page: Int, stid: Int?, query: ForumQuery): NgaResult<ForumPage> {
                    forumRequests.incrementAndGet()
                    return NgaResult.Success(ForumPage(forum, page, 1, threads = summaries))
                }

                override suspend fun thread(tid: Long, page: Int, authorId: Long?): NgaResult<ThreadPage> {
                    val title = summaries.single { it.tid == tid }.title
                    val comment = PostComment(3L, 102L, "评论者", "楼中楼评论", postTime = 1_700_000_120L)
                    val posts = listOf(
                        Post(1L, tid, 1, 101L, "回复者", "$title 的回复", postTime = 1_700_000_060L, comments = listOf(comment)),
                    )
                    return NgaResult.Success(
                        ThreadPage(tid, title, page, page, 1, 1, false, opAuthorId = null, opAuthorName = null, posts = posts),
                    )
                }
            }
        }
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            NGAReaderTheme { NgaReaderApp(container) }
        }
        fun awaitText(text: String) {
            compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        }

        compose.onNodeWithText("以游客身份浏览").performClick()
        awaitText(forum.name)
        compose.onNodeWithText(forum.name).performClick()
        awaitText("帖子甲")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.onNodeWithText("帖子甲").performClick()
        awaitText("帖子甲 的回复")
        compose.onNodeWithText("帖子甲 的回复").assertIsDisplayed()
        compose.onNodeWithText("帖子乙").assertIsNotDisplayed()
        compose.onNodeWithText("2023-11-15 06:14").assertIsDisplayed()
        compose.onNodeWithText("2023-11-15 06:15").assertIsDisplayed()

        compose.onNodeWithContentDescription("返回").performClick()
        awaitText("帖子乙")
        compose.onNodeWithText("帖子乙").performClick()
        awaitText("帖子乙 的回复")
        compose.onNodeWithText("帖子乙 的回复").assertIsDisplayed()
        compose.onNodeWithText("帖子甲 的回复").assertDoesNotExist()
        assertEquals(1, forumRequests.get())

        restoration.emulateSavedInstanceStateRestore()
        awaitText("帖子乙 的回复")
        compose.onNodeWithText("帖子乙 的回复").assertIsDisplayed()
        compose.onNodeWithText("帖子甲 的回复").assertDoesNotExist()
    }
}
