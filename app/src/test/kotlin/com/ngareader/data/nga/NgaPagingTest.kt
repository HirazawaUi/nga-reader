package com.ngareader.data.nga

import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.data.auth.SessionProvider
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaPagingTest {
    private val gb18030: Charset = Charset.forName("GB18030")
    private val session = object : SessionProvider {
        override fun cookieHeader(): String = "ngaPassportUid=1; ngaPassportCid=test"
        override fun uid(): Long = 1L
    }

    @Test
    fun directLongPageJumpsMakeExactlyOneRequestAndNoIntermediatePages() = runTest {
        val transport = RecordingTransport()
        val api = DefaultNgaApi(session, transport, "https://bbs.nga.cn/")

        val p10000 = api.thread(42L, 10000)
        val p10001 = api.thread(42L, 10001)
        val last = api.thread(42L, 12037)
        val outOfRange = api.thread(42L, 20000)

        assertTrue(p10000 is NgaResult.Success)
        assertTrue(p10001 is NgaResult.Success)
        assertTrue(last is NgaResult.Success)
        assertTrue(outOfRange is NgaResult.Success)

        assertEquals(4, transport.urls.size)
        assertEquals(
            listOf(10000, 10001, 12037, 20000),
            transport.urls.map { it.queryParameter("page")!!.toInt() },
        )
        assertEquals(12037, (p10000 as NgaResult.Success).value.totalPages)
        assertEquals(10000, p10000.value.actualPage)
        assertEquals(10001, (p10001 as NgaResult.Success).value.actualPage)
        assertEquals(12037, (last as NgaResult.Success).value.actualPage)
        assertEquals(12037, (outOfRange as NgaResult.Success).value.actualPage)
        assertTrue(outOfRange.value.isServerClamped)
    }

    @Test
    fun collectionUsesStidInsteadOfFid() = runTest {
        val transport = StaticTransport(200, collectionForumJson())
        val api = DefaultNgaApi(session, transport, "https://bbs.nga.cn/")
        val result = api.forumThreads(fid = 47206901, page = 1, stid = 47206901)
        assertTrue(result is NgaResult.Success)
        assertEquals(1, transport.urls.size)
        assertEquals("47206901", transport.urls.single().queryParameter("stid"))
        assertEquals(null, transport.urls.single().queryParameter("fid"))
    }

    @Test
    fun authorOnlyUsesServerFilterAndNeverScansOriginalPages() = runTest {
        val transport = RecordingTransport(authorOnlyTotalRows = 475)
        val api = DefaultNgaApi(session, transport, "https://bbs.nga.cn/")

        val result = api.thread(42L, 10000, authorId = 100L)

        assertTrue(result is NgaResult.Success)
        val page = (result as NgaResult.Success).value
        assertEquals(1, transport.urls.size)
        val url = transport.urls.single()
        assertEquals("100", url.queryParameter("authorid"))
        assertEquals("10000", url.queryParameter("page"))
        assertEquals(24, page.totalPages)
        assertEquals(24, page.actualPage)
        assertTrue(page.authorOnly)
    }

    @Test
    fun forumCatalogPrefersApiMetadataAndKeepsBuiltInFallback() = runTest {
        val json = """
            {"result":[
              {"id":1,"name":"游戏","groups":[
                {"name":"魔兽世界","forums":[
                  {"fid":7,"name":"艾泽拉斯议事厅"}
                ]}
              ]}
            ]}
        """.trimIndent()
        val api = DefaultNgaApi(session, StaticTransport(200, json), "https://bbs.nga.cn/")
        val forums = (api.forums() as NgaResult.Success).value

        assertEquals(2, forums.size)
        val live = forums.first { it.fid == 7 }
        assertEquals("游戏", live.category)
        assertEquals("魔兽世界", live.group)
        val fallback = forums.first { it.fid == -447601 }
        assertEquals("动漫", fallback.category)
        assertEquals("二次元", fallback.group)
    }

    @Test
    fun rejectsInvalidPageBeforeRequesting() = runTest {
        val transport = RecordingTransport()
        val api = DefaultNgaApi(session, transport, "https://bbs.nga.cn/")

        assertTrue(api.thread(42L, 0) is NgaResult.Failure)
        assertTrue(api.thread(42L, 1_000_001) is NgaResult.Failure)
        assertEquals(0, transport.urls.size)
    }

    @Test
    fun mapsHttpAndParseFailures() = runTest {
        val api403 = DefaultNgaApi(session, StaticTransport(403, "{}"), "https://bbs.nga.cn/")
        assertTrue(api403.thread(42L, 1) is NgaResult.Failure)
        assertTrue((api403.thread(42L, 1) as NgaResult.Failure).error is NgaError.Forbidden)

        val apiMalformed = DefaultNgaApi(session, StaticTransport(200, "not-json"), "https://bbs.nga.cn/")
        assertTrue((apiMalformed.thread(42L, 1) as NgaResult.Failure).error is NgaError.Parse)

        val apiUnauthorized = DefaultNgaApi(
            session,
            StaticTransport(200, """{"error":["1:未登录"]}"""),
            "https://bbs.nga.cn/",
        )
        assertTrue((apiUnauthorized.thread(42L, 1) as NgaResult.Failure).error is NgaError.Unauthorized)
    }

    @Test
    fun retriesTheSameThreadPageAndAuthorFilterInLegacyFormatWhenPrimaryCannotBeRead() = runTest {
        val urls = mutableListOf<HttpUrl>()
        val charset = Charset.forName("GB18030")
        val transport = object : NgaTransport {
            override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
                urls += url
                if (url.queryParameter("__output") == "11") {
                    return NgaHttpResponse(200, """{"data":{"__T":{"subject":"缺楼层"}}}""".toByteArray())
                }
                val payload = """{"data":{"__T":{"subject":"兼容格式","authorid":100},"__R":{"0":{"pid":7,"authorid":100,"content":"正文\x21"}},"__PAGE":3}}"""
                return NgaHttpResponse(200, payload.toByteArray(charset), charset)
            }
        }

        val page = requireNotNull(DefaultNgaApi(session, transport).thread(42L, 3, 100L).getOrNull())

        assertEquals(listOf("11", "8"), urls.map { it.queryParameter("__output") })
        assertTrue(urls.all { it.queryParameter("tid") == "42" })
        assertTrue(urls.all { it.queryParameter("page") == "3" })
        assertTrue(urls.all { it.queryParameter("authorid") == "100" })
        assertEquals(3, page.actualPage)
        assertTrue(page.authorOnly)
        assertEquals("正文!", page.posts.single().contentHtml)
    }

    @Test
    fun aForbiddenThreadDoesNotTriggerASecondRequest() = runTest {
        var requests = 0
        val transport = object : NgaTransport {
            override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
                requests++
                return NgaHttpResponse(403, """{"error":["15:访客不能直接访问"]}""".toByteArray())
            }
        }

        val result = DefaultNgaApi(session, transport).thread(42L, 1)

        assertTrue(result.errorOrNull() is NgaError.Forbidden)
        assertEquals(1, requests)
    }

    @Test
    fun readsTheSamePageAsHtmlWhenBothJsonFormatsEndInsideAReply() = runTest {
        val urls = mutableListOf<HttpUrl>()
        val transport = object : NgaTransport {
            override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
                urls += url
                if (url.queryParameter("__output") != null) {
                    return NgaHttpResponse(200, """{"data":{"__R":{"0":{"content":"被截断""".toByteArray())
                }
                val html = """
                    <title>测试主题 NGA玩家社区</title>
                    <script>
                        var __PAGE = {0:'/read.php?tid=42',1:3,2:3,3:20};
                        commonui.userInfo.setAll({'99':{'uid':99,'username':'发言用户'}});
                    </script>
                    <table><tr id='post1strow0' class='postrow'>
                        <td><a id='postauthor0' href='/nuke.php?func=ucp&amp;uid=99'></a></td>
                        <td><a id='pid123Anchor'></a><span class='postcontent'>
                            回帖正文<img src='about:blank' data-srclazy='./mon_test/photo.jpg.medium.jpg' data-srcorg='./mon_test/photo.jpg'><script>doNotRender()</script>
                        </span><span id='postdate0' title='2023-11-15 06:13:21'>刚刚</span></td>
                    </tr></table>
                """.trimIndent()
                return NgaHttpResponse(200, html.toByteArray(gb18030), gb18030)
            }
        }

        val result = requireNotNull(DefaultNgaApi(session, transport).thread(42L, 10, 99L).getOrNull())

        assertEquals(listOf("11", "8", null), urls.map { it.queryParameter("__output") })
        assertTrue(urls.last().queryParameterNames.contains("noBBCode"))
        assertTrue(urls.all { it.queryParameter("tid") == "42" && it.queryParameter("page") == "10" })
        assertTrue(urls.all { it.queryParameter("authorid") == "99" })
        assertEquals("测试主题", result.title)
        assertEquals(3, result.actualPage)
        assertEquals(3, result.totalPages)
        assertTrue(result.isServerClamped)
        assertTrue(result.authorOnly)
        val reply = result.posts.single()
        assertEquals(123L, reply.pid)
        assertEquals(99L, reply.authorId)
        assertEquals("发言用户", reply.authorName)
        assertEquals("回帖正文", reply.contentHtml)
        assertEquals(1_700_000_001L, reply.postTime)
        assertEquals("https://img.nga.cn/attachments/mon_test/photo.jpg.medium.jpg", reply.images.single().previewUrl)
        assertEquals("https://img.nga.cn/attachments/mon_test/photo.jpg", reply.images.single().originalUrl)
    }

    @Test
    fun readsSinglePageHtmlWithoutAPagerWhenBothJsonFormatsAreTruncated() = runTest {
        val html = """
            <title>单页主题 NGA玩家社区</title>
            <script>commonui.postArg.setDefault(7,0,42,99,0,"","","")</script>
            <table>
                <tr id='post1strow0'>
                    <td><a id='postauthor0' href='/nuke.php?uid=99'>楼主</a></td>
                    <td><a id='pid0Anchor'></a><span class='postcontent'>主楼正文</span></td>
                </tr>
                <tr id='post1strow1'>
                    <td><a id='postauthor1' href='/nuke.php?uid=100'>用户</a></td>
                    <td><a id='pid123Anchor'></a><span class='postcontent'>回复正文</span></td>
                </tr>
            </table>
        """.trimIndent()
        val transport = object : NgaTransport {
            override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
                val body = if ("noBBCode" in url.queryParameterNames) html else """{"data":{"__R": ["""
                return NgaHttpResponse(200, body.toByteArray())
            }
        }
        val api = DefaultNgaApi(session, transport)

        val result = requireNotNull(api.thread(42L, 1).getOrNull())

        assertEquals(1, result.actualPage)
        assertEquals(1, result.totalPages)
        assertEquals(99L, result.opAuthorId)
        assertEquals(listOf(0, 1), result.posts.map { it.floor })
        assertEquals(listOf("主楼正文", "回复正文"), result.posts.map { it.contentHtml })
        assertTrue(api.thread(43L, 1).errorOrNull() is NgaError.Parse)
    }

    @Test
    fun anotherThreadsJsonIsNotShownForTheRequestedThread() = runTest {
        val api = DefaultNgaApi(session, StaticTransport(200, """{"data":{"__T":{"tid":42},"__R":[]}}"""))

        assertTrue(api.thread(43L, 1).errorOrNull() is NgaError.Parse)
    }

    @Test
    fun aLoginPageIsNotTreatedAsAnEmptyThread() = runTest {
        val api = DefaultNgaApi(session, StaticTransport(200, "<html><form>请先登录</form></html>"))

        assertTrue(api.thread(42L, 1).errorOrNull() is NgaError.Parse)
    }

    @Test
    fun cookieIsOnlyAttachedToNgaHttpsHosts() {
        val nga = "https://bbs.nga.cn/read.php?tid=1".toHttpUrl()
        val image = "https://img.nga.cn/a.jpg".toHttpUrl()
        val http = "http://bbs.nga.cn/read.php?tid=1".toHttpUrl()

        assertTrue(NgaUrlPolicy.shouldAttachCookie(nga, "a=b"))
        assertTrue(!NgaUrlPolicy.shouldAttachCookie(image, "a=b"))
        assertTrue(!NgaUrlPolicy.shouldAttachCookie(http, "a=b"))
    }

    private inner class RecordingTransport(
        private val authorOnlyTotalRows: Int = 240_740,
    ) : NgaTransport {
        val urls = CopyOnWriteArrayList<HttpUrl>()

        override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
            urls += url
            val requested = url.queryParameter("page")!!.toInt()
            val authorId = url.queryParameter("authorid")
            val totalRows = if (authorId != null) authorOnlyTotalRows else 240_740
            val pageSize = 20
            val totalPages = (totalRows + pageSize - 1) / pageSize
            val actual = requested.coerceAtMost(totalPages).coerceAtLeast(1)
            val body = if (authorId != null) {
                authorOnlyThreadJson(actual, totalRows)
            } else {
                threadJson(actual, totalRows)
            }
            return NgaHttpResponse(200, body.toByteArray(gb18030))
        }
    }

    private class StaticTransport(
        private val code: Int,
        private val body: String,
    ) : NgaTransport {
        val urls = CopyOnWriteArrayList<HttpUrl>()
        override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse {
            urls += url
            return NgaHttpResponse(code, body.toByteArray(Charset.forName("GB18030")))
        }
    }

    private fun collectionForumJson(): String {
        val data = JSONObject()
            .put("__T", JSONArray())
            .put("__ROWS", 10)
            .put("__T__ROWS_PAGE", 35)
            .put("__PAGE", 1)
            .put("__F", JSONObject()
                .put("fid", 510567)
                .put("name", "杂谈")
                .put("set_topic_tid", 47206901)
                .put("set_topic_subject", "[股市]技术分析"))
        return JSONObject().put("data", data).toString()
    }

    private fun threadJson(page: Int, totalRows: Int): String {
        val post = JSONObject()
            .put("pid", 0)
            .put("tid", 42)
            .put("authorid", 100)
            .put("lou", 0)
            .put("content", "测试正文")
        val data = JSONObject()
            .put(
                "__T",
                JSONObject()
                    .put("tid", 42)
                    .put("fid", 7)
                    .put("authorid", 100)
                    .put("author", "楼主")
                    .put("subject", "测试主题")
                    .put("replies", totalRows - 1),
            )
            .put("__R", JSONArray().put(post))
            .put("__U", JSONObject().put("100", JSONObject().put("uid", 100).put("username", "楼主")))
            .put("__ROWS", totalRows)
            .put("__R__ROWS_PAGE", 20)
            .put("__PAGE", page)
        return JSONObject().put("data", data).toString()
    }

    private fun authorOnlyThreadJson(page: Int, totalRows: Int): String {
        val post = JSONObject()
            .put("pid", 1000 + page)
            .put("tid", 42)
            .put("authorid", 100)
            .put("lou", page)
            .put("content", "楼主回复")
        val data = JSONObject()
            .put(
                "__T",
                JSONObject()
                    .put("tid", 42)
                    .put("fid", 7)
                    .put("authorid", 100)
                    .put("author", "楼主")
                    .put("subject", "测试主题")
                    .put("replies", 240739),
            )
            .put("__R", JSONArray().put(post))
            .put("__U", JSONObject().put("100", JSONObject().put("uid", 100).put("username", "楼主")))
            .put("__ROWS", totalRows)
            .put("__R__ROWS_PAGE", 20)
            .put("__PAGE", page)
        return JSONObject().put("data", data).toString()
    }
}
