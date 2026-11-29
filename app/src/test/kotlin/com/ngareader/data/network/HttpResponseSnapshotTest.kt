package com.ngareader.data.network

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpResponseSnapshotTest {
    @Test
    fun cancellationCancelsTheCallWhileReadingTheBody() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("test").setBodyDelay(5, TimeUnit.SECONDS))
            val readStarted = CountDownLatch(1)
            val callCancelled = CountDownLatch(1)
            val client = OkHttpClient.Builder()
                .eventListener(object : EventListener() {
                    override fun canceled(call: Call) {
                        callCancelled.countDown()
                    }
                })
                .build()
            val call = client.newCall(Request.Builder().url(server.url("/")).build())
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                call.awaitSnapshot {
                    readStarted.countDown()
                    it.readBodyBytes()
                }
            }
            try {
                assertTrue(readStarted.await(3, TimeUnit.SECONDS))
            } finally {
                job.cancelAndJoin()
            }
            assertTrue(callCancelled.await(1, TimeUnit.SECONDS))
        }
    }

    @Test
    fun oversizedChunkedResponseIsRejectedWithoutAContentLength() = runBlocking {
        MockWebServer().use { server ->
            val oversized = Buffer().write(ByteArray(8 * 1024 * 1024 + 1))
            server.enqueue(MockResponse().setChunkedBody(oversized, 64 * 1024))
            val request = Request.Builder().url(server.url("/")).build()

            val failure = runCatching {
                OkHttpClient().newCall(request).awaitSnapshot { it.readBodyBytes() }
            }.exceptionOrNull()

            assertTrue(failure is IOException)
            assertEquals("NGA response exceeded the size limit", failure?.message)
        }
    }
}
