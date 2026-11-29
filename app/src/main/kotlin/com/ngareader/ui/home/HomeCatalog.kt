package com.ngareader.ui.home

import com.ngareader.core.model.Forum

internal data class BoardCategory(val name: String, val groups: List<BoardGroup>) {
    val boardCount: Int get() = groups.sumOf { it.forums.size }
}

internal data class BoardGroup(val name: String, val forums: List<Forum>)

internal fun buildHomeCatalog(forums: List<Forum>): List<BoardCategory> =
    forums.distinctBy { it.fid }
        .groupBy { it.category.orEmpty().ifBlank { "其他" } }
        .map { (category, categoryForums) ->
            BoardCategory(
                name = category,
                groups = categoryForums.groupBy { it.group.orEmpty().ifBlank { "其他" } }
                    .map { (group, groupForums) -> BoardGroup(group, groupForums) },
            )
        }

internal fun searchHomeForums(forums: List<Forum>, favorites: List<Forum>, query: String): List<Forum> {
    val keyword = query.trim()
    if (keyword.isEmpty()) return emptyList()

    return (forums + favorites).distinctBy { it.fid }.mapNotNull { forum ->
        val rank = when {
            forum.name.equals(keyword, ignoreCase = true) -> 0
            forum.name.startsWith(keyword, ignoreCase = true) -> 1
            forum.name.contains(keyword, ignoreCase = true) -> 2
            forum.group?.contains(keyword, ignoreCase = true) == true -> 3
            forum.category?.contains(keyword, ignoreCase = true) == true -> 4
            else -> return@mapNotNull null
        }
        forum to rank
    }.sortedBy { (_, rank) -> rank }.map { (forum, _) -> forum }
}
