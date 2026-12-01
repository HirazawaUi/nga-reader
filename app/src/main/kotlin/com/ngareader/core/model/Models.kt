package com.ngareader.core.model

/** A forum (版面) returned by NGA. */
data class Forum(
    val fid: Int,
    val name: String,
    val group: String? = null,
    val category: String? = null,
    val subForums: List<Forum> = emptyList(),
    /** NGA topic-collection id (合集 / stid). Null for a normal forum. */
    val stid: Int? = null,
    val parentFid: Int? = null,
)

/** A thread row in a forum listing. */
data class ThreadSummary(
    val tid: Long,
    val fid: Int,
    val title: String,
    val authorId: Long,
    val authorName: String,
    val replyCount: Int,
    val lastPostTime: Long? = null,
    val isPinned: Boolean = false,
    val pid: Long = 0,
    val excerpt: String = "",
)

enum class ForumSort(val label: String, val parameter: String?) {
    Default("版面默认", null),
    LatestReply("最近回复", "lastpostdesc"),
    LatestTopic("最新发帖", "postdatedesc"),
}

data class ForumQuery(
    val keyword: String = "",
    val searchContent: Boolean = false,
    val featuredOnly: Boolean = false,
    val sort: ForumSort = ForumSort.Default,
)

data class FavoriteFolder(val id: Int, val name: String, val count: Int)

data class FavoriteFolders(val folders: List<FavoriteFolder>, val hasMore: Boolean)

data class ThreadTarget(val tid: Long, val pid: Long = 0, val page: Int? = null)

/**
 * One page of a forum listing.
 *
 * [totalPages] is null when the server did not provide a reliable total.
 * [page] is the page that was requested and, for forum listings, also the page
 * represented by this payload.
 */
data class ForumPage(
    val forum: Forum?,
    val page: Int,
    val totalPages: Int?,
    val totalThreads: Int? = null,
    val threads: List<ThreadSummary> = emptyList(),
)

/** A comment/quoted post attached to a floor. */
data class PostComment(
    val pid: Long,
    val authorId: Long,
    val authorName: String,
    val contentHtml: String,
    val avatarUrl: String? = null,
    val richContent: String = contentHtml,
    val postTime: Long? = null,
)

data class PostImage(val previewUrl: String, val originalUrl: String)

/**
 * A floor (楼层) in a thread.
 *
 * [authorId] is the stable numeric NGA uid, never a display name. [isOp] is true
 * only when the author id equals the thread author id. [floor] is the NGA "lou"
 * value, 0 for the opening post.
 */
data class Post(
    val pid: Long,
    val tid: Long,
    val floor: Int,
    val authorId: Long,
    val authorName: String,
    val contentHtml: String,
    val postTime: Long? = null,
    val isOp: Boolean = false,
    val images: List<PostImage> = emptyList(),
    val comments: List<PostComment> = emptyList(),
    val avatarUrl: String? = null,
    val richContent: String = contentHtml,
)

/**
 * A page of a thread.
 *
 * [requestedPage] is the page the client asked for. [actualPage] is the page the
 * server actually returned; when they differ the UI must show the actual page.
 * [totalPages] is null when it cannot be derived reliably.
 * [authorOnly] means the request used NGA's server-side authorid filter.
 */
data class ThreadPage(
    val tid: Long,
    val title: String,
    val requestedPage: Int,
    val actualPage: Int,
    val totalPages: Int?,
    val totalPosts: Int?,
    val authorOnly: Boolean,
    val opAuthorId: Long?,
    val opAuthorName: String?,
    val posts: List<Post>,
    val standalone: Boolean = false,
) {
    val hasPreviousPage: Boolean get() = !standalone && actualPage > 1
    val hasNextPage: Boolean get() = !standalone && (totalPages?.let { actualPage < it } ?: posts.isNotEmpty())
    val isServerClamped: Boolean get() = actualPage != requestedPage
}

/** Logged-in identity confirmed by the server. */
data class UserIdentity(
    val uid: Long,
    val username: String,
    val avatarUrl: String? = null,
    val signature: String = "",
)
