package com.ngareader.data.auth

import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.UserIdentity
import kotlinx.coroutines.flow.StateFlow

/** The only auth state the UI should observe. */
sealed interface AuthState {
    /** A persisted session is being loaded and validated. */
    data object Restoring : AuthState

    data object LoggedOut : AuthState

    data class LoggedIn(val identity: UserIdentity) : AuthState

    /** The server explicitly rejected the session; the user must log in again. */
    data class Expired(val message: String) : AuthState

    /**
     * A recoverable local/network error. When [hasSession] is true the reader
     * must stay available and show a retryable error instead of forcing login.
     */
    data class Error(val message: String, val hasSession: Boolean = false) : AuthState
}

/**
 * Read-only session view used by the native NGA network layer.
 *
 * Implementations must return the NGA cookie header only for an approved NGA HTTPS
 * origin, and must never persist or log passwords.
 */
interface SessionProvider {
    /** `ngaPassportUid=...; ngaPassportCid=...`, or null when logged out. */
    fun cookieHeader(): String?

    fun uid(): Long?
}

/**
 * Auth boundary. A successful login is defined by a server response that names the
 * current account, not by HTTP 200 on a public page.
 */
interface AuthRepository {
    val state: StateFlow<AuthState>

    /** Restore the protected session and validate it against the server. */
    suspend fun restore()

    /**
     * Native phone/password login. [captcha] and [captchaId] are required only
     * when NGA asks for a graphical captcha.
     */
    suspend fun login(
        phone: String,
        password: String,
        captcha: String? = null,
        captchaId: String? = null,
    ): NgaResult<UserIdentity>

    /**
     * Import cookies captured by the in-app WebView login page. Only NGA cookies
     * are accepted; the implementation must validate identity before persisting.
     */
    suspend fun loginWithCookieHeader(cookieHeader: String): NgaResult<UserIdentity>

    /** Re-check the server-side identity without exposing the stored password. */
    suspend fun refreshIdentity(): NgaResult<UserIdentity>

    /** Clear protected session, WebView cookies and account-private caches. */
    suspend fun logout()

    /** URL for the official WebView login entry (HTTPS only). */
    fun webLoginUrl(): String

    /** Graphical captcha URL for the native login form. */
    fun captchaUrl(captchaId: String): String
}
