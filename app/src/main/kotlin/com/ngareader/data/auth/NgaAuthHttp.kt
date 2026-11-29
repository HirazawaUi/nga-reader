package com.ngareader.data.auth

import com.ngareader.data.network.awaitSnapshot
import com.ngareader.data.network.readBodyBytes
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** Transport failure that is local policy, not a transient server/network problem. */
internal class NgaAuthPolicyException(message: String) : IOException(message)

/**
 * Small HTTPS-only OkHttp wrapper for auth traffic.
 *
 * Redirects are never delegated to OkHttp; they are followed manually only after
 * [NgaHostPolicy] approves the destination. The Cookie header is attached only
 * when the request URL is an approved NGA HTTPS URL.
 */
internal class NgaAuthHttp(
    client: OkHttpClient = defaultClient(),
) {
    private val client = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    data class ResponseData(
        val code: Int,
        val body: ByteArray,
        val setCookieHeaders: List<String>,
    )

    suspend fun get(
        url: HttpUrl,
        cookieHeader: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ResponseData = execute(
        Request.Builder()
            .url(url)
            .get()
            .withCommonHeaders(url, cookieHeader, extraHeaders)
            .build(),
    )

    suspend fun postMultipart(
        url: HttpUrl,
        fields: List<Pair<String, String>>,
        cookieHeader: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ResponseData {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .apply {
                for ((name, value) in fields) {
                    addFormDataPart(name, value)
                }
            }
            .build()
        return execute(
            Request.Builder()
                .url(url)
                .post(body)
                .withCommonHeaders(url, cookieHeader, extraHeaders)
                .build(),
        )
    }

    suspend fun postForm(
        url: HttpUrl,
        fields: List<Pair<String, String>>,
        cookieHeader: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ResponseData {
        val body = FormBody.Builder()
            .apply {
                for ((name, value) in fields) {
                    add(name, value)
                }
            }
            .build()
        return execute(
            Request.Builder()
                .url(url)
                .post(body)
                .withCommonHeaders(url, cookieHeader, extraHeaders)
                .build(),
        )
    }

    private fun Request.Builder.withCommonHeaders(
        url: HttpUrl,
        cookieHeader: String?,
        extraHeaders: Map<String, String>,
    ): Request.Builder {
        header("User-Agent", USER_AGENT)
        header("Accept", "application/json, text/plain, */*")
        for ((name, value) in extraHeaders) {
            header(name, value)
        }
        if (cookieHeader != null && NgaHostPolicy.isAllowedHttpsUrl(url)) {
            header("Cookie", cookieHeader)
        }
        return this
    }

    private suspend fun execute(initial: Request): ResponseData {
        var current = initial
        var redirectCount = 0

        while (true) {
            if (!NgaHostPolicy.isAllowedHttpsUrl(current.url)) {
                throw NgaAuthPolicyException("拒绝非 NGA HTTPS 请求")
            }

            val (data, location) = client.newCall(current).awaitSnapshot { response ->
                if (response.isRedirect) {
                    val target = response.header("Location")
                        ?: throw NgaAuthPolicyException("重定向缺少 Location")
                    ResponseData(response.code, ByteArray(0), emptyList()) to target
                } else {
                    snapshot(response) to null
                }
            }
            if (location == null) return data
            if (redirectCount++ >= MAX_REDIRECTS) {
                throw NgaAuthPolicyException("重定向次数过多")
            }
            val nextUrl = current.url.resolve(location)
                ?: throw NgaAuthPolicyException("无效的重定向地址")
            when (val decision = NgaHostPolicy.checkRedirect(current.url, nextUrl)) {
                is NgaHostPolicy.RedirectDecision.Rejected ->
                    throw NgaAuthPolicyException(decision.reason)
                NgaHostPolicy.RedirectDecision.Allowed -> Unit
            }

            val cookie = current.header("Cookie")
                ?.takeIf { NgaHostPolicy.isAllowedHttpsUrl(nextUrl) }
            val nextRequest = if (data.code == 307 || data.code == 308) {
                current.newBuilder()
                    .url(nextUrl)
                    .apply {
                        if (cookie == null) {
                            removeHeader("Cookie")
                        } else {
                            header("Cookie", cookie)
                        }
                    }
                    .build()
            } else {
                Request.Builder()
                    .url(nextUrl)
                    .get()
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .apply {
                        if (cookie != null) header("Cookie", cookie)
                    }
                    .build()
            }
            current = nextRequest
        }
    }

    private fun snapshot(response: okhttp3.Response): ResponseData {
        val body = response.readBodyBytes()
        return ResponseData(
            code = response.code,
            body = body,
            setCookieHeaders = response.headers("Set-Cookie"),
        )
    }

    companion object {
        const val USER_AGENT: String = "NGA_WP_JW"
        private const val MAX_REDIRECTS = 4

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
