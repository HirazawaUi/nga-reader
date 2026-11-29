package com.ngareader.ui

import androidx.compose.runtime.saveable.listSaver
import com.ngareader.core.model.Forum

/** Position of an open board, including the collection and its display name. */
internal data class BoardPosition(
    val fid: Int,
    val name: String,
    val stid: Int?,
    val page: Int,
    val scrollIndex: Int,
) {
    val forum: Forum get() = Forum(fid, name, stid = stid?.takeIf { it > 0 })

    companion object {
        fun open(forum: Forum, page: Int = 1, scrollIndex: Int = 0) =
            BoardPosition(forum.fid, forum.name, forum.stid, page.coerceAtLeast(1), scrollIndex.coerceAtLeast(0))

        val StateSaver = listSaver<BoardPosition?, Any>(
            save = { position ->
                if (position == null) emptyList()
                else listOf(position.fid, position.name, position.stid ?: 0, position.page, position.scrollIndex)
            },
            restore = { values ->
                BoardPosition(
                    fid = values[0] as Int,
                    name = values[1] as String,
                    stid = (values[2] as Int).takeUnless { it == 0 },
                    page = values[3] as Int,
                    scrollIndex = values[4] as Int,
                )
            },
        )
    }
}
