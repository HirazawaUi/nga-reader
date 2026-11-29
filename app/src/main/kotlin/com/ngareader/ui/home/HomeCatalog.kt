package com.ngareader.ui.home

import com.ngareader.core.model.Forum

/**
 * One row in the home catalog.
 *
 * The home screen is the single place where the complete board catalog is visible.
 * Favorite boards are repeated as a shortcut at the top, while the full
 * "category → group → forum" list below always contains every board.
 */
internal sealed interface HomeRow {
    data class SectionHeader(
        val title: String,
        val subtitle: String? = null,
    ) : HomeRow

    data class CategoryHeader(val title: String) : HomeRow

    data class GroupHeader(val title: String) : HomeRow

    data class ForumItem(
        val forum: Forum,
        val isFavorite: Boolean,
    ) : HomeRow
}

/**
 * Builds the flat row list rendered by the home catalog.
 *
 * [query] matches the board name, its group and its category, case-insensitively.
 * A favorite board that is not present in [forums] still appears in the favorite
 * section, so locally bookmarked boards never disappear when the remote catalog
 * changes.
 */
internal fun buildHomeRows(
    forums: List<Forum>,
    favorites: List<Forum>,
    query: String,
): List<HomeRow> {
    val normalized = query.trim().lowercase()

    fun matches(forum: Forum): Boolean {
        if (normalized.isEmpty()) return true
        return forum.name.lowercase().contains(normalized) ||
            forum.group?.lowercase()?.contains(normalized) == true ||
            forum.category?.lowercase()?.contains(normalized) == true
    }

    val favoriteIds = favorites.mapTo(mutableSetOf()) { it.fid }
    val rows = mutableListOf<HomeRow>()

    val visibleFavorites = favorites.filter(::matches)
    if (visibleFavorites.isNotEmpty()) {
        rows += HomeRow.SectionHeader(
            title = "收藏",
            subtitle = "${visibleFavorites.size} 个版面",
        )
        visibleFavorites.forEach { forum ->
            rows += HomeRow.ForumItem(forum = forum, isFavorite = true)
        }
    }

    val visibleForums = forums.filter(::matches)
    if (visibleForums.isNotEmpty()) {
        rows += HomeRow.SectionHeader(
            title = if (normalized.isEmpty()) "全部板块" else "搜索结果",
            subtitle = "${visibleForums.size} 个版面",
        )
        visibleForums
            .groupBy { it.category?.takeIf { category -> category.isNotBlank() } ?: "其他" }
            .forEach { (category, categoryForums) ->
                rows += HomeRow.CategoryHeader(category)
                categoryForums
                    .groupBy { it.group?.takeIf { group -> group.isNotBlank() } ?: "其他" }
                    .forEach { (group, groupForums) ->
                        rows += HomeRow.GroupHeader(group)
                        groupForums.forEach { forum ->
                            rows += HomeRow.ForumItem(
                                forum = forum,
                                isFavorite = forum.fid in favoriteIds,
                            )
                        }
                    }
            }
    }

    return rows
}
