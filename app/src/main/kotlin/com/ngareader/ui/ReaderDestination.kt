package com.ngareader.ui

import android.os.Bundle
import androidx.compose.runtime.saveable.Saver
import com.ngareader.core.model.ThreadTarget
import java.util.UUID

internal data class ReaderDestination(
    val kind: Kind,
    val id: Long = 0,
    val title: String = "",
    val pid: Long = 0,
    val page: Int? = null,
    val entryId: String = UUID.randomUUID().toString(),
) {
    enum class Kind { Thread, Author, History, LocalFavorites, CloudFavorites, GuestWeb }

    val target get() = ThreadTarget(id, pid, page)
    val stateKey get() = "detail-$entryId"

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
                        putString("entryId", it.entryId)
                    }
                })
            },
            restore = { stack ->
                stack.mapIndexed { index, it ->
                    ReaderDestination(Kind.valueOf(requireNotNull(it.getString("kind"))), it.getLong("id"),
                        it.getString("title").orEmpty(), it.getLong("pid"), it.getInt("page").takeIf { page -> page > 0 },
                        it.getString("entryId") ?: (index + 1).toString(),
                    )
                }
            },
        )
    }
}
