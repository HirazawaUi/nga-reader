package com.ngareader.ui.home

import com.ngareader.core.model.Forum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCatalogTest {
    private val forums = listOf(
        Forum(
            fid = 7,
            name = "艾泽拉斯议事厅",
            group = "魔兽世界",
            category = "游戏",
        ),
        Forum(
            fid = -7,
            name = "网事杂谈",
            group = "网事杂谈",
            category = "生活",
        ),
        Forum(
            fid = -447601,
            name = "二次元国家地理",
            group = "二次元",
            category = "动漫",
        ),
        Forum(
            fid = 47206901,
            name = "[股市]技术分析",
            group = "股市",
            category = "财经",
            stid = 47206901,
        ),
    )

    @Test
    fun showsFavoritesThenTheCompleteCatalog() {
        val rows = buildHomeRows(
            forums = forums,
            favorites = listOf(forums[0]),
            query = "",
        )

        val sectionTitles = rows
            .filterIsInstance<HomeRow.SectionHeader>()
            .map { it.title }
        assertEquals(listOf("收藏", "全部板块"), sectionTitles)

        val forumRows = rows.filterIsInstance<HomeRow.ForumItem>()
        assertEquals(forums.size + 1, forumRows.size)
        assertEquals(2, forumRows.count { it.forum.fid == forums[0].fid })
        assertTrue(forumRows.all { row ->
            row.isFavorite == (row.forum.fid == forums[0].fid)
        })
    }

    @Test
    fun allForumsAppearInTheCatalogEvenWhenFavorited() {
        val rows = buildHomeRows(
            forums = forums,
            favorites = listOf(forums[1], forums[2]),
            query = "",
        )

        val allStart = rows.indexOfFirst {
            it is HomeRow.SectionHeader && it.title == "全部板块"
        }
        assertTrue(allStart >= 0)

        val catalogFids = rows
            .drop(allStart)
            .filterIsInstance<HomeRow.ForumItem>()
            .map { it.forum.fid }
            .toSet()
        assertEquals(forums.map { it.fid }.toSet(), catalogFids)
    }

    @Test
    fun favoriteOutsideTheRemoteCatalogStillAppears() {
        val localOnly = Forum(fid = 999, name = "本地收藏版面")
        val rows = buildHomeRows(
            forums = forums,
            favorites = listOf(localOnly),
            query = "",
        )

        assertTrue(rows.any { it is HomeRow.ForumItem && it.forum.fid == 999 })
    }

    @Test
    fun searchMatchesNameGroupAndCategory() {
        val byName = buildHomeRows(forums, emptyList(), "议事厅")
        assertEquals(
            listOf(7),
            byName.filterIsInstance<HomeRow.ForumItem>().map { it.forum.fid },
        )

        val byGroup = buildHomeRows(forums, emptyList(), "魔兽")
        assertEquals(
            listOf(7),
            byGroup.filterIsInstance<HomeRow.ForumItem>().map { it.forum.fid },
        )

        val byCategory = buildHomeRows(forums, emptyList(), "财经")
        assertEquals(
            listOf(47206901),
            byCategory.filterIsInstance<HomeRow.ForumItem>().map { it.forum.fid },
        )

        val byNameIgnoringCase = buildHomeRows(
            forums = listOf(Forum(fid = 1, name = "WoW Reader")),
            favorites = emptyList(),
            query = "wow",
        )
        assertEquals(
            listOf(1),
            byNameIgnoringCase.filterIsInstance<HomeRow.ForumItem>().map { it.forum.fid },
        )
    }

    @Test
    fun searchKeepsGroupingHeadersAndReportsResultSection() {
        val rows = buildHomeRows(forums, emptyList(), "二次元")

        assertTrue(rows.any { it is HomeRow.SectionHeader && it.title == "搜索结果" })
        assertTrue(rows.any { it is HomeRow.CategoryHeader && it.title == "动漫" })
        assertTrue(rows.any { it is HomeRow.GroupHeader && it.title == "二次元" })
        assertEquals(
            listOf(-447601),
            rows.filterIsInstance<HomeRow.ForumItem>().map { it.forum.fid },
        )
    }

    @Test
    fun noMatchProducesNoForumRows() {
        val rows = buildHomeRows(forums, emptyList(), "不存在的版面")
        assertTrue(rows.isEmpty())
    }

    @Test
    fun favoritesAreFilteredByTheSameSearch() {
        val rows = buildHomeRows(
            forums = forums,
            favorites = listOf(forums[0], forums[1]),
            query = "网事",
        )

        val favoritesHeader = rows.indexOfFirst {
            it is HomeRow.SectionHeader && it.title == "收藏"
        }
        assertTrue(favoritesHeader >= 0)

        val favoriteRows = rows
            .drop(favoritesHeader)
            .takeWhile { it !is HomeRow.SectionHeader || it.title != "搜索结果" }
            .filterIsInstance<HomeRow.ForumItem>()
        assertEquals(listOf(-7), favoriteRows.map { it.forum.fid })
    }
}
