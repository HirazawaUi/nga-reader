package com.ngareader.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.ngareader.core.model.Forum
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Locally bookmarked forums, in the spirit of the open NGA client's “我的收藏”.
 * Only the forum id/name/group/category are stored; no account identifiers or
 * thread content are written here.
 */
interface ForumFavorites {
    val favorites: StateFlow<List<Forum>>

    suspend fun toggle(forum: Forum)

    suspend fun remove(fid: Int)

    fun isFavorite(fid: Int): Boolean
}

object ForumFavoritesCodec {
    fun encode(forums: List<Forum>): String {
        val array = JSONArray()
        for (forum in forums) {
            array.put(
                JSONObject()
                    .put("fid", forum.fid)
                    .put("name", forum.name)
                    .put("group", forum.group ?: JSONObject.NULL)
                    .put("category", forum.category ?: JSONObject.NULL)
                    .put("stid", forum.stid ?: JSONObject.NULL)
                    .put("parentFid", forum.parentFid ?: JSONObject.NULL),
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<Forum> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = mutableListOf<Forum>()
            val seen = mutableSetOf<Int>()
            for (i in 0 until array.length()) {
                val objectValue = array.optJSONObject(i) ?: continue
                val fid = objectValue.optInt("fid", 0)
                val name = objectValue.optString("name", "").trim()
                if (fid == 0 || name.isEmpty() || !seen.add(fid)) continue
                val group = if (objectValue.isNull("group")) {
                    null
                } else {
                    objectValue.optString("group", "").trim().ifBlank { null }
                }
                val category = if (objectValue.isNull("category")) {
                    null
                } else {
                    objectValue.optString("category", "").trim().ifBlank { null }
                }
                val stid = if (objectValue.isNull("stid")) {
                    null
                } else {
                    objectValue.optInt("stid", 0).takeIf { it > 0 }
                }
                val parentFid = if (objectValue.isNull("parentFid")) {
                    null
                } else {
                    objectValue.optInt("parentFid", 0).takeIf { it != 0 }
                }
                result += Forum(
                    fid = fid,
                    name = name,
                    group = group,
                    category = category,
                    stid = stid,
                    parentFid = parentFid,
                )
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }
}

class SharedPreferencesForumFavorites(context: Context) : ForumFavorites {
    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val mutex = Mutex()
    private val _favorites = MutableStateFlow<List<Forum>>(emptyList())
    override val favorites: StateFlow<List<Forum>> = _favorites.asStateFlow()

    suspend fun restore() = withContext(Dispatchers.IO) {
        mutex.withLock {
            _favorites.value = ForumFavoritesCodec.decode(prefs.all[KEY_FORUMS] as? String)
        }
    }

    override suspend fun toggle(forum: Forum) = withContext(Dispatchers.IO) {
        if (forum.fid == 0 || forum.name.isBlank()) return@withContext
        mutex.withLock {
            val current = _favorites.value
            val next = if (current.any { it.fid == forum.fid }) {
                current.filterNot { it.fid == forum.fid }
            } else {
                listOf(forum.copy(subForums = emptyList())) + current
            }
            persist(next)
        }
    }

    override suspend fun remove(fid: Int) = withContext(Dispatchers.IO) {
        mutex.withLock {
            persist(_favorites.value.filterNot { it.fid == fid })
        }
    }

    override fun isFavorite(fid: Int): Boolean = _favorites.value.any { it.fid == fid }

    private fun persist(value: List<Forum>) {
        prefs.edit(commit = true) { putString(KEY_FORUMS, ForumFavoritesCodec.encode(value)) }
        _favorites.value = value
    }

    private companion object {
        const val PREFS_NAME = "nga_reader_forum_favorites"
        const val KEY_FORUMS = "favorite_forums"
    }
}
