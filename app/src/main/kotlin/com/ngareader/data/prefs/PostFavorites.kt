package com.ngareader.data.prefs

import android.annotation.SuppressLint
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class PostLink(val tid: Long, val pid: Long) {
    val url: String
        get() = "https://bbs.nga.cn/read.php?tid=$tid" + if (pid > 0) "&pid=$pid" else ""
}

data class FavoritePost(
    val link: PostLink,
    val threadTitle: String,
    val authorName: String,
    val location: String = "",
    val page: Int? = null,
)

interface PostFavorites {
    fun observe(uid: Long): Flow<List<FavoritePost>>
    suspend fun setFavorite(uid: Long, post: FavoritePost, favorite: Boolean): Boolean
}

class SharedPreferencesPostFavorites(context: Context) : PostFavorites {
    private val prefs by lazy {
        context.applicationContext.getSharedPreferences("nga_reader_post_favorites", Context.MODE_PRIVATE)
    }
    private val mutex = Mutex()
    private val accounts = MutableStateFlow<Map<Long, List<FavoritePost>>>(emptyMap())

    override fun observe(uid: Long): Flow<List<FavoritePost>> =
        accounts.map { it[uid].orEmpty() }.onStart {
            withContext(Dispatchers.IO) { mutex.withLock { load(uid) } }
        }.distinctUntilChanged()

    @SuppressLint("UseKtx") // Keep the checked disk-write result.
    override suspend fun setFavorite(uid: Long, post: FavoritePost, favorite: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (uid < 0 || post.link.tid <= 0 || post.link.pid < 0) return@withContext false
            mutex.withLock {
                val saved = load(uid)
                if (saved.any { it.link == post.link } == favorite) return@withLock true
                val next = if (favorite) listOf(post) + saved else saved.filterNot { it.link == post.link }
                val written = prefs.edit().putString(uid.toString(), PostFavoritesCodec.encode(next)).commit()
                if (written) accounts.update { it + (uid to next) }
                written
            }
        }

    private fun load(uid: Long): List<FavoritePost> {
        if (uid < 0) return emptyList()
        return accounts.value[uid] ?: PostFavoritesCodec.decode(prefs.all[uid.toString()] as? String)
            .also { posts -> accounts.update { it + (uid to posts) } }
    }
}

internal object PostFavoritesCodec {
    fun encode(posts: List<FavoritePost>): String = JSONArray().apply {
        for (post in posts) {
            put(
                JSONObject()
                    .put("tid", post.link.tid)
                    .put("pid", post.link.pid)
                    .put("title", post.threadTitle)
                    .put("author", post.authorName)
                    .put("location", post.location)
                    .put("page", post.page),
            )
        }
    }.toString()

    fun decode(raw: String?): List<FavoritePost> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = try {
            JSONArray(raw)
        } catch (_: JSONException) {
            return emptyList()
        }
        return (0 until array.length()).mapNotNull { index ->
            val entry = array.optJSONObject(index) ?: return@mapNotNull null
            val link = PostLink(entry.optLong("tid", 0), entry.optLong("pid", -1))
            if (link.tid <= 0 || link.pid < 0) return@mapNotNull null
            FavoritePost(
                link, entry.optString("title"), entry.optString("author"), entry.optString("location"),
                entry.optInt("page").takeIf { it > 0 },
            )
        }.distinctBy { it.link }
    }
}
