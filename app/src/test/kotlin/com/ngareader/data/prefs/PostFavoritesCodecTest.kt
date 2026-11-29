package com.ngareader.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PostFavoritesCodecTest {
    @Test
    fun roundTripsThreadAndReplyLinksWithTheirLabels() {
        val posts = listOf(
            FavoritePost(PostLink(42, 0), "主题", "楼主", "主楼"),
            FavoritePost(PostLink(42, 12345678901L), "主题", "回复者", "3楼的回复", page = 3),
        )
        assertEquals(posts, PostFavoritesCodec.decode(PostFavoritesCodec.encode(posts)))
        assertEquals("https://bbs.nga.cn/read.php?tid=42", posts[0].link.url)
        assertEquals("https://bbs.nga.cn/read.php?tid=42&pid=12345678901", posts[1].link.url)
    }

    @Test
    fun ignoresCorruptEntriesAndKeepsOnlyOneFavoritePerReply() {
        val raw = """[null,{"tid":42},{"tid":0,"pid":9},{"tid":42,"pid":9},{"tid":42,"pid":9}]"""
        assertEquals(PostLink(42, 9), PostFavoritesCodec.decode(raw).single().link)
        assertTrue(PostFavoritesCodec.decode("not-json").isEmpty())
    }
}
