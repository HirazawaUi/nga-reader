package com.ngareader.auth

import com.ngareader.data.auth.SessionSerializer
import com.ngareader.data.auth.StoredSession
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionSerializationTest {
    private val syntheticSession = StoredSession(
        uid = 123456,
        cid = "syntheticCid_123",
        username = "synthetic_user",
        savedAt = 1_700_000_000_000L,
    )

    @Test
    fun serializedPayloadContainsOnlySessionMetadata() {
        val encoded = SessionSerializer.encode(syntheticSession)
        val keys = JSONObject(encoded).keys().asSequence().toSet()
        assertEquals(setOf("uid", "cid", "username", "savedAt"), keys)
        assertFalse(encoded.contains("password", ignoreCase = true))
        assertFalse(encoded.contains("captcha", ignoreCase = true))
        assertFalse(encoded.contains("cookie", ignoreCase = true))
    }

    @Test
    fun dtoHasNoPasswordOrCaptchaField() {
        val fields = StoredSession::class.java.declaredFields
            .map { it.name.lowercase() }
        assertFalse(fields.any { it.contains("password") })
        assertFalse(fields.any { it.contains("captcha") })
        assertFalse(fields.any { it.contains("cookie") })
    }

    @Test
    fun decoderIgnoresExtraSecretFieldsAndReEncoderDropsThem() {
        val raw = JSONObject()
            .put("uid", 123456)
            .put("cid", "syntheticCid_123")
            .put("username", "synthetic_user")
            .put("savedAt", 1_700_000_000_000L)
            .put("password", "synthetic-password-must-not-persist")
            .put("captcha", "synthetic-captcha-must-not-persist")
            .toString()

        val decoded = SessionSerializer.decode(raw)
        assertEquals(syntheticSession, decoded)
        val reEncoded = SessionSerializer.encode(decoded!!)
        assertFalse(reEncoded.contains("synthetic-password", ignoreCase = true))
        assertFalse(reEncoded.contains("synthetic-captcha", ignoreCase = true))
        assertFalse(reEncoded.contains("password", ignoreCase = true))
    }

    @Test
    fun malformedPayloadIsRejected() {
        assertNull(SessionSerializer.decode(null))
        assertNull(SessionSerializer.decode(""))
        assertNull(SessionSerializer.decode("not-json"))
        assertNull(SessionSerializer.decode("""{"uid":0,"cid":"syntheticCid_123","username":"synthetic_user","savedAt":1}"""))
        assertNull(SessionSerializer.decode("""{"uid":123456,"cid":"bad value","username":"synthetic_user","savedAt":1}"""))
        assertNull(SessionSerializer.decode("""{"uid":123456,"cid":"syntheticCid_123","username":"","savedAt":1}"""))
        assertNull(SessionSerializer.decode("""{"uid":123456,"cid":"syntheticCid_123","username":"synthetic_user"}"""))
    }

    @Test
    fun roundTripKeepsIdentity() {
        val decoded = SessionSerializer.decode(SessionSerializer.encode(syntheticSession))
        assertEquals(syntheticSession, decoded)
        assertEquals(123456L, decoded?.identity()?.uid)
        assertEquals("synthetic_user", decoded?.identity()?.username)
        assertTrue(decoded != null)
    }
}
