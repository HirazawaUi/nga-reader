package com.ngareader.data.auth

import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Pure allow-list policy for every authenticated NGA request.
 *
 * NGA credentials must only ever be sent to an exact NGA host over HTTPS. The
 * check is deliberately strict: subdomains, look-alike hosts, trailing dots and
 * cleartext URLs are all rejected.
 */
object NgaHostPolicy {
    const val HOST_BBS: String = "bbs.nga.cn"
    const val HOST_NGABBS: String = "ngabbs.com"

    val allowedHosts: Set<String> = setOf(HOST_BBS, HOST_NGABBS)

    /** True only for the two exact hosts NGA uses for its authenticated API. */
    fun isAllowedHost(host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        return host.lowercase(Locale.ROOT) in allowedHosts
    }

    /** True only for an HTTPS URL whose host is exactly on the allow-list. */
    fun isAllowedHttpsUrl(url: HttpUrl?): Boolean {
        return url != null && url.isHttps && url.port == 443 &&
            url.username.isEmpty() && url.password.isEmpty() && isAllowedHost(url.host)
    }

    /** Convenience overload for callers that have a raw URL string. */
    fun isAllowedHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return isAllowedHttpsUrl(url.toHttpUrlOrNull())
    }

    /**
     * Redirect policy. A redirect is followed only when the source is already an
     * approved NGA HTTPS origin and the destination is an approved NGA HTTPS
     * origin. This rejects both non-NGA redirects and HTTPS downgrades.
     */
    fun checkRedirect(from: HttpUrl, to: HttpUrl): RedirectDecision {
        if (!from.isHttps) {
            return RedirectDecision.Rejected("拒绝从非 HTTPS 地址重定向")
        }
        if (!to.isHttps) {
            return RedirectDecision.Rejected("拒绝 HTTPS 降级重定向")
        }
        if (!isAllowedHttpsUrl(from) || !isAllowedHttpsUrl(to)) {
            return RedirectDecision.Rejected("拒绝跳转到非 NGA HTTPS 地址")
        }
        return RedirectDecision.Allowed
    }

    fun checkRedirect(from: String?, to: String?): RedirectDecision {
        val source = from?.toHttpUrlOrNull()
            ?: return RedirectDecision.Rejected("无效的重定向来源")
        val destination = to?.toHttpUrlOrNull()
            ?: return RedirectDecision.Rejected("无效的重定向目标")
        return checkRedirect(source, destination)
    }

    sealed interface RedirectDecision {
        data object Allowed : RedirectDecision

        data class Rejected(val reason: String) : RedirectDecision
    }
}
