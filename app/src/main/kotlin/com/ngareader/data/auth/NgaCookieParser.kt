package com.ngareader.data.auth

/**
 * Parsed NGA session cookies. These two values are the only credentials the app
 * persists; the password and captcha are never stored.
 */
data class NgaSessionCookies(
    val uid: Long,
    val cid: String,
) {
    fun header(): String = NgaCookieParser.formatSessionCookie(uid, cid)
}

/** A Set-Cookie value kept only in the in-memory captcha handshake jar. */
data class NgaSetCookie(
    val name: String,
    val value: String,
)

/**
 * Parsing rules for Cookie and Set-Cookie headers.
 *
 * The parser is intentionally conservative: unknown cookie names are ignored,
 * malformed or missing values reject the whole session, and values that could be
 * used for header injection are rejected. This keeps the imported WebView session
 * limited to exactly `ngaPassportUid` and `ngaPassportCid`.
 */
object NgaCookieParser {
    const val UID_COOKIE: String = "ngaPassportUid"
    const val CID_COOKIE: String = "ngaPassportCid"
    const val OID_COOKIE: String = "ngaPassportOid"
    const val CAPTCHA_COOKIE: String = "reg_vcode"

    val ngaCookieNames: Set<String> = setOf(
        UID_COOKIE,
        CID_COOKIE,
        OID_COOKIE,
        CAPTCHA_COOKIE,
    )

    private const val MAX_CID_LENGTH = 512
    private const val MAX_CAPTCHA_LENGTH = 64
    private const val CID_ALLOWED =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789._~%+/=-"
    private const val CAPTCHA_ALLOWED =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    /** Parse a WebView Cookie header, ignoring every non-NGA cookie. */
    fun parseSessionCookies(cookieHeader: String?): NgaSessionCookies? {
        if (cookieHeader.isNullOrBlank()) return null

        var uid: Long? = null
        var cid: String? = null
        for (part in cookieHeader.split(';')) {
            val separator = part.indexOf('=')
            if (separator <= 0) continue
            val name = part.substring(0, separator).trim()
            if (name != UID_COOKIE && name != CID_COOKIE) continue
            val value = unquote(part.substring(separator + 1).trim())
            if (name == UID_COOKIE) {
                // First occurrence wins; do not let a later duplicate replace it.
                if (uid == null) uid = parseUid(value)
            } else {
                if (cid == null && isValidCid(value)) cid = value
            }
        }

        val parsedUid = uid ?: return null
        val parsedCid = cid ?: return null
        return NgaSessionCookies(parsedUid, parsedCid)
    }

    /**
     * Parse the first `name=value` pair of a Set-Cookie header into an NGA-only
     * cookie. Returns null for unrelated names or values that fail the
     * conservative value check. These values stay in memory only.
     */
    fun parseSetCookie(setCookieHeader: String?): NgaSetCookie? {
        if (setCookieHeader.isNullOrBlank()) return null
        val firstPair = setCookieHeader.substringBefore(';')
        val separator = firstPair.indexOf('=')
        if (separator <= 0) return null
        val name = firstPair.substring(0, separator).trim()
        if (name !in ngaCookieNames) return null
        val value = unquote(firstPair.substring(separator + 1).trim())
        if (!isValidCookieValue(value)) return null
        if (name == CAPTCHA_COOKIE && !isValidCaptchaValue(value)) return null
        if (name == CID_COOKIE && !isValidCid(value)) return null
        return NgaSetCookie(name = name, value = value)
    }

    /**
     * Parse the first `name=value` pair of a Set-Cookie header. Returns null for
     * unrelated cookie names or values that fail the conservative value check.
     */
    fun parseSetCookieValue(setCookieHeader: String?, cookieName: String): String? {
        if (setCookieHeader.isNullOrBlank() || cookieName.isBlank()) return null
        val firstPair = setCookieHeader.substringBefore(';')
        val separator = firstPair.indexOf('=')
        if (separator <= 0) return null
        if (firstPair.substring(0, separator).trim() != cookieName) return null
        val value = unquote(firstPair.substring(separator + 1).trim())
        return when (cookieName) {
            CAPTCHA_COOKIE -> value.takeIf { isValidCaptchaValue(it) }
            CID_COOKIE -> value.takeIf { isValidCid(it) }
            UID_COOKIE -> parseUid(value)?.toString()
            OID_COOKIE -> value.takeIf { isValidCookieValue(it) }
            else -> null
        }
    }

    fun formatSessionCookie(uid: Long, cid: String): String {
        require(uid > 0) { "uid must be positive" }
        require(isValidCid(cid)) { "invalid cid" }
        return "$UID_COOKIE=$uid; $CID_COOKIE=$cid"
    }

    fun isValidCid(value: String?): Boolean {
        if (value.isNullOrEmpty() || value.length > MAX_CID_LENGTH) return false
        return value.all { it in CID_ALLOWED }
    }

    fun isValidCaptchaValue(value: String?): Boolean {
        if (value.isNullOrEmpty() || value.length > MAX_CAPTCHA_LENGTH) return false
        return value.all { it in CAPTCHA_ALLOWED }
    }

    fun isValidCookieValue(value: String?): Boolean {
        if (value.isNullOrEmpty() || value.length > MAX_CID_LENGTH) return false
        return value.all { it in CID_ALLOWED }
    }

    fun parseUid(value: String?): Long? {
        if (value.isNullOrEmpty() || value.length > 20) return null
        if (!value.all { it in '0'..'9' }) return null
        return value.toLongOrNull()?.takeIf { it > 0 }
    }

    private fun unquote(value: String): String {
        if (value.length >= 2 && value.first() == '"' && value.last() == '"') {
            return value.substring(1, value.length - 1)
        }
        return value
    }
}
