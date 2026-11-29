package com.ngareader.data.prefs

import com.ngareader.core.model.Forum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumFavoritesCodecTest {
    @Test
    fun roundTripsAndToleratesCorruptPayload() {
        val raw = ForumFavoritesCodec.encode(
            listOf(
                Forum(fid = -7, name = "网事杂谈", group = "网事杂谈", category = "网事杂谈"),
                Forum(fid = 7, name = "艾泽拉斯议事厅", group = "魔兽", category = "游戏"),
                Forum(fid = 47206901, name = "[股市]技术分析", stid = 47206901, parentFid = 510567),
            ),
        )
        val decoded = ForumFavoritesCodec.decode(raw)
        assertEquals(3, decoded.size)
        assertEquals(-7, decoded[0].fid)
        assertEquals("网事杂谈", decoded[0].category)
        assertEquals(47206901, decoded[2].stid)
        assertEquals(510567, decoded[2].parentFid)
        assertTrue(ForumFavoritesCodec.decode("not-json").isEmpty())
        assertTrue(ForumFavoritesCodec.decode(null).isEmpty())
    }
}
