package com.ngareader.ui

import android.os.Bundle
import androidx.compose.runtime.saveable.Saver
import com.ngareader.core.model.ThreadTarget

internal data class ReaderDestination(
    val kind: Kind,
    val id: Long = 0,
    val title: String = "",
    val pid: Long = 0,
    val page: Int? = null,
) {
    enum class Kind { Thread, Author, History, LocalFavorites, CloudFavorites, GuestWeb }

    val target get() = ThreadTarget(id, pid, page)

    companion object {
        fun thread(target: ThreadTarget, title: String) =
            ReaderDestination(Kind.Thread, target.tid, title, target.pid, target.page)

        val StackSaver = Saver<List<ReaderDestination>, ArrayList<Bundle>>(
            save = { stack ->
                ArrayList(stack.map {
                    Bundle().apply {
                        putString("kind", it.kind.name)
                        putLong("id", it.id)
                        putString("title", it.title)
                        putLong("pid", it.pid)
                        putInt("page", it.page ?: 0)
                    }
                })
            },
            restore = { stack ->
                stack.map {
                    ReaderDestination(Kind.valueOf(requireNotNull(it.getString("kind"))), it.getLong("id"),
                        it.getString("title").orEmpty(), it.getLong("pid"), it.getInt("page").takeIf { page -> page > 0 })
                }
            },
        )
    }
}
