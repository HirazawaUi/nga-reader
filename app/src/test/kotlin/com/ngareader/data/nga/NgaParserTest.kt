package com.ngareader.data.nga

import com.ngareader.core.model.NgaError
import com.ngareader.core.model.PostImage
import com.ngareader.ui.common.HtmlText
import java.nio.charset.Charset
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NgaParserTest {
    private val gb18030: Charset = Charset.forName("GB18030")

    @Test
    fun htmlAcEmoticonsStayOutOfTheAttachmentGrid() {
        val source = """
            前<img src='//img4.nga.178.com/ngabbs/post/smile/ac39.png' class='smile_ac'>后
            <img src='/ngabbs/post/smile/a2_27.png' class='smile_a2'>
            <img src='https://example.com/ngabbs/post/smile/ac39.png'>
            [img]https://img.nga.cn/attachments/picture.png[/img]
        """.trimIndent()

        assertEquals(
            listOf("https://img.nga.cn/attachments/picture.png", "https://example.com/ngabbs/post/smile/ac39.png"),
            NgaParser.extractImages(JSONObject(), source).map { it.previewUrl },
        )
        assertEquals(
            listOf("https://example.com/ngabbs/post/smile/ac39.png", "https://img.nga.cn/attachments/picture.png"),
            HtmlText.imageUrls(source),
        )
    }

    @Test
    fun pairsNGAThumbnailsWithTheOriginalWithoutRewritingExternalImages() {
        val source = """
            [img]./mon_2601/photo.png.thumb_ss.webp?token=a%2Bb[/img]
            <img src='https://example.org/upload.png.medium.jpg'>
            <img src='about:blank' data-srclazy='./mon_2601/lazy.jpg.medium.jpg'
                data-srcorg='https://img2.nga.cn/attachments/mon_2601/lazy-original.jpg?x=1&amp;y=2'>
            <img src='about:blank'>
            [img]./mon_2601/photo.png?token=a%2Bb[/img]
        """.trimIndent()
        assertEquals(listOf(
            PostImage(
                "https://img.nga.cn/attachments/mon_2601/photo.png.thumb_ss.webp?token=a%2Bb",
                "https://img.nga.cn/attachments/mon_2601/photo.png?token=a%2Bb",
            ),
            PostImage("https://example.org/upload.png.medium.jpg", "https://example.org/upload.png.medium.jpg"),
            PostImage(
                "https://img.nga.cn/attachments/mon_2601/lazy.jpg.medium.jpg",
                "https://img2.nga.cn/attachments/mon_2601/lazy-original.jpg?x=1&y=2",
            ),
        ), NgaParser.extractImages(JSONObject(), source))
    }

    @Test
    fun parsesThreadWithOpByNumericUidAndImages() {
        val root = JSONObject(threadJson(page = 10000))
        val page = NgaParser.parseThread(root, tid = 42L, requestedPage = 10000, authorOnly = false)

        assertEquals(10000, page.actualPage)
        assertEquals(12037, page.totalPages)
        assertEquals(100L, page.opAuthorId)
        assertEquals(2, page.posts.size)
        assertTrue(page.posts[0].isOp)
        assertFalse(page.posts[1].isOp)
        assertEquals("楼主甲", page.posts[0].authorName)
        assertEquals("回复者乙", page.posts[1].authorName)
        assertEquals(2, page.posts[0].images.size)
        assertTrue(page.posts[0].images.all { it.previewUrl.startsWith("https://") })
        assertEquals(1, page.posts[0].comments.size)
        assertEquals(1_700_000_000L, page.posts[0].postTime)
        assertEquals(1_700_000_001L, page.posts[1].postTime)
        assertEquals(1_700_000_002L, page.posts[0].comments.single().postTime)
    }

    @Test
    fun decodesUtf8Output11AndFallsBackToDataPage() {
        val json = """{"data":{"__T":{"authorid":100,"author":"楼主","subject":"UTF-8 标题"},"__R":[{"pid":1,"authorid":100,"lou":0,"content":"中文正文"}],"__U":{"100":{"uid":100,"username":"楼主"}},"__ROWS":40,"__R__ROWS_PAGE":20,"page":2}}"""
        val root = NgaParser.parseRoot(json.toByteArray(Charsets.UTF_8)) ?: error("root")
        val page = NgaParser.parseThread(root, 1L, requestedPage = 1, authorOnly = false)
        assertEquals("UTF-8 标题", page.title)
        assertEquals("中文正文", page.posts.single().contentHtml)
        assertEquals(2, page.actualPage)
    }

    @Test
    fun readsLegacyJavaScriptPayloadWithoutLosingTextOrExistingEscapes() {
        val json = """{"data":{"__T":{"subject":"测试帖子"},"__R":{"0":{"content":"正文\x21<TAB>第二段 \\x21 \"引号\""}}}}"""
            .replace("<TAB>", "\t")
        val javascript = "\uFEFF\nwindow.script_muti_get_var_store = $json;"
        val root = requireNotNull(NgaParser.parseRoot(javascript.toByteArray(gb18030), gb18030))
        val page = NgaParser.parseThread(root, 42L, requestedPage = 1, authorOnly = false)

        assertEquals("测试帖子", page.title)
        assertEquals("正文! 第二段 \\x21 \"引号\"", page.posts.single().contentHtml)
    }

    @Test
    fun preservesValidUtf8ReplacementCharactersWithoutRedecodingChinese() {
        val json = """{"data":{"__T":{"subject":"中文 � 标题"},"__R":[]}}"""
        val root = requireNotNull(NgaParser.parseRoot(json.toByteArray(Charsets.UTF_8)))

        assertEquals(
            "中文 � 标题",
            NgaParser.parseThread(root, 42L, requestedPage = 1, authorOnly = false).title,
        )
    }

    @Test
    fun parsesAnonymousDisplayNameWithoutUsingItAsIdentity() {
        val root = JSONObject(threadJson(page = 1, anonymousSecond = true))
        val page = NgaParser.parseThread(root, tid = 42L, requestedPage = 1, authorOnly = false)

        assertEquals(200L, page.posts[1].authorId)
        assertEquals("匿名用户", page.posts[1].authorName)
        assertFalse(page.posts[1].isOp)
    }

    @Test
    fun parsesForumPageAndTotalPages() {
        val root = JSONObject(forumJson(totalThreads = 700, page = 2))
        val page = NgaParser.parseForumPage(root, requestedPage = 2)

        assertEquals(2, page.page)
        assertEquals(20, page.totalPages)
        assertEquals(1, page.threads.size)
        assertEquals(42L, page.threads[0].tid)
    }

    @Test
    fun parsesProfile() {
        val root = JSONObject(
            """{"data":{"0":{"uid":42,"username":"当前账号"}}}""",
        )
        val identity = NgaParser.parseProfile(root, expectedUid = 42L)
        assertEquals(42L, identity?.uid)
        assertEquals("当前账号", identity?.username)
    }

    @Test
    fun parsesProfileArrayForm() {
        val root = JSONObject(
            """{"data":[{"uid":42,"username":"当前账号"}],"time":1}""",
        )
        val identity = NgaParser.parseProfile(root, expectedUid = 42L)
        assertEquals(42L, identity?.uid)
        assertEquals("当前账号", identity?.username)
    }

    @Test
    fun parsesFullForumCatalogWithCategoriesAndGroups() {
        val json = """
            {"result":[
              {"id":0,"name":"网事杂谈","groups":[
                {"name":"网事杂谈","forums":[
                  {"fid":-7,"name":"网事杂谈"},
                  {"fid":"-7955747","name":"晴风村"}
                ]}
              ]},
              {"id":1,"name":"游戏","groups":[
                {"name":"魔兽世界","forums":[
                  {"fid":7,"name":"艾泽拉斯议事厅"},
                  {"fid":459,"name":"守望先锋"}
                ]}
              ]}
            ]}
        """.trimIndent()
        val forums = NgaParser.parseForums(JSONObject(json))
        assertEquals(4, forums.size)
        assertEquals("网事杂谈", forums.first { it.fid == -7 }.category)
        assertEquals("魔兽世界", forums.first { it.fid == 7 }.group)
    }

    @Test
    fun parsesTopicCollectionAsStid() {
        val json = """
            {"data":{"__T":[],"__ROWS":10,"__T__ROWS_PAGE":35,"__PAGE":1,
              "__F":{"fid":510567,"name":"杂谈","set_topic_tid":47206901,
                "set_topic_subject":"[股市]技术分析","sub_forums":{
                  "t47206901":[47206901,"[股市]技术分析",null,null,8208]
                }}}}
        """.trimIndent()
        val page = NgaParser.parseForumPage(JSONObject(json), 1)
        assertEquals(47206901, page.forum?.fid)
        assertEquals(47206901, page.forum?.stid)
        assertEquals(47206901, page.forum?.subForums?.single()?.stid)
        assertEquals(510567, page.forum?.parentFid)
        assertEquals("[股市]技术分析", page.forum?.name)
    }

    @Test
    fun parsesSubForumsFromForumPage() {
        val json = """
            {"data":{"__T":{"authorid":100,"author":"楼主","subject":"主题"},
              "__R":[],"__U":{},"__ROWS":10,"__R__ROWS_PAGE":20,"__PAGE":1,
              "__F":{"fid":-7,"name":"网事杂谈","sub_forums":{
                "570":[570,"优惠信息 购物指南",null,1,2],
                "-522474":[-522474,"体育综合讨论","介绍",1,2]
              }}}}
        """.trimIndent()
        val page = NgaParser.parseForumPage(JSONObject(json), 1)
        assertEquals(-7, page.forum?.fid)
        assertEquals(2, page.forum?.subForums?.size)
        assertTrue(page.forum?.subForums?.any { it.name == "优惠信息 购物指南" } == true)
    }

    @Test
    fun classifiesErrorShapes() {
        assertTrue(NgaParser.parseError(JSONObject("""{"error":["1:未登录"]}""")) is NgaError.Unauthorized)
        assertTrue(NgaParser.parseError(JSONObject("""{"error":{"0":"访客不能直接访问"}}""")) is NgaError.Forbidden)
        assertTrue(NgaParser.parseError(JSONObject("""{"data":{"__MESSAGE":{"1":"请重新登录"}}}""")) is NgaError.Unauthorized)
    }

    @Test
    fun normalizesRelativeAndNgaHttpImages() {
        assertEquals(
            "https://img.nga.cn/attachments/mon_1/test.jpg",
            NgaParser.normalizeImageUrl("./mon_1/test.jpg"),
        )
        assertEquals(
            "https://img.nga.cn/attachments/mon_1/test.jpg",
            NgaParser.normalizeImageUrl("http://img.nga.cn/attachments/mon_1/test.jpg"),
        )
        assertEquals(
            "https://example.test/pic.jpg",
            NgaParser.normalizeImageUrl("https://example.test/pic.jpg"),
        )
    }

    private fun threadJson(
        page: Int,
        anonymousSecond: Boolean = false,
    ): String {
        val users = JSONObject()
            .put(
                "100",
                JSONObject()
                    .put("uid", 100)
                    .put("username", "楼主甲"),
            )
            .put(
                "200",
                JSONObject()
                    .put("uid", 200)
                    .put("username", if (anonymousSecond) "#anony_1234567890" else "回复者乙"),
            )
        val posts = JSONArray()
            .put(
                JSONObject()
                    .put("pid", 0)
                    .put("tid", 42)
                    .put("authorid", 100)
                    .put("lou", 0)
                    .put("postdatetimestamp", 1_700_000_000)
                    .put(
                        "content",
                        "第一楼<br/>[img]./mon_202501/01/test.jpg[/img]" +
                            "<img src=\"https://example.test/other.png\"/>",
                    )
                    .put(
                        "comment",
                        JSONObject().put(
                            "0",
                            JSONObject()
                                .put("pid", 9)
                                .put("authorid", 300)
                                .put("postdate", "2023-11-15 06:13:22")
                                .put("content", "评论内容"),
                        ),
                    ),
            )
            .put(
                JSONObject()
                    .put("pid", 7)
                    .put("tid", 42)
                    .put("authorid", 200)
                    .put("lou", 1)
                    .put("postdatetimestamp", 1_700_000_001)
                    .put("content", "第二楼回复"),
            )
        val data = JSONObject()
            .put(
                "__T",
                JSONObject()
                    .put("tid", 42)
                    .put("fid", 7)
                    .put("authorid", 100)
                    .put("author", "楼主甲")
                    .put("subject", "测试主题")
                    .put("replies", 240739),
            )
            .put("__R", posts)
            .put("__U", users)
            .put("__F", JSONObject().put("name", "测试版面"))
            .put("__ROWS", 240740)
            .put("__R__ROWS", 20)
            .put("__R__ROWS_PAGE", 20)
            .put("__PAGE", page)
        return JSONObject().put("data", data).toString()
    }

    private fun forumJson(totalThreads: Int, page: Int): String {
        val threads = JSONArray().put(
            JSONObject()
                .put("tid", 42)
                .put("fid", 7)
                .put("authorid", 100)
                .put("author", "楼主甲")
                .put("subject", "测试主题")
                .put("replies", 3)
                .put("lastpost", 1_700_000_002),
        )
        val data = JSONObject()
            .put("__T", threads)
            .put("__T__ROWS_PAGE", 35)
            .put("__ROWS", totalThreads)
            .put("__PAGE", page)
        return JSONObject().put("data", data).toString()
    }
}
