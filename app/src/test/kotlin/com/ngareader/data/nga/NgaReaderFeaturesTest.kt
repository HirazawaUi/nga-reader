package com.ngareader.data.nga

import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.ForumSort
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.auth.SessionProvider
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaReaderFeaturesTest {
    private val signedIn = object : SessionProvider {
        override fun cookieHeader(): String = "ngaPassportUid=100; ngaPassportCid=test"
        override fun uid(): Long = 100L
    }
    private val guest = object : SessionProvider {
        override fun cookieHeader(): String? = null
        override fun uid(): Long? = null
    }

    @Test
    fun collectionSearchUsesItsIdAndServerSideFiltersWithoutAnAccountCookie() = runTest {
        val transport = TestTransport { _, _ -> json("""{"data":{"__T":[], "__PAGE":2}}""") }
        val api = DefaultNgaApi(guest, transport)
        val query = ForumQuery(" 新版本 & 职业 ", true, true, ForumSort.LatestTopic)

        assertEquals(2, api.forumThreads(7, 2, 45, query).getOrNull()?.page)
        val request = transport.requests.single()
        assertNull(request.cookie)
        assertEquals("45", request.url.queryParameter("stid"))
        assertNull(request.url.queryParameter("fid"))
        assertEquals("新版本 & 职业", request.url.queryParameter("key"))
        assertEquals("UTF8", request.url.queryParameter("__inchst"))
        assertEquals("1", request.url.queryParameter("content"))
        assertEquals("1", request.url.queryParameter("recommend"))
        assertEquals("postdatedesc", request.url.queryParameter("order_by"))
    }

    @Test
    fun legacyBookmarkLocatesTheExactReplyWithoutScanningPages() = runTest {
        val transport = TestTransport { url, _ ->
            if (url.queryParameter("pid") == "120") {
                json("""{"data":{"__T":{"tid":42,"subject":"主题"},"__R":{"pid":120,"tid":42,"lou":61},"__PAGE":4}}""")
            } else {
                json("""{"data":{"__T":{"tid":42},"__R":[{"pid":119,"tid":42},{"pid":120,"tid":42}],"__PAGE":4}}""")
            }
        }
        val api = DefaultNgaApi(signedIn, transport)

        val reply = requireNotNull(api.reply(ThreadTarget(42, 120)).getOrNull())
        assertFalse(reply.standalone)
        assertEquals(4, reply.actualPage)
        assertEquals(listOf(119L, 120L), reply.posts.map { it.pid })
        assertEquals(listOf(null, "4"), transport.requests.map { it.url.queryParameter("page") })
        assertEquals("42", transport.requests.last().url.queryParameter("tid"))
    }

    @Test
    fun pidOnlyReferenceUsesTheReturnedTopicIdAndCanShowASingleReply() = runTest {
        val transport = TestTransport { _, _ ->
            json("""{"data":{"__R":[{"pid":120,"tid":99,"lou":50,"content":"回复"}]}}""")
        }
        val reply = requireNotNull(DefaultNgaApi(signedIn, transport).reply(ThreadTarget(0, 120)).getOrNull())
        assertEquals(99L, reply.tid)
        assertTrue(reply.standalone)
        assertFalse(reply.hasPreviousPage)
        assertFalse(reply.hasNextPage)
        assertEquals(120L, reply.posts.single().pid)
    }

    @Test
    fun anUnrelatedReplyIsNeverDisplayedAsTheBookmarkedPost() = runTest {
        val transport = TestTransport { _, _ ->
            json("""{"data":{"__T":{"tid":77},"__R":[{"pid":120,"tid":77}]}}""")
        }
        assertTrue(DefaultNgaApi(signedIn, transport).reply(ThreadTarget(42, 120)).errorOrNull() is NgaError.Parse)
    }

    @Test
    fun aClosedForumStopsThreadAndReplyLookup() = runTest {
        val transport = TestTransport { _, _ ->
            json("""{"error":{"0":"2048:版面关闭","1":"","2":""},"data":{"__MESSAGE":{"0":2048,"1":"版面关闭","3":200}}}""")
        }
        val api = DefaultNgaApi(signedIn, transport)

        assertTrue(api.thread(42, 1).errorOrNull() is NgaError.ForumClosed)
        assertTrue(api.reply(ThreadTarget(42, 120, 2)).errorOrNull() is NgaError.ForumClosed)

        assertEquals(listOf("1", "2"), transport.requests.map { it.url.queryParameter("page") })
        assertTrue(transport.requests.all { it.url.queryParameter("pid") == null })
    }

    @Test
    fun authorSearchWithNoMatchesReturnsAnEmptyPage() = runTest {
        val transport = TestTransport { _, _ ->
            json("""{"error":["2048:没有符合条件的结果",null,null]}""")
        }
        val api = DefaultNgaApi(signedIn, transport)

        val topics = requireNotNull(api.authorActivity(100, 1, replies = false).getOrNull())
        val replies = requireNotNull(api.authorActivity(100, 2, replies = true).getOrNull())

        assertEquals(1, topics.page)
        assertEquals(2, replies.page)
        assertTrue(topics.threads.isEmpty())
        assertTrue(replies.threads.isEmpty())
    }

    @Test
    fun authorSearchWithOtherApplicationErrorsStillFails() = runTest {
        val transport = TestTransport { _, _ -> json("""{"error":["2048:搜索暂不可用"]}""") }

        val result = DefaultNgaApi(signedIn, transport).authorActivity(100, 1, replies = false)

        assertTrue(result.errorOrNull() is NgaError.Server)
    }

    @Test
    fun authorRepliesRetainTheTargetPidAndText() = runTest {
        val transport = TestTransport { _, _ ->
            json("""{"data":{"__PAGE":2,"__R":{"1":{"tid":42,"pid":22,"content":"[b]回帖[/b]"}},"__T":{"42":{"tid":42,"subject":"主题"}}}}""")
        }
        val result = requireNotNull(DefaultNgaApi(signedIn, transport).authorActivity(100, 2, true).getOrNull())
        assertEquals("100", transport.requests.single().url.queryParameter("authorid"))
        assertEquals("1", transport.requests.single().url.queryParameter("searchpost"))
        val row = result.threads.single()
        assertEquals(22L, row.pid)
        assertEquals("主题", row.title)
        assertEquals("回帖", row.excerpt)
    }

    @Test
    fun cloudFavoritesReadAndChangeTheSelectedFolderAndReply() = runTest {
        val transport = TestTransport { url, _ ->
            when (url.queryParameter("__act")) {
                "list_folder" -> json("""{"data":{"0":{"3":{"id":7,"name":"攻略","length":2}},"1":"1"}}""")
                "add" -> json("""{"data":{"0":0,"1":"收藏成功"}}""")
                "del" -> json("""<script>window.script_muti_get_var_store={"data":{"0":0,"1":"删除成功"}};</script>""")
                else -> json("""{"data":{"__PAGE":2,"__T":{"0":{"tid":"42_11","subject":"收藏的回帖"}}}}""")
            }
        }
        val api = DefaultNgaApi(signedIn, transport)
        assertTrue(requireNotNull(api.favoriteFolders(1).getOrNull()).hasMore)
        assertEquals(11L, api.favoriteTopics(7, 2).getOrNull()?.threads?.single()?.pid)
        val target = ThreadTarget(42, 11)
        assertNull(api.updateFavorite(7, target, add = true).errorOrNull())
        assertNull(api.updateFavorite(7, target, add = false, page = 2).errorOrNull())
        assertEquals(emptyMap<String, String>(), transport.requests[0].form)
        assertEquals("7", transport.requests[1].url.queryParameter("favor"))
        assertEquals(mapOf("folder" to "7", "tid" to "42", "pid" to "11"), transport.requests[2].form)
        assertEquals(mapOf("folder" to "7", "tidarray" to "42_11", "page" to "2"), transport.requests[3].form)
    }

    @Test
    fun ambiguousCloudMutationCannotReportSuccessAndGuestsCannotWrite() = runTest {
        val transport = TestTransport { _, _ -> json("""{"data":{"0":1,"1":"未知结果"}}""") }
        val target = ThreadTarget(42)
        val result = DefaultNgaApi(signedIn, transport).updateFavorite(7, target, add = true)
        assertTrue(result.errorOrNull() is NgaError.Parse)
        assertTrue(DefaultNgaApi(guest, transport).updateFavorite(7, target, add = true).errorOrNull() is NgaError.Unauthorized)
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun registeredAuthorsAndCommentsGetAvatarsWithoutExposingAnonymousAccounts() {
        val root = JSONObject("""
            {"data":{"__U":{
                "7":{"username":"发帖者","avatar":"//img4.nga.cn/avatars/first.jpg|.a/second.jpg"},
                "-1":{"username":"#anony_hidden","avatar":"https://example.org/private.jpg"},
                "9":{"username":"回复者","avatar":"http://img9.nga.178.com/avatars/comment.png"}
            },"__R":[{"pid":10,"authorid":7,"content":"[b]发言[/b]",
                "comment":[{"pid":11,"authorid":-1},{"pid":12,"authorid":9}]}]}}
        """.trimIndent())
        val post = NgaParser.parseThread(root, 42, 1, false).posts.single()
        assertEquals("https://img4.nga.cn/avatars/first.jpg", post.avatarUrl)
        assertEquals("[b]发言[/b]", post.richContent)
        assertEquals("匿名用户", post.comments[0].authorName)
        assertNull(post.comments[0].avatarUrl)
        assertEquals("https://img.nga.cn/avatars/comment.png", post.comments[1].avatarUrl)
        assertNull(NgaParser.avatarUrl("javascript:alert(1)"))
    }

    private fun json(body: String) = NgaHttpResponse(200, body.toByteArray(), Charsets.UTF_8)

    private data class Request(val url: HttpUrl, val cookie: String?, val form: Map<String, String>?)

    private class TestTransport(val respond: (HttpUrl, Map<String, String>?) -> NgaHttpResponse) : NgaTransport {
        val requests = mutableListOf<Request>()

        override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
            requests += Request(url, cookieHeader, null)
            return respond(url, null)
        }

        override suspend fun postForm(url: HttpUrl, cookieHeader: String?, fields: Map<String, String>): NgaHttpResponse {
            requests += Request(url, cookieHeader, fields)
            return respond(url, fields)
        }
    }
}
