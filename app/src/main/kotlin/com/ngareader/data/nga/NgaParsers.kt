package com.ngareader.data.nga

import com.ngareader.core.model.FavoriteFolder
import com.ngareader.core.model.FavoriteFolders
import com.ngareader.core.model.Forum
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.Post
import com.ngareader.core.model.PostComment
import com.ngareader.core.model.PostImage
import com.ngareader.core.model.ThreadPage
import com.ngareader.core.model.ThreadSummary
import com.ngareader.core.model.UserIdentity
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

/** Latest-wins request generation shared by the reader/UI and tests. */
class LatestRequestGate {
    private val generation = AtomicLong(0L)

    fun begin(): Long = generation.incrementAndGet()

    fun isLatest(token: Long): Boolean = token == generation.get()
}

object NgaParser {
    private val GB18030: Charset = Charset.forName("GB18030")
    private val PREFIX = Regex("""^\s*window\.script_muti_get_var_store\s*=\s*""")
    private val IMG_UBB = Regex("""\[img(?:=[^\]]*)?\](.*?)\[/img\]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val URL_SCHEME = Regex("""^[a-z][a-z\d+.-]*:""", RegexOption.IGNORE_CASE)
    private val HTML_TAG = Regex("""<[^>]+>""")
    private val MULTI_SPACE = Regex("""[ \t\r\f\u00a0]+""")

    internal fun decode(bytes: ByteArray, charset: Charset?): String {
        if (charset == GB18030 || charset?.name()?.equals("GBK", ignoreCase = true) == true) {
            return bytes.toString(GB18030)
        }
        return try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            bytes.toString(GB18030)
        }
    }

    fun parseRoot(bytes: ByteArray, charset: Charset? = null): JSONObject? {
        val text = PREFIX.replaceFirst(decode(bytes, charset).trimStart().removePrefix("\uFEFF"), "")
            .trimStart()
        if (!text.startsWith('{')) return null
        return try {
            val value = JSONTokener(normalizeJsonStrings(text)).nextValue()
            value as? JSONObject
        } catch (_: Exception) {
            null
        }
    }

    // NGA's legacy JavaScript response can contain literal tabs and \xNN escapes.
    // Translate only inside quoted strings and preserve existing escapes.
    private fun normalizeJsonStrings(text: String): String = buildString(text.length) {
        var inString = false
        var index = 0
        while (index < text.length) {
            val char = text[index++]
            when {
                char == '"' -> {
                    inString = !inString
                    append(char)
                }
                inString && char == '\\' && index < text.length -> {
                    val escaped = text[index++]
                    if (escaped == 'x' && index + 1 < text.length &&
                        text[index].digitToIntOrNull(16) != null &&
                        text[index + 1].digitToIntOrNull(16) != null
                    ) {
                        append("\\u00")
                        append(text[index++])
                        append(text[index++])
                    } else {
                        append(char)
                        append(escaped)
                    }
                }
                inString && char < ' ' -> {
                    append("\\u00")
                    append(char.code.toString(16).padStart(2, '0'))
                }
                else -> append(char)
            }
        }
    }

    fun errorMessage(root: JSONObject): String? {
        val error = if (root.has("error") && !root.isNull("error")) root.opt("error") else null
        val errorText = collectText(error)
        if (!errorText.isNullOrBlank()) return errorText
        val data = root.optJSONObject("data") ?: return null
        val message = data.opt("__MESSAGE")
        return collectText(message)
    }

    fun isUnauthorized(message: String): Boolean {
        val text = message.lowercase(Locale.ROOT)
        return listOf("未登录", "请登录", "重新登录", "登录已过期", "登录失效", "会话过期", "not logged in", "unauthorized")
            .any { text.contains(it) }
    }

    fun isForbidden(message: String): Boolean {
        val text = message.lowercase(Locale.ROOT)
        return text.contains("访客不能") || text.contains("无权限") || text.contains("禁止访问") || text.contains("forbidden")
    }

    fun parseForums(root: JSONObject): List<Forum> {
        val forums = linkedMapOf<Int, Forum>()

        // Prefer the full catalog when a board also appears in recommendations.
        forEachObject(root.optJSONArray("result")) { category ->
            val name = category.optString("name", "").trim().ifBlank { null }
            addForumGroups(forums, category.optJSONArray("groups"), name)
        }
        val recommendations = root.optJSONObject("forum_recommend")?.optJSONArray("groups")
        addForumGroups(forums, recommendations, "推荐")

        return forums.values.toList()
    }

    private fun addForumGroups(
        forums: MutableMap<Int, Forum>,
        groups: JSONArray?,
        category: String?,
    ) {
        forEachObject(groups) { group ->
            val groupName = group.optString("name", "").trim().ifBlank { null }
            forEachObject(group.optJSONArray("forums")) eachForum@{ row ->
                val fid = readFid(row.opt("fid")) ?: return@eachForum
                val name = row.optString("name", "").trim()
                if (name.isNotEmpty()) {
                    forums.putIfAbsent(fid, Forum(fid, name, group = groupName, category = category))
                }
            }
        }
    }

    private fun readFid(value: Any?): Int? = when (value) {
        is Number -> value.toInt().takeIf { it != 0 }
        is String -> value.toIntOrNull()?.takeIf { it != 0 }
        else -> null
    }

    private fun parseSubForums(forum: JSONObject?): List<Forum> {
        val sub = forum?.optJSONObject("sub_forums") ?: return emptyList()
        val result = mutableListOf<Forum>()
        for (key in sub.keys()) {
            val value = sub.opt(key)
            val array = value as? JSONArray ?: continue
            val fid = readFid(array.opt(0)) ?: continue
            val name = array.optString(1, "").trim()
            if (name.isEmpty()) continue
            val info = array.optString(2, "").trim().ifBlank { null }
            val isCollection = key.startsWith("t")
            result += Forum(
                fid = fid,
                name = name,
                group = info,
                stid = fid.takeIf { isCollection },
            )
        }
        return result
    }

    fun parseForumPage(root: JSONObject, requestedPage: Int, replies: Boolean = false): ForumPage {
        val data = requireNotNull(root.optJSONObject("data"))
        val totalRows = data.optLong("__ROWS", 0L).takeIf { it > 0L }
        val pageSize = data.optInt(if (replies) "__R__ROWS_PAGE" else "__T__ROWS_PAGE", 0)
            .takeIf { it > 0 } ?: data.optInt("__T__ROWS_PAGE", 0).takeIf { it > 0 }
        val totalPages = PagePolicy.totalPages(totalRows, pageSize)
        val topics = data.opt("__T")
        val rows = if (replies) data.opt("__R") ?: topics else topics
        val users = data.optJSONObject("__U") ?: JSONObject()
        val threads = mutableListOf<ThreadSummary>()
        forEachObject(rows) { row ->
            val rawId = row.optString("tid")
            val tid = rawId.substringBefore('_').toLongOrNull() ?: 0L
            if (tid <= 0L) return@forEachObject
            val topic = (topics as? JSONObject)?.optJSONObject(tid.toString())
            val authorId = row.optLong("authorid", 0L)
            threads += ThreadSummary(
                tid = tid,
                fid = row.optInt("fid", 0),
                title = cleanText(row.optString("subject", "").ifBlank { topic?.optString("subject").orEmpty() }),
                authorId = authorId,
                authorName = cleanText(row.optString("author", "")).ifBlank {
                    if (authorId == 0L) "" else displayAuthor(authorId, users)
                },
                replyCount = row.optInt("replies", 0),
                lastPostTime = row.optLong("lastpost", 0L).takeIf { it > 0L },
                pid = (row.optLong("pid").takeIf { it > 0 }
                    ?: rawId.substringAfter('_', "").toLongOrNull() ?: 0L).coerceAtLeast(0L),
                excerpt = cleanContent(readContent(row)).take(160),
            )
        }
        val forumObject = data.optJSONObject("__F")
        val forumFid = forumObject?.let { readFid(it.opt("fid")) }
        val collectionId = forumObject?.let { readFid(it.opt("set_topic_tid")) }
        val collectionName = forumObject?.optString("set_topic_subject", "")?.trim().orEmpty()
        val forumName = forumObject?.optString("name", "")?.trim().orEmpty()
        val forum = when {
            collectionId != null -> Forum(
                fid = collectionId,
                name = collectionName.ifBlank { forumName },
                subForums = parseSubForums(forumObject),
                stid = collectionId,
                parentFid = forumFid,
            )
            forumFid != null -> Forum(
                fid = forumFid,
                name = forumName,
                subForums = parseSubForums(forumObject),
            )
            else -> null
        }
        return ForumPage(
            forum = forum,
            page = actualPage(data, requestedPage),
            totalPages = totalPages,
            totalThreads = totalRows?.toInt(),
            threads = threads,
        )
    }

    fun parseThread(root: JSONObject, tid: Long, requestedPage: Int, authorOnly: Boolean): ThreadPage {
        val data = requireNotNull(root.optJSONObject("data")) { "NGA 主题响应缺少 data" }
        val rows = data.opt("__R")
        require(rows is JSONArray || rows is JSONObject || data.optInt("__R__ROWS", -1) == 0) {
            "NGA 主题响应缺少楼层列表"
        }
        val meta = data.optJSONObject("__T") ?: JSONObject()
        val replyRows = (rows as? JSONObject)?.takeIf { it.has("pid") }?.let { JSONArray().put(it) } ?: rows
        val actualTid = meta.optLong("tid").takeIf { it > 0 } ?: tid.takeIf { it > 0 }
            ?: when (replyRows) {
                is JSONObject -> replyRows.keys().asSequence().firstNotNullOfOrNull { key ->
                    replyRows.optJSONObject(key)?.optLong("tid")?.takeIf { it > 0 }
                }
                is JSONArray -> (0 until replyRows.length()).firstNotNullOfOrNull { index ->
                    replyRows.optJSONObject(index)?.optLong("tid")?.takeIf { it > 0 }
                }
                else -> null
            } ?: tid
        val opAuthorId = meta.optLong("authorid", 0L).takeIf { it > 0L }
        val opAuthorName = cleanText(meta.optString("author", "")).takeIf { it.isNotEmpty() }
        val title = cleanText(meta.optString("subject", ""))
        val totalRows = data.optLong("__ROWS", 0L).takeIf { it > 0L }
        val pageSize = data.optInt("__R__ROWS_PAGE", 0).takeIf { it > 0 }
        val totalPages = PagePolicy.totalPages(totalRows, pageSize)
        val users = data.optJSONObject("__U") ?: JSONObject()
        val posts = mutableListOf<Post>()
        forEachObject(replyRows) { row ->
            posts += parsePost(row, users, actualTid, opAuthorId, fallbackFloor = posts.size)
        }
        return ThreadPage(
            tid = actualTid,
            title = title,
            requestedPage = requestedPage,
            actualPage = actualPage(data, requestedPage),
            totalPages = totalPages,
            totalPosts = totalRows?.toInt(),
            authorOnly = authorOnly,
            opAuthorId = opAuthorId,
            opAuthorName = opAuthorName,
            posts = posts,
        )
    }

    private fun actualPage(data: JSONObject, requestedPage: Int): Int =
        data.optInt("__PAGE", 0).takeIf { it > 0 }
            ?: data.optInt("page", requestedPage).takeIf { it > 0 }
            ?: requestedPage

    private fun parsePost(
        row: JSONObject,
        users: JSONObject,
        tid: Long,
        opAuthorId: Long?,
        fallbackFloor: Int,
    ): Post {
        val authorId = row.optLong("authorid", 0L)
        val rawContent = readContent(row)
        val content = runCatching { cleanContent(rawContent) }.getOrDefault(rawContent)
        val images = runCatching { extractImages(row, rawContent) }.getOrDefault(emptyList())
        val comments = mutableListOf<PostComment>()
        forEachObject(row.opt("comment")) { comment ->
            comments += parseComment(comment, users)
        }

        return Post(
            pid = row.optLong("pid", 0L),
            tid = row.optLong("tid", tid).takeIf { it > 0L } ?: tid,
            floor = row.optInt("lou", fallbackFloor).coerceAtLeast(0),
            authorId = authorId,
            authorName = displayAuthor(authorId, users),
            contentHtml = content,
            postTime = postTime(row),
            isOp = opAuthorId != null && authorId == opAuthorId,
            images = images,
            comments = comments,
            avatarUrl = avatar(authorId, users),
            richContent = rawContent,
        )
    }

    private fun parseComment(row: JSONObject, users: JSONObject): PostComment {
        val authorId = row.optLong("authorid", 0L)
        val rawContent = readContent(row)
        return PostComment(
            pid = row.optLong("pid", 0L),
            authorId = authorId,
            authorName = displayAuthor(authorId, users),
            contentHtml = runCatching { cleanContent(rawContent) }.getOrDefault(rawContent),
            avatarUrl = avatar(authorId, users),
            richContent = rawContent,
            postTime = postTime(row),
        )
    }

    private fun postTime(row: JSONObject): Long? =
        row.optLong("postdatetimestamp", 0L).takeIf { it > 0L }
            ?: NgaPostTime.parse(row.optString("postdate"))

    fun parseProfile(root: JSONObject, expectedUid: Long): UserIdentity? {
        val data = root.opt("data") ?: return null
        val objectValue = when (data) {
            is JSONObject -> data.takeIf { it.has("username") } ?: data.optJSONObject(expectedUid.toString())
                ?: data.optJSONObject("0")
                ?: findFirstUserObject(data)
            is JSONArray -> (0 until data.length())
                .mapNotNull { data.optJSONObject(it) }
                .firstOrNull { it.optLong("uid") == expectedUid && it.has("username") }
            else -> null
        } ?: return null
        val uid = objectValue.optLong("uid", expectedUid).takeIf { it > 0L } ?: expectedUid
        val username = cleanText(objectValue.optString("username", ""))
        if (uid != expectedUid || username.isEmpty() || username.startsWith("#anony_")) return null
        return UserIdentity(
            uid, username, avatarUrl(objectValue.optString("avatar")),
            cleanContent(objectValue.optString("signature").ifBlank { objectValue.optString("sign") }),
        )
    }

    fun parseFavoriteFolders(root: JSONObject): FavoriteFolders {
        val data = root.opt("data")
        val entries = when (data) {
            is JSONObject -> data.opt("0")
            is JSONArray -> data.opt(0)
            else -> null
        }
        require(entries is JSONObject || entries is JSONArray) { "NGA 响应缺少收藏夹列表" }
        val folders = mutableListOf<FavoriteFolder>()
        forEachObject(entries) { row ->
            val id = row.optInt("id", Int.MIN_VALUE)
            if (id > 0) {
                folders += FavoriteFolder(
                    id, cleanText(row.optString("name")).ifBlank { "默认收藏夹" }, row.optInt("length").coerceAtLeast(0),
                )
            }
        }
        val more = when (data) {
            is JSONObject -> data.opt("1")
            is JSONArray -> data.opt(1)
            else -> null
        }
        return FavoriteFolders(folders, more.toString().lowercase(Locale.ROOT) !in setOf("null", "0", "false", ""))
    }

    fun parseError(root: JSONObject): NgaError? {
        val message = errorMessage(root) ?: return null
        val detail = root.optJSONObject("data")?.optJSONObject("__MESSAGE")?.optString("1")
        return when {
            isUnauthorized(message) -> NgaError.Unauthorized(message)
            message.removePrefix("2048:").trim() == "版面关闭" || detail == "版面关闭" ->
                NgaError.ForumClosed(message)
            isForbidden(message) -> NgaError.Forbidden(message)
            else -> NgaError.Server(0, message)
        }
    }

    internal fun extractImages(row: JSONObject, content: String): List<PostImage> {
        val images = mutableListOf<PostImage>()
        IMG_UBB.findAll(content).forEach { match ->
            normalizeImageUrl(match.groupValues[1])?.let { images += NgaAttachmentImages.image(it) }
        }
        if (content.contains("<img", ignoreCase = true)) {
            for (element in Jsoup.parseBodyFragment(content).select("img")) {
                if (NgaAcEmoticons.fromImageUrl(element.attr("src")) != null) continue
                val original = sequenceOf("data-srcorg", "data-apporg")
                    .firstNotNullOfOrNull { normalizeImageUrl(element.attr(it)) }
                val preview = sequenceOf("src", "data-srclazy", "data-srcnolazy", "data-appinit", "data-usethumb")
                    .firstNotNullOfOrNull { normalizeImageUrl(element.attr(it)) }
                    ?: original ?: continue
                if (NgaAcEmoticons.fromImageUrl(preview) == null) {
                    images += NgaAttachmentImages.image(preview, original)
                }
            }
        }
        forEachObject(row.opt("attachs")) { attachment ->
            normalizeImageUrl(attachment.optString("attachurl", ""))?.let { images += NgaAttachmentImages.image(it) }
        }
        return images.distinctBy { it.originalUrl }
    }

    fun normalizeImageUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var value = Parser.unescapeEntities(raw.trim(), true)
        val scheme = URL_SCHEME.find(value)?.value?.lowercase(Locale.ROOT)
        if (scheme != null && scheme != "https:" && scheme != "http:") return null
        if (value.startsWith("//")) value = "https:$value"
        if (value.startsWith("./")) {
            value = "https://img.nga.cn/attachments/" + value.removePrefix("./")
        } else if (value.startsWith("/attachments/")) {
            value = "https://img.nga.cn$value"
        } else if (value.startsWith("/")) {
            value = "https://img.nga.cn/attachments" + value
        } else if (!value.startsWith("http://", ignoreCase = true) && !value.startsWith("https://", ignoreCase = true)) {
            if (scheme != null) return null
            value = "https://img.nga.cn/attachments/" + value
        }
        if (value.startsWith("http://", ignoreCase = true)) {
            val host = value.substringAfter("://").substringBefore('/').lowercase(Locale.ROOT)
            if (host == "img.nga.cn" || host == "img.nga.178.com" ||
                host == "img.ngacn.cc" || host == "pic1.178.com"
            ) {
                value = "https://" + value.substringAfter("://")
            }
        }
        return value
    }

    fun cleanText(raw: String): String {
        return raw
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(MULTI_SPACE, " ")
            .trim()
    }

    fun cleanContent(raw: String): String = cleanText(
        raw.replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</p>""", RegexOption.IGNORE_CASE), "\n")
            .replace(HTML_TAG, "")
            .replace(IMG_UBB, "")
            .replace(Regex("""\[url\](.*?)\[/url\]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "$1")
            .replace(Regex("""\[/?(b|i|u|size|color|quote|collapse|list|\*|pid|tid|uid)[^\]]*\]""", RegexOption.IGNORE_CASE), ""),
    )

    private fun readContent(row: JSONObject): String {
        return when (val value = row.opt("content")) {
            null, JSONObject.NULL -> ""
            is String -> value
            else -> value.toString()
        }
    }

    internal fun displayAuthor(authorId: Long, users: JSONObject): String {
        val user = users.optJSONObject(authorId.toString())
        val raw = user?.optString("username", "")?.takeIf { it.isNotBlank() } ?: ""
        if (authorId < 0 || raw.startsWith("#anony_")) {
            return "匿名用户"
        }
        return cleanText(raw).ifEmpty { "UID $authorId" }
    }

    internal fun avatar(authorId: Long, users: JSONObject): String? =
        users.optJSONObject(authorId.toString())?.takeIf {
            authorId > 0 && !it.optString("username").startsWith("#anony_")
        }?.optString("avatar")?.let(::avatarUrl)

    internal fun avatarUrl(raw: String): String? {
        val value = raw.trim().replace("\\/", "/").replace("&amp;", "&")
        val first = if (value.startsWith("{") || value.startsWith("[")) {
            AVATAR_IN_HISTORY.find(value)?.value ?: return null
        } else value.substringBefore("|")
        val candidate = first.trim()
        val url = when {
            candidate.startsWith("//") -> "https:$candidate"
            candidate.startsWith("/") -> "https://img.nga.cn$candidate"
            candidate.startsWith("http://", ignoreCase = true) || candidate.startsWith("https://", ignoreCase = true) -> candidate
            AVATAR_CDN_WITHOUT_SCHEME.containsMatchIn(candidate) -> "https://$candidate"
            candidate.removePrefix("./").startsWith("avatars/") -> "https://img.nga.cn/${candidate.removePrefix("./")}"
            else -> return null
        }.toHttpUrlOrNull() ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        if (LEGACY_AVATAR_CDN.matches(url.host)) {
            val host = if (url.encodedPath.startsWith("/ngabbs/")) "img4.nga.cn" else "img.nga.cn"
            return url.newBuilder().scheme("https").host(host).build().toString()
        }
        if (url.isHttps) return url.toString()
        return url.takeIf { CURRENT_AVATAR_CDN.matches(it.host) }
            ?.newBuilder()?.scheme("https")?.build()?.toString()
    }

    private val AVATAR_IN_HISTORY = Regex("""https?://[^"\s}|]+""", RegexOption.IGNORE_CASE)
    private val CURRENT_AVATAR_CDN = Regex("""img\d*\.nga\.cn""")
    private val LEGACY_AVATAR_CDN = Regex("""img\d*\.(nga\.178\.com|ngacn\.cc|ngabbs\.com)""")
    private val AVATAR_CDN_WITHOUT_SCHEME =
        Regex("""^img\d*\.(nga\.cn|nga\.178\.com|ngacn\.cc|ngabbs\.com)/""", RegexOption.IGNORE_CASE)

    private fun forEachObject(value: Any?, block: (JSONObject) -> Unit) {
        when (value) {
            is JSONArray -> for (i in 0 until value.length()) {
                value.optJSONObject(i)?.let(block)
            }
            is JSONObject -> for (key in value.keys()) {
                value.optJSONObject(key)?.let(block)
            }
        }
    }

    private fun findFirstUserObject(data: JSONObject): JSONObject? {
        for (key in data.keys()) {
            val value = data.optJSONObject(key) ?: continue
            if (value.has("uid") && value.has("username")) return value
        }
        return null
    }

    private fun collectText(value: Any?): String? {
        return when (value) {
            null, JSONObject.NULL -> null
            is String -> value.takeIf { it.isNotBlank() }
            is Number -> if (value.toInt() == 0) null else value.toString()
            is Boolean -> if (value) "服务器返回错误" else null
            is JSONArray -> {
                val parts = mutableListOf<String>()
                for (i in 0 until value.length()) collectText(value.opt(i))?.let(parts::add)
                parts.joinToString(" ").takeIf { it.isNotBlank() }
            }
            is JSONObject -> {
                val parts = mutableListOf<String>()
                for (key in value.keys()) collectText(value.opt(key))?.let(parts::add)
                parts.joinToString(" ").takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }
}
