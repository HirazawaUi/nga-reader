package com.ngareader.data.auth

import com.ngareader.core.model.UserIdentity
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

sealed interface LoginParseResult {
    data class Success(
        val uid: Long,
        val cid: String,
        val username: String?,
    ) : LoginParseResult

    data class Rejected(
        val kind: LoginRejection,
        val message: String,
    ) : LoginParseResult

    data class Malformed(val message: String) : LoginParseResult
}

enum class LoginRejection {
    CAPTCHA,
    INVALID_CREDENTIALS,
    SERVER,
}

sealed interface IdentityParseResult {
    data class Success(val identity: UserIdentity) : IdentityParseResult

    data class InvalidSession(val message: String) : IdentityParseResult

    /** Unparseable or non-auth server failure; the saved session must be kept. */
    data class Malformed(val message: String) : IdentityParseResult
}

/**
 * Pure NGA auth response parser.
 *
 * NGA wraps JSON in `window.script_muti_get_var_store=` and may encode the
 * response as GBK/GB18030 regardless of the Content-Type header. A successful
 * login is only reported when the payload actually names the account; an HTTP 200
 * public page is never treated as success.
 */
object NgaAuthParser {
    private val GB18030: Charset = Charset.forName("GB18030")
    private val PREFIX = Regex("""^\s*window\.script_muti_get_var_store\s*=\s*""")
    private val INVALID_SESSION_MARKERS = listOf(
        "未登录",
        "请登录",
        "重新登录",
        "登录已过期",
        "登录失效",
        "会话过期",
        "session expired",
        "not logged in",
        "unauthorized",
    )

    fun decodeBody(bytes: ByteArray): String {
        val text = decodeText(bytes)
        return text
            .removePrefix("\uFEFF")
            .let { PREFIX.replaceFirst(it, "") }
            .trim()
    }

    /**
     * NGA's `__output=11` is documented as UTF-8 but the legacy `__output=8`
     * and some error pages are GBK/GB18030. Try strict UTF-8 first, then fall
     * back to GB18030; never trust the Content-Type charset.
     */
    private fun decodeText(bytes: ByteArray): String {
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            bytes.toString(GB18030)
        }
    }

    fun parseLogin(
        bytes: ByteArray,
        setCookieHeaders: List<String> = emptyList(),
    ): LoginParseResult {
        val root = parseRoot(decodeBody(bytes))
            ?: return LoginParseResult.Malformed("登录响应不是有效 JSON")

        val errorText = extractErrorText(root)
        if (errorText != null) {
            return LoginParseResult.Rejected(classifyLoginError(errorText), errorText)
        }

        val cookieUid = setCookieHeaders.firstNotNullOfOrNull {
            NgaCookieParser.parseSetCookieValue(it, NgaCookieParser.UID_COOKIE)?.toLongOrNull()
        }
        val cookieCid = setCookieHeaders.firstNotNullOfOrNull {
            NgaCookieParser.parseSetCookieValue(it, NgaCookieParser.CID_COOKIE)
        }
        val arrayUid = dataArrayUid(root)
        val arrayCid = dataArrayCid(root)

        val loginObject = findObject(root) { obj ->
            readUid(obj) != null && readCid(obj) != null
        }
        if (loginObject == null) {
            val uid = findUid(root) ?: arrayUid ?: cookieUid
            val cid = findCid(root) ?: arrayCid ?: cookieCid
            if (uid == null || cid == null) {
                return LoginParseResult.Malformed("登录响应缺少 uid 或 cid")
            }
            return LoginParseResult.Success(
                uid = uid,
                cid = cid,
                username = findUsernameForUid(root, uid),
            )
        }

        val uid = readUid(loginObject) ?: arrayUid ?: cookieUid
            ?: return LoginParseResult.Malformed("登录响应缺少 uid")
        val cid = readCid(loginObject) ?: arrayCid ?: cookieCid
            ?: return LoginParseResult.Malformed("登录响应缺少 cid")
        val username = readUsername(loginObject) ?: findUsernameForUid(root, uid)
        return LoginParseResult.Success(uid = uid, cid = cid, username = username)
    }

    fun parseIdentity(bytes: ByteArray): IdentityParseResult {
        val root = parseRoot(decodeBody(bytes))
            ?: return IdentityParseResult.Malformed("身份响应不是有效 JSON")

        val errorText = extractErrorText(root)
        if (errorText != null) {
            return if (isInvalidSessionText(errorText)) {
                IdentityParseResult.InvalidSession(errorText)
            } else {
                IdentityParseResult.Malformed(errorText)
            }
        }

        val identityObject = findObject(root) { obj ->
            readUid(obj) != null && readUsername(obj) != null
        } ?: return IdentityParseResult.Malformed("身份响应缺少 uid 或 username")

        val uid = readUid(identityObject)
            ?: return IdentityParseResult.Malformed("身份响应缺少 uid")
        val username = readUsername(identityObject)
            ?: return IdentityParseResult.Malformed("身份响应缺少 username")
        return IdentityParseResult.Success(UserIdentity(uid = uid, username = username))
    }

    fun isInvalidSessionText(text: String): Boolean {
        val lower = text.lowercase(Locale.ROOT)
        return INVALID_SESSION_MARKERS.any { lower.contains(it) }
    }

    private fun classifyLoginError(text: String): LoginRejection {
        val lower = text.lowercase(Locale.ROOT)
        if (lower.contains("验证码") || lower.contains("captcha")) {
            return LoginRejection.CAPTCHA
        }
        if (lower.contains("密码") ||
            lower.contains("账号") ||
            lower.contains("用户名") ||
            lower.contains("手机号") ||
            lower.contains("password")
        ) {
            return LoginRejection.INVALID_CREDENTIALS
        }
        return LoginRejection.SERVER
    }

    private fun parseRoot(text: String): Any? {
        if (text.isBlank()) return null
        val first = text.firstOrNull()
        if (first != '{' && first != '[') return null
        return try {
            JSONTokener(text).nextValue()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * NGA's `error` field is falsy on success. On failure it can be a string,
     * an array, or an object with numeric keys. Collect the human-readable text.
     */
    private fun extractErrorText(root: Any?): String? {
        val error = when (root) {
            is JSONObject -> if (root.has("error") && !root.isNull("error")) root.opt("error") else null
            else -> null
        } ?: return null
        return collectText(error)?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    }

    private fun collectText(value: Any?): String? {
        return when (value) {
            null, JSONObject.NULL -> null
            is String -> value.takeIf { it.isNotBlank() }
            is Number -> if (value.toInt() == 0) null else value.toString()
            is Boolean -> if (value) "服务器返回错误" else null
            is JSONArray -> {
                val parts = mutableListOf<String>()
                for (i in 0 until value.length()) {
                    collectText(value.opt(i))?.let(parts::add)
                }
                parts.joinToString(" ").takeIf { it.isNotBlank() }
            }
            is JSONObject -> {
                val parts = mutableListOf<String>()
                for (key in value.keys()) {
                    collectText(value.opt(key))?.let(parts::add)
                }
                parts.joinToString(" ").takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }

    private fun findObject(root: Any?, predicate: (JSONObject) -> Boolean): JSONObject? {
        val budget = intArrayOf(0)
        return findObject(root, predicate, depth = 0, budget = budget)
    }

    private fun findObject(
        value: Any?,
        predicate: (JSONObject) -> Boolean,
        depth: Int,
        budget: IntArray,
    ): JSONObject? {
        if (depth > 8 || budget[0] > 2_000) return null
        budget[0]++
        return when (value) {
            is JSONObject -> {
                if (predicate(value)) return value
                for (key in value.keys()) {
                    findObject(value.opt(key), predicate, depth + 1, budget)?.let { return it }
                }
                null
            }
            is JSONArray -> {
                for (i in 0 until value.length()) {
                    findObject(value.opt(i), predicate, depth + 1, budget)?.let { return it }
                }
                null
            }
            else -> null
        }
    }

    private fun findUid(root: Any?): Long? {
        return findObject(root) { readUid(it) != null }?.let(::readUid)
    }

    /**
     * NGA's native login response also exposes the account as
     * `data[1] = uid` and `data[2] = cid`, independently of the
     * `data[3]` object.
     */
    private fun dataArrayUid(root: Any?): Long? {
        val data = (root as? JSONObject)?.optJSONArray("data") ?: return null
        if (data.length() <= 1) return null
        return readUidValue(data.opt(1))
    }

    private fun dataArrayCid(root: Any?): String? {
        val data = (root as? JSONObject)?.optJSONArray("data") ?: return null
        if (data.length() <= 2) return null
        return readCidValue(data.opt(2))
    }

    private fun readUidValue(value: Any?): Long? {
        return when (value) {
            is Number -> value.toLong().takeIf { it > 0 }
            is String -> NgaCookieParser.parseUid(value.trim())
            else -> null
        }
    }

    private fun readCidValue(value: Any?): String? {
        val text = (value as? String)?.trim() ?: return null
        return text.takeIf { NgaCookieParser.isValidCid(it) }
    }

    private fun findCid(root: Any?): String? {
        return findObject(root) { readCid(it) != null }?.let(::readCid)
    }

    private fun findUsernameForUid(root: Any?, uid: Long): String? {
        return findObject(root) { obj ->
            readUid(obj) == uid && readUsername(obj) != null
        }?.let(::readUsername)
    }

    private fun readUid(obj: JSONObject): Long? {
        if (!obj.has("uid") || obj.isNull("uid")) return null
        return when (val value = obj.opt("uid")) {
            is Number -> value.toLong().takeIf { it > 0 }
            is String -> NgaCookieParser.parseUid(value.trim())
            else -> null
        }
    }

    private fun readCid(obj: JSONObject): String? {
        for (key in listOf("cid", "token")) {
            if (!obj.has(key) || obj.isNull(key)) continue
            val value = obj.opt(key) as? String ?: continue
            val trimmed = value.trim()
            if (NgaCookieParser.isValidCid(trimmed)) return trimmed
        }
        return null
    }

    private fun readUsername(obj: JSONObject): String? {
        if (!obj.has("username") || obj.isNull("username")) return null
        val value = obj.opt("username") as? String ?: return null
        return value.trim().takeIf { it.isNotEmpty() && it.length <= 200 }
    }
}
