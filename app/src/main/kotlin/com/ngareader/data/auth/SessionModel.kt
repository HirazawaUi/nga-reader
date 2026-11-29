package com.ngareader.data.auth

import com.ngareader.core.model.UserIdentity
import org.json.JSONObject

/**
 * The complete protected session record. It contains display metadata only; there is
 * deliberately no password, captcha, cookie header or token field.
 */
data class StoredSession(
    val uid: Long,
    val cid: String,
    val username: String,
    val savedAt: Long,
) {
    fun identity(): UserIdentity = UserIdentity(uid = uid, username = username)
}

/**
 * Pure serialization boundary for the encrypted session payload. Keeping this
 * separate from Android Keystore lets local JVM tests prove that a password can
 * never enter the persisted record.
 */
object SessionSerializer {
    private const val KEY_UID = "uid"
    private const val KEY_CID = "cid"
    private const val KEY_USERNAME = "username"
    private const val KEY_SAVED_AT = "savedAt"

    fun encode(session: StoredSession): String {
        require(session.uid > 0) { "uid must be positive" }
        require(NgaCookieParser.isValidCid(session.cid)) { "invalid cid" }
        require(session.username.isNotBlank()) { "username must not be blank" }
        require(session.savedAt > 0) { "savedAt must be positive" }
        return JSONObject()
            .put(KEY_UID, session.uid)
            .put(KEY_CID, session.cid)
            .put(KEY_USERNAME, session.username)
            .put(KEY_SAVED_AT, session.savedAt)
            .toString()
    }

    /** Unknown fields (for example a stray `password`) are ignored, never copied. */
    fun decode(raw: String?): StoredSession? {
        if (raw.isNullOrBlank()) return null
        val json = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return null
        }
        val uid = json.optLong(KEY_UID, 0L)
        if (uid <= 0) return null
        val cid = json.optString(KEY_CID, "")
        if (!NgaCookieParser.isValidCid(cid)) return null
        val username = json.optString(KEY_USERNAME, "").trim()
        if (username.isEmpty()) return null
        val savedAt = json.optLong(KEY_SAVED_AT, 0L)
        if (savedAt <= 0) return null
        return StoredSession(uid = uid, cid = cid, username = username, savedAt = savedAt)
    }
}
