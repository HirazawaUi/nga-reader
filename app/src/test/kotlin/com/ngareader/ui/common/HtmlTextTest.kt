package com.ngareader.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlTextTest {

    @Test
    fun stripsHtmlAndDecodesNamedEntities() {
        val text = HtmlText.toReadableText(
            "<p>第一段 &amp; 第二段<br>换行 &lt;tag&gt; &quot;引号&quot;</p>",
        )
        assertTrue(text.contains("第一段 & 第二段"))
        assertTrue(text.contains("换行 <tag> \"引号\""))
        assertFalse(text.contains("<p>"))
        assertFalse(text.contains("&amp;"))
    }

    @Test
    fun decodesNumericEntities() {
        assertEquals("你好", HtmlText.decodeEntities("&#20320;&#x597D;"))
    }

    @Test
    fun removesUbbFormattingAndImageMarkup() {
        val text = HtmlText.toReadableText(
            "[b]粗体[/b] [url=https://example.test]链接[/url]" +
                "[img]https://images.example.test/a.jpg[/img]",
        )
        assertTrue(text.contains("粗体"))
        assertTrue(text.contains("链接"))
        assertFalse(text.contains("[b]"))
        assertFalse(text.contains("images.example.test"))
    }

    @Test
    fun extractsRemoteImagesFromHtmlAndUbb() {
        val urls = HtmlText.imageUrls(
            "<img src=\"https://images.example.test/a.jpg\">" +
                "[img]https://images.example.test/b.jpg[/img]",
        )
        assertEquals(
            listOf(
                "https://images.example.test/a.jpg",
                "https://images.example.test/b.jpg",
            ),
            urls,
        )
    }

    @Test
    fun onlyHttpsImagesAreRemote() {
        assertTrue(HtmlText.isRemoteImageUrl("https://images.example.test/a.jpg"))
        assertFalse(HtmlText.isRemoteImageUrl("http://images.example.test/a.jpg"))
        assertFalse(HtmlText.isRemoteImageUrl("https://user@images.example.test/a.jpg"))
        assertFalse(HtmlText.isRemoteImageUrl("file:///etc/passwd"))
        assertFalse(HtmlText.isRemoteImageUrl("content://private/image"))
        assertFalse(HtmlText.isRemoteImageUrl("javascript:alert(1)"))
        assertFalse(HtmlText.isRemoteImageUrl(""))
    }

    @Test
    fun normalisesBlankLinesAndWhitespace() {
        val text = HtmlText.toReadableText("<div>甲</div><div></div><div></div><div>乙</div>")
        assertEquals("甲\n\n乙", text)
    }

    @Test
    fun sanitizesLoneSurrogatesAndControlCharacters() {
        val input = "正常\u0000文本\uD800末尾"
        val text = HtmlText.sanitizeForCompose(input)
        assertTrue(text.contains("正常"))
        assertTrue(text.contains("文本"))
        assertFalse(text.contains('\u0000'))
        assertTrue(text.endsWith("末尾"))
    }

    @Test
    fun safeReadableTextNeverThrowsOnMalformedMarkup() {
        val text = HtmlText.safeReadableText("<div><span>内容</span><img src='bad'")
        assertTrue(text.contains("内容"))
    }
}
