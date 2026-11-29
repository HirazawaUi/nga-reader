package com.ngareader.data.network

import java.io.IOException
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

internal suspend fun <T> Call.awaitSnapshot(read: (Response) -> T): T =
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (!continuation.isActive) {
                    response.close()
                    return
                }
                continuation.resumeWith(runCatching { response.use(read) })
            }
        })
    }

private const val MAX_RESPONSE_BYTES = 8L * 1024 * 1024

/** Bound the decoded body even when the length is absent or compression is used. */
internal fun Response.readBodyBytes(): ByteArray {
    val responseBody = body ?: return ByteArray(0)
    val source = responseBody.source()
    if (responseBody.contentLength() > MAX_RESPONSE_BYTES || source.request(MAX_RESPONSE_BYTES + 1)) {
        throw IOException("NGA response exceeded the size limit")
    }
    return source.readByteArray()
}
