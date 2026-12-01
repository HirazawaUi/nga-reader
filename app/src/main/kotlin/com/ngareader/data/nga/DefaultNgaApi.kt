package com.ngareader.data.nga

import com.ngareader.core.model.Forum
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.FavoriteFolders
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.ThreadPage
import com.ngareader.core.model.ThreadTarget
import com.ngareader.core.model.UserIdentity
import com.ngareader.data.auth.SessionProvider
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/**
 * Production NGA API. Reads target the requested page directly; malformed thread
 * responses can be retried in NGA's legacy and web formats. Session cookies come from
 * [sessionProvider] and are attached only for approved NGA HTTPS hosts.
 */
class DefaultNgaApi(
    private val sessionProvider: SessionProvider,
    private val transport: NgaTransport = OkHttpNgaTransport(),
    baseUrl: String = "https://bbs.nga.cn/",
) : NgaApi {
    private val base: HttpUrl = baseUrl.toHttpUrl()

    override suspend fun forums(): NgaResult<List<Forum>> =
        request("app_api.php") {
            addQueryParameter("__lib", "home")
                .addQueryParameter("__act", "category")
                .addQueryParameter("_v", "2")
        }.map { root ->
            (NgaParser.parseForums(root) + builtInForums).distinctBy { it.fid }
        }

    override suspend fun forumThreads(
        fid: Int,
        page: Int,
        stid: Int?,
        query: ForumQuery,
    ): NgaResult<ForumPage> {
        if (fid == 0 && stid == null) {
            return NgaResult.Failure(NgaError.InvalidPage("版面 ID 无效"))
        }
        return listing(page) {
            if (stid != null) {
                addQueryParameter("stid", stid.toString())
            } else {
                addQueryParameter("fid", fid.toString())
            }
            addForumFilters(query.copy(keyword = query.keyword.trim()))
        }
    }

    override suspend fun authorActivity(uid: Long, page: Int, replies: Boolean): NgaResult<ForumPage> {
        if (uid <= 0) return NgaResult.Failure(NgaError.InvalidPage("用户 ID 无效"))
        val result = listing(page, replies = replies) {
            addQueryParameter("authorid", uid.toString())
            if (replies) addQueryParameter("searchpost", "1")
        }
        val error = result.errorOrNull()
        // NGA returns an application error for an empty author search.
        if (error is NgaError.Server && error.code == 0 &&
            error.message.removePrefix("2048:").trim() == "没有符合条件的结果"
        ) {
            return NgaResult.Success(ForumPage(forum = null, page = page, totalPages = null))
        }
        return result
    }

    override suspend fun favoriteTopics(folder: Int, page: Int): NgaResult<ForumPage> =
        listing(page, output = "8") { addQueryParameter("favor", folder.toString()) }

    private suspend fun listing(
        page: Int,
        output: String = "11",
        replies: Boolean = false,
        query: HttpUrl.Builder.() -> Unit,
    ): NgaResult<ForumPage> {
        PagePolicy.validate(page)?.let { return NgaResult.Failure(it) }
        return request("thread.php") {
            query()
            addQueryParameter("page", page.toString())
                .addQueryParameter("lite", "js")
                .addQueryParameter("noprefix", "")
                .addQueryParameter("__output", output)
        }.map { root -> NgaParser.parseForumPage(root, page, replies) }
    }

    override suspend fun favoriteFolders(page: Int): NgaResult<FavoriteFolders> {
        PagePolicy.validate(page)?.let { return NgaResult.Failure(it) }
        return request("nuke.php", form = emptyMap()) {
            favoriteAction("list_folder", "8")
            addQueryParameter("page", page.toString())
        }.map(NgaParser::parseFavoriteFolders)
    }

    override suspend fun updateFavorite(folder: Int, target: ThreadTarget, add: Boolean, page: Int): NgaResult<Unit> {
        if (folder <= 0 || target.tid <= 0 || target.pid < 0) {
            return NgaResult.Failure(NgaError.InvalidPage("收藏目标无效"))
        }
        PagePolicy.validate(page)?.let { return NgaResult.Failure(it) }
        if (sessionProvider.cookieHeader().isNullOrBlank()) {
            return NgaResult.Failure(NgaError.Unauthorized("请先登录 NGA"))
        }
        val itemKey = if (target.pid > 0) "${target.tid}_${target.pid}" else target.tid.toString()
        val fields = if (add) {
            mapOf("folder" to folder.toString(), "tid" to target.tid.toString(), "pid" to target.pid.toString())
        } else {
            mapOf("folder" to folder.toString(), "tidarray" to itemKey, "page" to page.toString())
        }
        return request("nuke.php", form = fields) {
            favoriteAction(if (add) "add" else "del", if (add) "8" else "3")
        }.map { root ->
            val data = root.optJSONObject("data")
            val message = data?.optString("1").orEmpty().trim().trimEnd('！', '!', '。', '.')
            val successMessages = if (add) setOf("收藏成功", "添加收藏成功", "操作成功")
            else setOf("取消收藏成功", "删除收藏成功", "移除收藏成功", "删除成功", "操作成功")
            if (data?.optString("0") != "0" || message !in successMessages) {
                throw ResponseParseException("无法确认 NGA 收藏更新，请先刷新收藏夹")
            }
        }
    }

    private fun HttpUrl.Builder.favoriteAction(action: String, output: String) {
        addQueryParameter("__lib", "topic_favor_v2")
        addQueryParameter("__act", action)
        addQueryParameter("__output", output)
    }

    override suspend fun reply(target: ThreadTarget): NgaResult<ThreadPage> {
        val (tid, pid, page) = target
        if (pid == 0L) return thread(tid, page ?: 1)
        if (tid < 0 || pid < 0) return NgaResult.Failure(NgaError.InvalidPage("发言链接无效"))
        if (page != null && tid > 0) {
            val fullPage = thread(tid, page)
            if (fullPage.getOrNull()?.containsReply(pid) == true) return fullPage
            when (fullPage.errorOrNull()) {
                is NgaError.Unauthorized, is NgaError.Forbidden, is NgaError.ForumClosed -> return fullPage
                else -> Unit
            }
        }
        val parsed = requestJsonFormats { output -> requestReply(tid, pid, output) }
        val response = parsed.recoverParseFailure {
            requestResponse("read.php") {
                addQueryParameter("pid", pid.toString()).addQueryParameter("noBBCode", null)
            }.map { NgaThreadHtmlParser.parse(it, tid, page ?: 1, authorId = null, targetPid = pid) }
        }
        val located = response.getOrNull() ?: return response
        if (!located.containsReply(pid)) {
            return NgaResult.Failure(NgaError.InvalidPage("这条发言已无法定位"))
        }
        val actualPage = located.actualPage
        if (page != actualPage && (actualPage > 1 || located.posts.size > 1)) {
            val full = thread(located.tid, actualPage)
            if (full.getOrNull()?.containsReply(pid) == true) return full
        }
        return NgaResult.Success(located.copy(requestedPage = actualPage, totalPages = 1, standalone = true))
    }

    private fun ThreadPage.containsReply(pid: Long): Boolean =
        posts.any { it.tid == tid && (it.pid == pid || it.comments.any { comment -> comment.pid == pid }) }

    private suspend fun requestReply(tid: Long, pid: Long, output: String): NgaResult<ThreadPage> =
        request("read.php") {
            addQueryParameter("pid", pid.toString())
                .addQueryParameter("lite", "js")
                .addQueryParameter("v2", "")
                .addQueryParameter("noprefix", "")
                .addQueryParameter("__output", output)
        }.map { root ->
            val result = NgaParser.parseThread(root, tid, 1, false)
            require(result.tid > 0 && (tid == 0L || result.tid == tid)) { "发言主题不匹配" }
            result
        }

    override suspend fun thread(
        tid: Long,
        page: Int,
        authorId: Long?,
    ): NgaResult<ThreadPage> {
        if (tid <= 0L) {
            return NgaResult.Failure(NgaError.InvalidPage("帖子 ID 无效"))
        }
        PagePolicy.validate(page)?.let { return NgaResult.Failure(it) }
        return requestJsonFormats { output -> requestThread(tid, page, authorId, output) }
            .recoverParseFailure {
                requestResponse("read.php") {
                    addThreadQuery(tid, page, authorId)
                    addQueryParameter("noBBCode", null)
                }.map { response -> NgaThreadHtmlParser.parse(response, tid, page, authorId) }
            }
    }

    private suspend fun requestThread(
        tid: Long,
        page: Int,
        authorId: Long?,
        output: String,
    ): NgaResult<ThreadPage> {
        return request("read.php") {
            addThreadQuery(tid, page, authorId)
            addQueryParameter("lite", "js")
                .addQueryParameter("noprefix", "")
                .addQueryParameter("v2", "")
                .addQueryParameter("__output", output)
        }.map { root ->
            val result = NgaParser.parseThread(root, tid, page, authorId != null && authorId > 0L)
            require(result.tid == tid && result.posts.all { it.tid == tid }) { "返回的帖子与请求不匹配" }
            result
        }
    }

    private fun HttpUrl.Builder.addThreadQuery(tid: Long, page: Int, authorId: Long?) {
        addQueryParameter("tid", tid.toString()).addQueryParameter("page", page.toString())
        if (authorId != null && authorId > 0L) addQueryParameter("authorid", authorId.toString())
    }

    override suspend fun profile(uid: Long): NgaResult<UserIdentity> {
        if (uid <= 0L) {
            return NgaResult.Failure(NgaError.Unauthorized("未登录"))
        }
        return requestJsonFormats { output -> requestProfile(uid, output) }
    }

    private suspend fun <T> requestJsonFormats(request: suspend (String) -> NgaResult<T>): NgaResult<T> =
        request("11").recoverParseFailure { request("8") }

    private suspend fun <T> NgaResult<T>.recoverParseFailure(
        fallback: suspend () -> NgaResult<T>,
    ): NgaResult<T> = if (errorOrNull() is NgaError.Parse) fallback() else this

    private suspend fun requestProfile(uid: Long, output: String): NgaResult<UserIdentity> =
        request("nuke.php") {
            addQueryParameter("__lib", "ucp")
                .addQueryParameter("__act", "get")
                .addQueryParameter("uid", uid.toString())
                .addQueryParameter("__output", output)
        }.map { root ->
            NgaParser.parseProfile(root, uid)
                ?: throw ResponseParseException("账号信息缺少 uid 或 username")
        }

    private suspend fun request(
        path: String,
        form: Map<String, String>? = null,
        query: HttpUrl.Builder.() -> Unit,
    ): NgaResult<JSONObject> = when (val result = requestResponse(path, form, query)) {
        is NgaResult.Failure -> result
        is NgaResult.Success -> withContext(Dispatchers.Default) {
            val response = result.value
            val root = NgaParser.parseRoot(response.body, response.charset)
                ?: (if (form != null) {
                    val payload = NgaParser.decode(response.body, response.charset)
                        .substringAfter("window.script_muti_get_var_store=", "")
                        .substringBeforeLast("</script>").trim().removeSuffix(";").trim()
                    NgaParser.parseRoot(payload.toByteArray(), Charsets.UTF_8)
                } else null)
                ?: return@withContext NgaResult.Failure(NgaError.Parse("NGA 响应不是有效 JSON"))
            NgaParser.parseError(root)?.let { NgaResult.Failure(it) } ?: NgaResult.Success(root)
        }
    }

    private suspend fun requestResponse(
        path: String,
        form: Map<String, String>? = null,
        query: HttpUrl.Builder.() -> Unit,
    ): NgaResult<NgaHttpResponse> = withContext(Dispatchers.Default) {
        val url = base.newBuilder()
            .addPathSegments(path)
            .apply(query)
            .build()
        val response = try {
            val cookie = sessionProvider.cookieHeader()
            if (form == null) transport.get(url, cookie) else transport.postForm(url, cookie, form)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext NgaResult.Failure(e.toNgaError("NGA 请求失败"))
        }
        if (!response.isSuccess()) {
            val serverError = NgaParser.parseRoot(response.body, response.charset)?.let(NgaParser::parseError)
            val message = serverError?.message
            val error = when {
                response.code == 401 || serverError is NgaError.Unauthorized ->
                    NgaError.Unauthorized(message ?: "登录状态已失效，请重新登录")
                serverError is NgaError.ForumClosed -> serverError
                response.code == 403 || serverError is NgaError.Forbidden ->
                    NgaError.Forbidden(message ?: "没有权限访问该版面或帖子")
                else -> NgaError.Server(response.code, message ?: "NGA 请求失败 (HTTP ${response.code})")
            }
            return@withContext NgaResult.Failure(error)
        }
        NgaResult.Success(response)
    }

    private suspend fun <T, R> NgaResult<T>.map(block: (T) -> R): NgaResult<R> {
        return when (this) {
            is NgaResult.Success -> withContext(Dispatchers.Default) {
                try {
                    NgaResult.Success(block(value))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ResponseParseException) {
                    NgaResult.Failure(NgaError.Parse(e.message ?: "解析失败", e))
                } catch (e: Exception) {
                    NgaResult.Failure(NgaError.Parse("NGA 数据解析失败", e))
                }
            }
            is NgaResult.Failure -> NgaResult.Failure(error)
        }
    }

    private class ResponseParseException(message: String) : IOException(message)

    private companion object {
        val builtInForums = listOf(
            Forum(
                fid = 7,
                name = "艾泽拉斯议事厅",
                group = "魔兽世界",
                category = "游戏",
            ),
            Forum(
                fid = -447601,
                name = "二次元国家地理",
                group = "二次元",
                category = "动漫",
            ),
        )
    }
}
