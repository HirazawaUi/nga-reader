package com.ngareader.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Reading-position store backed by a private [SharedPreferences] file.
 *
 * Only the small navigation tuple is written: forum id/page/scroll and thread
 * id/page/scroll. Thread bodies, cookies, credentials and account
 * identifiers are deliberately never stored here.
 */
class SharedPreferencesReaderPreferences(
    context: Context,
) : ReaderPreferences {

    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val writeMutex = Mutex()

    private val _lastForum = MutableStateFlow<LastForum?>(null)
    override val lastForum: StateFlow<LastForum?> = _lastForum.asStateFlow()

    private val _lastThread = MutableStateFlow<LastThread?>(null)
    override val lastThread: StateFlow<LastThread?> = _lastThread.asStateFlow()

    suspend fun restore() = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            _lastForum.value = readLastForum()
            _lastThread.value = readLastThread()
        }
    }

    override suspend fun saveLastForum(value: LastForum) = withContext(Dispatchers.IO) {
        val safe = LastForum(
            fid = value.fid,
            page = value.page.coerceAtLeast(1),
            scrollIndex = value.scrollIndex.coerceAtLeast(0),
            stid = value.stid,
        )
        writeMutex.withLock {
            if (_lastForum.value == safe) return@withLock
            val saved = prefs.edit().apply {
                putInt(KEY_FORUM_FID, safe.fid)
                putInt(KEY_FORUM_PAGE, safe.page)
                putInt(KEY_FORUM_SCROLL, safe.scrollIndex)
                if (safe.stid != null) putInt(KEY_FORUM_STID, safe.stid) else remove(KEY_FORUM_STID)
            }.commit()
            if (saved) _lastForum.value = safe
        }
    }

    override suspend fun saveLastThread(value: LastThread) = withContext(Dispatchers.IO) {
        val safe = LastThread(
            tid = value.tid,
            page = value.page.coerceAtLeast(1),
            scrollIndex = value.scrollIndex.coerceAtLeast(0),
        )
        writeMutex.withLock {
            prefs.edit(commit = true) {
                putLong(KEY_THREAD_TID, safe.tid)
                putInt(KEY_THREAD_PAGE, safe.page)
                remove(KEY_THREAD_AUTHOR_ONLY)
                putInt(KEY_THREAD_SCROLL, safe.scrollIndex)
            }
            _lastThread.value = safe
        }
    }

    override suspend fun clearThread(tid: Long) = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            if (_lastThread.value?.tid != tid) return@withLock
            prefs.edit(commit = true) {
                remove(KEY_THREAD_TID)
                remove(KEY_THREAD_PAGE)
                remove(KEY_THREAD_AUTHOR_ONLY)
                remove(KEY_THREAD_SCROLL)
            }
            _lastThread.value = null
        }
    }

    override suspend fun clearAll() = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            prefs.edit(commit = true) { clear() }
            _lastForum.value = null
            _lastThread.value = null
        }
    }

    private fun readLastForum(): LastForum? {
        val fid = readInt(KEY_FORUM_FID, 0)
        val page = readInt(KEY_FORUM_PAGE, 0)
        // NGA forum ids are frequently negative (for example -447601); only 0 is invalid.
        if (fid == 0 || page <= 0) return null
        return LastForum(
            fid = fid,
            page = page,
            scrollIndex = readInt(KEY_FORUM_SCROLL, 0).coerceAtLeast(0),
            stid = readInt(KEY_FORUM_STID, 0).takeIf { it > 0 },
        )
    }

    private fun readLastThread(): LastThread? {
        val tid = readLong(KEY_THREAD_TID, 0L)
        val page = readInt(KEY_THREAD_PAGE, 0)
        if (tid <= 0L || page <= 0) return null
        // Old filtered page numbers don't refer to the same page in all replies.
        if (prefs.all[KEY_THREAD_AUTHOR_ONLY] == true) return LastThread(tid, 1, 0)
        return LastThread(tid, page, readInt(KEY_THREAD_SCROLL, 0).coerceAtLeast(0))
    }

    // Corrupt/legacy values must not crash startup; treat them as absent.
    private fun readInt(key: String, fallback: Int): Int =
        runCatching { prefs.getInt(key, fallback) }.getOrDefault(fallback)

    private fun readLong(key: String, fallback: Long): Long =
        runCatching { prefs.getLong(key, fallback) }.getOrDefault(fallback)

    companion object {
        const val PREFS_NAME: String = "nga_reader_reading_state"

        private const val KEY_FORUM_FID = "last_forum_fid"
        private const val KEY_FORUM_PAGE = "last_forum_page"
        private const val KEY_FORUM_SCROLL = "last_forum_scroll"
        private const val KEY_FORUM_STID = "last_forum_stid"
        private const val KEY_THREAD_TID = "last_thread_tid"
        private const val KEY_THREAD_PAGE = "last_thread_page"
        private const val KEY_THREAD_AUTHOR_ONLY = "last_thread_author_only"
        private const val KEY_THREAD_SCROLL = "last_thread_scroll"
    }
}
