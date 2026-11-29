package com.ngareader.ui.forum

import com.ngareader.data.nga.NgaAcEmoticons
import com.ngareader.data.nga.NgaApi
import com.ngareader.ui.common.HtmlText
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Session-scoped thumbnail URLs, accessed by the forum list on the main thread. */
internal class ThreadThumbnailLoader(private val api: NgaApi) {
    private data class Preview(val urls: List<String>, val loadedAt: TimeMark)

    private val cache = LinkedHashMap<Long, Preview>(16, 0.75f, true)
    private val requests = Semaphore(2)

    suspend fun load(tid: Long): List<String> {
        cached(tid)?.let { return it }
        delay(150) // Skip uncached rows that pass through the viewport during a fling.
        return requests.withPermit {
            cached(tid)?.let { return@withPermit it }
            val page = api.thread(tid, page = 1).getOrNull() ?: return@withPermit emptyList()
            val openingPost = page.posts.firstOrNull { it.tid == tid && it.pid == 0L && it.floor == 0 }
            if (page.tid != tid || page.actualPage != 1 || openingPost == null) return@withPermit emptyList()

            val urls = openingPost.images.asSequence()
                .map { it.previewUrl }
                .filter(HtmlText::isRemoteImageUrl)
                .filter { NgaAcEmoticons.fromImageUrl(it) == null }
                .distinct()
                .take(3)
                .toList()
            cache[tid] = Preview(urls, TimeSource.Monotonic.markNow())
            if (cache.size > 150) cache.remove(cache.keys.first())
            urls
        }
    }

    fun invalidate(tids: Iterable<Long>) {
        tids.forEach { cache.remove(it) }
    }

    private fun cached(tid: Long): List<String>? = cache[tid]
        ?.takeIf { it.loadedAt.elapsedNow() < 5.minutes }
        ?.urls
}
