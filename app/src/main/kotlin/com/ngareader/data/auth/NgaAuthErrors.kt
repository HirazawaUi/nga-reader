package com.ngareader.data.auth

import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult

/** Stable authentication error codes carried by [NgaError.Server]. */
object NgaAuthErrorCodes {
    /** NGA rejected the login because a graphical captcha is required/incorrect. */
    const val CAPTCHA_REQUIRED: Int = 20_001

    /** NGA explicitly rejected the supplied phone/password pair. */
    const val INVALID_CREDENTIALS: Int = 20_002

    /** Local validation failed before any credential was sent. */
    const val INVALID_INPUT: Int = 20_003

    /** The server rejected the login for a reason other than captcha/password. */
    const val SERVER_REJECTED: Int = 20_004
}

fun NgaError.isCaptchaRequired(): Boolean {
    return this is NgaError.Server && code == NgaAuthErrorCodes.CAPTCHA_REQUIRED
}

fun NgaError.isInvalidCredentials(): Boolean {
    return this is NgaError.Server && code == NgaAuthErrorCodes.INVALID_CREDENTIALS
}

fun NgaError.isInvalidInput(): Boolean {
    return this is NgaError.Server && code == NgaAuthErrorCodes.INVALID_INPUT
}

/** Captcha image bytes plus the id that the login POST must send as `rid`. */
data class LoginCaptcha(
    val id: String,
    val imageBytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LoginCaptcha) return false
        return id == other.id && imageBytes.contentEquals(other.imageBytes)
    }

    override fun hashCode(): Int = 31 * id.hashCode() + imageBytes.contentHashCode()
}

/**
 * Extra auth operations needed by the native login form but not by the reader.
 * `LoginRoute` uses this interface when the repository supports captchas.
 */
interface CaptchaLoginSource {
    suspend fun fetchCaptcha(): NgaResult<LoginCaptcha>
}
