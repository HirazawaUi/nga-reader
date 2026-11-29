package com.ngareader.data.prefs

import kotlinx.coroutines.flow.StateFlow

data class LastForum(
    val fid: Int,
    val page: Int,
    val scrollIndex: Int,
    val stid: Int? = null,
)

data class LastThread(
    val tid: Long,
    val page: Int,
    val scrollIndex: Int,
)

/**
 * Small, non-secret reading-position store. Thread contents, cookies and
 * credentials must never be written here.
 */
interface ReaderPreferences {
    val lastForum: StateFlow<LastForum?>
    val lastThread: StateFlow<LastThread?>

    suspend fun saveLastForum(value: LastForum)
    suspend fun saveLastThread(value: LastThread)
    suspend fun clearThread(tid: Long)
    suspend fun clearAll()
}
