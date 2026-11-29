package com.ngareader.data.nga

import com.ngareader.core.model.Forum
import com.ngareader.core.model.ForumPage
import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.FavoriteFolders
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.ThreadPage
import com.ngareader.core.model.ThreadTarget
import com.ngareader.core.model.UserIdentity

/**
 * NGA reader and account-favorites API. Implementations must:
 *  - use HTTPS and only send NGA credentials to approved NGA hosts;
 *  - never attach the NGA cookie to image or external hosts;
 *  - request the exact page supplied (no scanning of intermediate pages);
 *  - report the page the server actually returned.
 */
interface NgaApi {
    suspend fun forums(): NgaResult<List<Forum>>

    suspend fun forumThreads(
        fid: Int,
        page: Int,
        stid: Int? = null,
        query: ForumQuery = ForumQuery(),
    ): NgaResult<ForumPage>

    /**
     * @param authorId when non-null, use NGA's server-side only-author filter.
     * Page numbers then follow the server's filtered pagination.
     */
    suspend fun thread(
        tid: Long,
        page: Int,
        authorId: Long? = null,
    ): NgaResult<ThreadPage>

    suspend fun profile(uid: Long): NgaResult<UserIdentity>

    suspend fun reply(target: ThreadTarget): NgaResult<ThreadPage>
    suspend fun authorActivity(uid: Long, page: Int, replies: Boolean): NgaResult<ForumPage>
    suspend fun favoriteFolders(page: Int): NgaResult<FavoriteFolders>
    suspend fun favoriteTopics(folder: Int, page: Int): NgaResult<ForumPage>
    suspend fun updateFavorite(folder: Int, target: ThreadTarget, add: Boolean, page: Int = 1): NgaResult<Unit>
}
