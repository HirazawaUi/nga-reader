package com.ngareader.data.auth

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protected session storage.
 *
 * The session payload is encrypted with an AES-256/GCM key held by Android
 * Keystore and stored in a private SharedPreferences file. Only the encrypted
 * [StoredSession] record is written; passwords and captchas never reach this
 * class. Session data is excluded from backup and transfer.
 */
class EncryptedSessionStore(context: Context) {
    private val appContext: Context = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    fun load(): StoredSession? = synchronized(lock) {
        return try {
            val packed = prefs.getString(KEY_PACKED_SESSION, null) ?: return null
            val parts = packed.split(':', limit = 3)
            if (parts.size != 3 || parts[0] != PACKED_VERSION) return null
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
            if (iv.isEmpty() || ciphertext.isEmpty()) return null

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                existingKey(openKeyStore()) ?: return null,
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
            val plaintext = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
            SessionSerializer.decode(plaintext)
        } catch (_: Exception) {
            // A missing/invalidated Keystore key or a corrupt payload means no
            // usable session. Never log the payload or the failure details.
            null
        }
    }

    @SuppressLint("UseKtx") // The KTX extension discards the commit result.
    fun save(session: StoredSession) {
        synchronized(lock) {
            val plaintext = SessionSerializer.encode(session).toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val ciphertext = cipher.doFinal(plaintext)
            val packed = buildString {
                append(PACKED_VERSION)
                append(':')
                append(Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                append(':')
                append(Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            }
            // commit() so a successful login is durable before LoggedIn is emitted.
            if (!prefs.edit().putString(KEY_PACKED_SESSION, packed).commit()) {
                throw IOException("Unable to persist login session")
            }
        }
    }

    @SuppressLint("UseKtx")
    fun clear() {
        synchronized(lock) {
            if (!prefs.edit().remove(KEY_PACKED_SESSION).commit()) {
                // A session left on disk cannot be restored after its key is deleted.
                openKeyStore().deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        existingKey(openKeyStore())?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    private fun openKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(keyStore: KeyStore): SecretKey? =
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "nga_reader_session_key"
        const val PREFS_NAME = "nga_reader_private_session"
        const val KEY_PACKED_SESSION = "packed_session"
        const val PACKED_VERSION = "v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
