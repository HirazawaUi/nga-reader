package com.ngareader.data.nga

import com.ngareader.core.model.ForumQuery
import com.ngareader.core.model.NgaError
import com.ngareader.data.auth.NgaHostPolicy
import com.ngareader.data.network.awaitSnapshot
import com.ngareader.data.network.readBodyBytes
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

/** Pure URL policy used by the native NGA transport. */
object NgaUrlPolicy {
    val allowedHosts: Set<String> = NgaHostPolicy.allowedHosts

    fun isAllowedHost(host: String?): Boolean =
        NgaHostPolicy.isAllowedHost(host)

    fun isAllowedUrl(url: HttpUrl?): Boolean =
        NgaHostPolicy.isAllowedHttpsUrl(url)

    fun shouldAttachCookie(url: HttpUrl?, cookie: String?): Boolean =
        !cookie.isNullOrBlank() && isAllowedUrl(url)

    fun checkRedirect(from: HttpUrl, to: HttpUrl): String? {
        if (!from.isHttps || !to.isHttps) return "拒绝 HTTPS 降级或非 HTTPS 请求"
        if (!isAllowedUrl(from) || !isAllowedUrl(to)) return "拒绝跳转到非 NGA HTTPS 地址"
        return null
    }
}

data class NgaHttpResponse(
    val code: Int,
    val body: ByteArray,
    val charset: Charset? = null,
)

/**
 * The only network seam in the data layer. Tests inject a fake transport and can
 * assert exactly which pages were requested; production uses OkHttp.
 */
interface NgaTransport {
    suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse
    suspend fun postForm(url: HttpUrl, cookieHeader: String?, fields: Map<String, String>): NgaHttpResponse =
        throw IOException("POST transport unavailable")
}

class OkHttpNgaTransport(
    client: OkHttpClient = defaultClient(),
) : NgaTransport {
    private val client = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    override suspend fun get(url: HttpUrl, cookieHeader: String?): NgaHttpResponse =
        execute(url, cookieHeader, null)

    override suspend fun postForm(
        url: HttpUrl,
        cookieHeader: String?,
        fields: Map<String, String>,
    ): NgaHttpResponse = execute(url, cookieHeader, fields)

    private suspend fun execute(
        url: HttpUrl,
        cookieHeader: String?,
        fields: Map<String, String>?,
    ): NgaHttpResponse {
        if (!NgaUrlPolicy.isAllowedUrl(url)) {
            throw IOException("拒绝非 NGA HTTPS 请求")
        }

        var current = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://bbs.nga.cn/")
            .apply {
                if (fields != null) {
                    val form = FormBody.Builder().apply {
                        fields.forEach { (key, value) -> add(key, value) }
                    }.build()
                    post(object : RequestBody() {
                        override fun contentType() = form.contentType()
                        override fun contentLength() = form.contentLength()
                        override fun writeTo(sink: BufferedSink) = form.writeTo(sink)
                        override fun isOneShot() = true
                    })
                }
                if (cookieHeader != null && NgaUrlPolicy.shouldAttachCookie(url, cookieHeader)) {
                    header("Cookie", cookieHeader)
                }
            }
            .build()

        var redirects = 0
        while (true) {
            val (data, location) = client.newCall(current).awaitSnapshot { response ->
                if (response.isRedirect) {
                    val target = response.header("Location")
                        ?: throw IOException("NGA 重定向缺少 Location")
                    NgaHttpResponse(response.code, ByteArray(0)) to target
                } else {
                    NgaHttpResponse(
                        response.code,
                        response.readBodyBytes(),
                        response.body?.contentType()?.charset(),
                    ) to null
                }
            }
            if (location == null) return data
            if (fields != null) return data
            if (redirects++ >= MAX_REDIRECTS) {
                throw IOException("NGA 重定向次数过多")
            }
            val next = current.url.resolve(location)
                ?: throw IOException("无效的 NGA 重定向地址")
            NgaUrlPolicy.checkRedirect(current.url, next)?.let { throw IOException(it) }
            current = current.newBuilder().url(next).build()
        }
    }

    companion object {
        const val USER_AGENT = "NGA_Official/80023 (Linux; Android 14)"
        private const val MAX_REDIRECTS = 4

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}

internal fun HttpUrl.Builder.addForumFilters(query: ForumQuery) {
    if (query.keyword.isNotBlank()) {
        addQueryParameter("key", query.keyword).addQueryParameter("__inchst", "UTF8")
        if (query.searchContent) addQueryParameter("content", "1")
    }
    if (query.featuredOnly) addQueryParameter("recommend", "1")
    query.sort.parameter?.let { addQueryParameter("order_by", it) }
}

internal fun NgaHttpResponse.isSuccess(): Boolean = code in 200..299

internal fun Throwable.toNgaError(prefix: String): NgaError {
    return when (this) {
        is SocketTimeoutException,
        is InterruptedIOException,
        -> NgaError.Timeout("$prefix：网络超时", this)
        is IOException -> NgaError.Network("$prefix：网络连接失败", this)
        else -> NgaError.Unknown("$prefix：未知错误", this)
    }
}
