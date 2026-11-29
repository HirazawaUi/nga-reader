package com.ngareader.ui.thread

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/** Keeps page and scroll positions across recreation. Content is fetched again. */
val ThreadPagerStateSaver: Saver<ThreadPagerState, Any> = listSaver(
    save = { state ->
        listOf(
            state.allReplies.page,
            state.allReplies.requestedPage,
            state.allReplies.scrollIndex,
            state.author?.uid ?: 0L,
            state.author?.name.orEmpty(),
            state.authorReplies.page,
            state.authorReplies.requestedPage,
            state.authorReplies.scrollIndex,
            state.generation,
        )
    },
    restore = { values ->
        fun pageAt(index: Int): PageState = PageState(
            page = (values.getOrNull(index) as? Int ?: 1).coerceAtLeast(1),
            requestedPage = (values.getOrNull(index + 1) as? Int ?: 1).coerceAtLeast(1),
            scrollIndex = (values.getOrNull(index + 2) as? Int ?: 0).coerceAtLeast(0),
            loading = true,
        )

        if (values.firstOrNull() is String) {
            // Previous versions saved the fixed “only OP” mode before the all-replies tuple.
            ThreadPagerState(allReplies = pageAt(1))
        } else {
            val author = (values.getOrNull(3) as? Long)?.takeIf { it > 0 }
                ?.let { AuthorFilter(it, (values.getOrNull(4) as? String).orEmpty()) }
            ThreadPagerState(
                author = author,
                allReplies = pageAt(0),
                authorReplies = pageAt(5),
                generation = values.getOrNull(8) as? Long ?: 0L,
            )
        }
    },
)
