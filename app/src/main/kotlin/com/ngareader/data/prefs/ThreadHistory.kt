package com.ngareader.data.prefs

import android.content.Context
import androidx.core.content.edit
import com.ngareader.core.model.ThreadPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ThreadVisit(
    val tid: Long,
    val title: String,
    val page: Int,
    val scrollIndex: Int,
    val visitedAt: Long = System.currentTimeMillis(),
)

class ThreadHistory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("nga_reader_history", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val accounts = MutableStateFlow<Map<Long, List<ThreadVisit>>>(emptyMap())

    fun observe(uid: Long): Flow<List<ThreadVisit>> = accounts.map { it[uid].orEmpty() }
        .onStart { withContext(Dispatchers.IO) { mutex.withLock { load(uid) } } }
        .distinctUntilChanged()

    suspend fun find(uid: Long, tid: Long): ThreadVisit? = withContext(Dispatchers.IO) {
        mutex.withLock { load(uid).firstOrNull { it.tid == tid } }
    }

    internal suspend fun recordReadingPosition(uid: Long, page: ThreadPage, scrollIndex: Int, fallbackTitle: String) {
        val title = page.title.ifBlank { fallbackTitle }
        val visit = if (page.standalone) {
            val previous = find(uid, page.tid)
            previous?.copy(visitedAt = System.currentTimeMillis())
                ?: ThreadVisit(page.tid, title, page.actualPage, 0)
        } else {
            ThreadVisit(page.tid, title, page.actualPage, scrollIndex)
        }
        save(uid, visit)
    }

    suspend fun save(uid: Long, visit: ThreadVisit) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = load(uid)
            val next = (listOf(visit) + current.filterNot { it.tid == visit.tid }).take(MAX_VISITS)
            prefs.edit { putString(uid.toString(), encode(next)) }
            accounts.value = accounts.value + (uid to next)
        }
    }

    private fun load(uid: Long): List<ThreadVisit> = accounts.value[uid] ?: run {
        decode(prefs.getString(uid.toString(), null)).also { visits ->
            accounts.value = accounts.value + (uid to visits)
        }
    }

    private fun encode(visits: List<ThreadVisit>): String = JSONArray().apply {
        for (visit in visits) {
            put(
                JSONObject()
                    .put("tid", visit.tid)
                    .put("title", visit.title.take(MAX_TITLE_LENGTH))
                    .put("page", visit.page)
                    .put("scroll", visit.scrollIndex)
                    .put("time", visit.visitedAt),
            )
        }
    }.toString()

    private fun decode(raw: String?): List<ThreadVisit> {
        val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: JSONArray()
        return (0 until array.length()).mapNotNull { index ->
            val row = array.optJSONObject(index) ?: return@mapNotNull null
            val tid = row.optLong("tid").takeIf { it > 0 } ?: return@mapNotNull null
            ThreadVisit(
                tid = tid,
                title = row.optString("title"),
                page = row.optInt("page", 1).coerceAtLeast(1),
                scrollIndex = row.optInt("scroll").coerceAtLeast(0),
                visitedAt = row.optLong("time"),
            )
        }.distinctBy { it.tid }.take(MAX_VISITS)
    }

    private companion object {
        const val MAX_VISITS = 200
        const val MAX_TITLE_LENGTH = 300
    }
}
