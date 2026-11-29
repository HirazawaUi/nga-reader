package com.ngareader.ui.home

import com.ngareader.core.model.Forum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCatalogTest {
    private val forums = listOf(
        Forum(7, "艾泽拉斯议事厅", "魔兽世界", "游戏"),
        Forum(-7, "网事杂谈", "杂谈", "生活"),
        Forum(-447601, "二次元国家地理", "二次元", "动漫"),
        Forum(47206901, "[股市]技术分析", "股市", "财经", stid = 47206901),
        Forum(8, "任务攻略", "魔兽世界", "游戏"),
        Forum(9, "游戏新闻", "资讯", "游戏"),
    )

    @Test
    fun catalogPreservesTheServerOrderAndEveryDistinctBoard() {
        val catalog = buildHomeCatalog(forums + forums.first())
        assertEquals(listOf("游戏", "生活", "动漫", "财经"), catalog.map { it.name })
        assertEquals(listOf("魔兽世界", "资讯"), catalog.first().groups.map { it.name })
        assertEquals(listOf(7, 8), catalog.first().groups.first().forums.map { it.fid })
        assertEquals(3, catalog.first().boardCount)
        assertEquals(forums.toSet(), catalog.flatMap { category -> category.groups.flatMap { it.forums } }.toSet())
    }

    @Test
    fun catalogKeepsBoardsWithoutACategoryOrGroup() {
        val forum = Forum(999, "本地版面", group = "")
        val category = buildHomeCatalog(listOf(forum)).single()
        assertEquals("其他", category.name)
        assertEquals(listOf(BoardGroup("其他", listOf(forum))), category.groups)
    }

    @Test
    fun searchMatchesNameGroupAndCategory() {
        assertEquals(listOf(7), searchHomeForums(forums, emptyList(), " 议事厅 ").map { it.fid })
        assertEquals(listOf(7, 8), searchHomeForums(forums, emptyList(), "魔兽").map { it.fid })
        assertEquals(listOf(47206901), searchHomeForums(forums, emptyList(), "财经").map { it.fid })
        assertEquals(listOf(1), searchHomeForums(listOf(Forum(1, "WoW Reader")), emptyList(), "wow").map { it.fid })
    }

    @Test
    fun searchRanksNamesAheadOfGroupsAndCategoriesAcrossTheWholeCatalog() {
        val boards = listOf(
            Forum(1, "论坛", category = "魔兽"),
            Forum(2, "攻略", group = "魔兽", category = "游戏"),
            Forum(3, "聊魔兽", category = "社区"),
            Forum(4, "魔兽世界", category = "游戏"),
            Forum(5, "魔兽", category = "动漫"),
        )

        assertEquals(listOf(5, 4, 3, 2, 1), searchHomeForums(boards, emptyList(), "魔兽").map { it.fid })
    }

    @Test
    fun searchIncludesLocalOnlyFavoritesAndDeduplicatesRemoteFavorites() {
        val localOnly = Forum(999, "本地收藏版面")
        assertEquals(listOf(localOnly), searchHomeForums(forums, listOf(localOnly), "本地"))
        assertEquals(listOf(forums[1]), searchHomeForums(forums, listOf(forums[1]), "网事"))
    }

    @Test
    fun noMatchProducesNoResults() {
        assertTrue(searchHomeForums(forums, emptyList(), "不存在的版面").isEmpty())
    }
}
