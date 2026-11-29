package com.ngareader.ui.forum

import com.ngareader.data.auth.SessionProvider
import com.ngareader.data.nga.DefaultNgaApi
import com.ngareader.data.nga.NgaHttpResponse
import com.ngareader.data.nga.NgaTransport
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadThumbnailLoaderTest {
    private val guest = object : SessionProvider {
        override fun cookieHeader(): String? = null
        override fun uid(): Long? = null
    }

    @Test
    fun loadsUpToThreeDistinctImagesFromTheOpeningPostAndCachesThem() = runTest {
        val requests = mutableListOf<HttpUrl>()
        val loader = loader { url ->
            requests += url
            response(
                """{"data":{"__T":{"tid":42},"__R":[
                    {"tid":42,"pid":10,"lou":1,"content":"[img]./reply.jpg[/img]"},
                    {"tid":42,"pid":0,"lou":0,"content":"[img=320,180]./original.jpg[/img]<img src='about:blank'><img src='https://example.com/photo.jpg?a=1&amp;b=2'><img src='https://img4.nga.cn/ngabbs/post/smile/ac39.png'>",
                     "attachs":[{"attachurl":"./original.jpg"},{"attachurl":"./extra.jpg"},{"attachurl":"./fourth.jpg"}]}
                ]}}""",
            )
        }
        val expected = listOf(
            "https://img.nga.cn/attachments/original.jpg",
            "https://example.com/photo.jpg?a=1&b=2",
            "https://img.nga.cn/attachments/extra.jpg",
        )

        assertEquals(expected, loader.load(42))
        assertEquals(expected, loader.load(42))
        assertEquals("/read.php", requests.single().encodedPath)
        assertEquals("42", requests.single().queryParameter("tid"))
        assertEquals("1", requests.single().queryParameter("page"))
        loader.invalidate(listOf(42))
        assertEquals(expected, loader.load(42))
        assertEquals(2, requests.size)
    }

    @Test
    fun retriesFailedRequestsAndCachesTextOnlyOpeningPosts() = runTest {
        var requests = 0
        val loader = loader {
            requests++
            if (requests == 1) NgaHttpResponse(503, byteArrayOf()) else response(
                """{"data":{"__T":{"tid":42},"__R":[
                    {"tid":42,"pid":0,"lou":0,"content":"正文"},
                    {"tid":42,"pid":10,"lou":1,"content":"[img]./reply.jpg[/img]"}
                ]}}""",
            )
        }

        repeat(3) { assertEquals(emptyList<String>(), loader.load(42)) }
        assertEquals(2, requests)
    }

    private fun loader(get: (HttpUrl) -> NgaHttpResponse): ThreadThumbnailLoader {
        val transport = object : NgaTransport {
            override suspend fun get(url: HttpUrl, cookieHeader: String?) = get(url)
        }
        return ThreadThumbnailLoader(DefaultNgaApi(guest, transport))
    }

    private fun response(json: String) = NgaHttpResponse(200, json.toByteArray(), Charsets.UTF_8)
}
