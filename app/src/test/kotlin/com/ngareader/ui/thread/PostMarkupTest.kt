package com.ngareader.ui.thread

import com.ngareader.core.model.ThreadTarget
import com.ngareader.data.nga.NgaAcEmoticons
import com.ngareader.ui.account.allowedGuestPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostMarkupTest {
    @Test
    fun recognizesBothAcGroupsIncludingEscapedAndRepeatedTokens() {
        val fragment = PostMarkup.parse("前&#91;s:ac:哭笑&#93;[s:a2:那个…][S:ac:哭笑][s:ac:不存在][s:pg:吃瓜]后")
        val images = NgaAcEmoticons.findIn(fragment.text()).map { (_, emoticon) -> emoticon }.toList()
        assertEquals(listOf("哭笑", "那个…", "哭笑"), images.map { it.name })
        assertEquals(
            listOf("ac15.png", "a2_08.png", "ac15.png"),
            images.map { it.url.removePrefix("https://img4.nga.cn/ngabbs/post/smile/") },
        )
    }

    @Test
    fun quoteAndFormattingRetainTheOriginalThreadPageAndPid() {
        val fragment = PostMarkup.parse(
            "[quote][pid=12,42,3]引用[/pid][b]正文[/b][/quote][collapse=细节]补充[/collapse]",
        )
        val quote = requireNotNull(fragment.selectFirst("blockquote"))
        val link = requireNotNull(quote.selectFirst("a"))
        assertEquals(ThreadTarget(42, 12, 3), PostMarkup.target(link.attr("href"), currentTid = 99))
        assertEquals("正文", quote.selectFirst("b")?.text())
        assertEquals("细节", fragment.selectFirst("nga-spoiler")?.attr("title"))
    }

    @Test
    fun pidOnlyLinksDoNotAssumeTheyBelongToTheCurrentThread() {
        assertEquals(ThreadTarget(0, 12), PostMarkup.target("/read.php?pid=12", 99))
        assertEquals(ThreadTarget(99, 12), PostMarkup.target("#pid12Anchor", 99))
        assertNull(PostMarkup.target("https://bbs.nga.cn.evil.test/read.php?tid=42", 99))
        assertNull(PostMarkup.address("javascript:alert(1)"))
    }

    @Test
    fun scriptsAreDiscardedWhileCodeBlocksKeepLiteralMarkup() {
        val fragment = PostMarkup.parse("<script>malicious()</script>[code]<b>[b]demo[/b]</b>[/code]")
        assertTrue(fragment.select("script").isEmpty())
        assertEquals("<b>[b]demo[/b]</b>", fragment.selectFirst("pre")?.wholeText())
        assertFalse(fragment.text().contains("malicious"))
    }

    @Test
    fun guestProfileOnlyLoadsOfficialHttpsReadingPages() {
        assertTrue(allowedGuestPage("https://bbs.nga.cn/thread.php?fid=-10"))
        assertTrue(allowedGuestPage("https://ngabbs.com/read.php?pid=11"))
        assertFalse(allowedGuestPage("https://bbs.nga.cn/nuke.php?__lib=login"))
        assertFalse(allowedGuestPage("https://bbs.nga.cn.evil.test/read.php?pid=11"))
        assertFalse(allowedGuestPage("http://bbs.nga.cn/read.php?pid=11"))
    }
}
