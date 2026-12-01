package com.ngareader.data.nga

import com.ngareader.core.model.Post
import com.ngareader.core.model.ThreadPage
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/** Parses NGA's noBBCode page as data when both JSON responses are incomplete. */
internal object NgaThreadHtmlParser {
    // The web pager uses {0: URL, 1: total pages, 2: current page, 3: page size}.
    // The numeric keys are JavaScript syntax that Android's JSON parser rejects.
    private val webPager = Regex(
        """\bvar\s+__PAGE\s*=\s*\{\s*0\s*:\s*['"]([^'"]+)['"]\s*,\s*""" +
            """1\s*:\s*(\d+)\s*,\s*2\s*:\s*(\d+)\s*,\s*3\s*:\s*(\d+)\s*\}""",
    )
    private val usersCall = Regex("""(?m)^\s*commonui\.userInfo\.setAll\(\s*(?=\{)""")
    private val topicCall = Regex("""\bcommonui\.postArg\.setDefault\(\s*-?\d+,\s*\d+,\s*(\d+),\s*(\d+)""")
    private val threadId = Regex("""[?&]tid=(\d+)""")
    private val authorUid = Regex("""[?&]uid=(-?\d+)""")
    private val replyId = Regex("""^pid(\d+)Anchor$""")

    fun parse(
        response: NgaHttpResponse,
        tid: Long,
        requestedPage: Int,
        authorId: Long?,
        targetPid: Long? = null,
    ): ThreadPage {
        val document = Jsoup.parse(NgaParser.decode(response.body, response.charset))
        val scripts = document.select("script").map { it.data() }
        val postRows = document.select("tr[id^=post1strow], tr[id^=postrow]")

        val pagination = scripts.firstNotNullOfOrNull { webPager.find(it) }?.groupValues
        val topic = scripts.firstNotNullOfOrNull { topicCall.find(it)?.groupValues }
        val topicTid = topic?.get(1)?.toLongOrNull()
        // NGA omits the pager on single-page threads. Verify the topic and opening post.
        val singlePage = targetPid == null && topicTid == tid &&
            scripts.none { "__PAGE" in it } && postRows.any { it.selectFirst("a#pid0Anchor") != null }
        val htmlTid = pagination?.get(1)?.let { threadId.find(it)?.groupValues?.get(1)?.toLongOrNull() }
            ?: topicTid?.takeIf { singlePage || targetPid != null }
        val page = pagination?.get(3)?.toIntOrNull()?.takeIf { it in 1..PagePolicy.MAX_PAGE }
            ?: 1.takeIf { singlePage }
        require(htmlTid != null && (tid == 0L || htmlTid == tid) && (page != null || targetPid != null)) {
            "NGA 网页缺少主题分页信息"
        }
        val actualPage = page ?: requestedPage
        val totalPages = pagination?.get(2)?.toIntOrNull()?.takeIf { it > 0 }
            ?: 1.takeIf { singlePage }
        val pageSize = pagination?.get(4)?.toIntOrNull()?.takeIf { it in 1..1_000 } ?: 20
        val users = scripts.firstNotNullOfOrNull { it.readObjectAfter(usersCall) } ?: JSONObject()
        val opAuthorId = topic?.takeIf { it[1].toLongOrNull() == htmlTid }
            ?.get(2)?.toLongOrNull()?.takeIf { it > 0 }

        val posts = postRows.mapIndexedNotNull { index, row ->
            parsePost(row, htmlTid, (actualPage - 1) * pageSize + index, users, opAuthorId)
        }
        require(posts.isNotEmpty()) { "NGA 网页缺少可读取的楼层" }

        return ThreadPage(
            tid = htmlTid,
            title = document.title().substringBefore("NGA玩家社区").trim().trimEnd('-', '|', '_').trim(),
            requestedPage = requestedPage,
            actualPage = actualPage,
            totalPages = totalPages,
            totalPosts = null,
            authorOnly = authorId != null && authorId > 0,
            opAuthorId = opAuthorId,
            opAuthorName = opAuthorId?.let { NgaParser.displayAuthor(it, users) },
            posts = posts,
        )
    }

    private fun parsePost(row: Element, tid: Long, floor: Int, users: JSONObject, opAuthorId: Long?): Post? {
        val anchor = row.selectFirst("a[id^=pid]") ?: return null
        val pid = replyId.matchEntire(anchor.id())?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val body = row.selectFirst(".postcontent") ?: return null
        val author = row.selectFirst("a[id^=postauthor]")
        val uid = authorUid.find(author?.attr("href").orEmpty())
            ?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val date = row.selectFirst("[id^=postdate], .postdatec")

        body.select("script, style, noscript").remove()
        val rawContent = body.html()
        return Post(
            pid = pid,
            tid = tid,
            floor = if (pid == 0L) 0 else floor.coerceAtLeast(1),
            authorId = uid,
            authorName = NgaParser.displayAuthor(uid, users).let { name ->
                if (name.startsWith("UID ")) author?.text()?.takeIf { it.isNotBlank() } ?: name else name
            },
            contentHtml = NgaParser.cleanContent(rawContent),
            postTime = date?.let { NgaPostTime.parse(it.attr("title")) ?: NgaPostTime.parse(it.text()) },
            isOp = opAuthorId != null && uid == opAuthorId,
            images = NgaParser.extractImages(JSONObject(), rawContent),
            avatarUrl = NgaParser.avatar(uid, users)
                ?: row.selectFirst("img[id^=postauthoravatar]")?.attr("src")
                    ?.takeIf { uid > 0 && NgaParser.displayAuthor(uid, users) != "匿名用户" }
                    ?.let(NgaParser::avatarUrl),
            richContent = rawContent,
        )
    }

    private fun String.readObjectAfter(marker: Regex): JSONObject? {
        val start = marker.find(this)?.range?.last?.plus(1) ?: return null
        return try {
            JSONTokener(substring(start)).nextValue() as? JSONObject
        } catch (_: JSONException) {
            null
        }
    }
}
