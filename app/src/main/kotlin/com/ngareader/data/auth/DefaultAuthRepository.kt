package com.ngareader.data.auth

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.core.model.UserIdentity
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.security.SecureRandom
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Production auth repository.
 *
 * Responsibilities:
 *  - native phone/password login with an in-memory captcha handshake;
 *  - WebView cookie import for the official login page;
 *  - protected restore/validation with a strict expired-vs-transient split;
 *  - best-effort server logout plus local/WebView/cache cleanup.
 *
 * Passwords and captchas stay in memory. Session cookies are stored encrypted.
 */
class DefaultAuthRepository private constructor(
    private val http: NgaAuthHttp,
    private val store: EncryptedSessionStore,
    private val clock: () -> Long,
    private val clearReaderData: suspend () -> Unit,
) : AuthRepository, SessionProvider, CaptchaLoginSource {
    constructor(context: Context, clearReaderData: suspend () -> Unit = {}) : this(
        http = NgaAuthHttp(),
        store = EncryptedSessionStore(context.applicationContext),
        clock = System::currentTimeMillis,
        clearReaderData = clearReaderData,
    )

    private val _state = MutableStateFlow<AuthState>(AuthState.Restoring)
    override val state: StateFlow<AuthState> = _state.asStateFlow()

    private val mutex = Mutex()
    private val random = SecureRandom()

    @Volatile
    private var activeSession: StoredSession? = null

    private var captchaChallenge: CaptchaChallenge? = null

    private class CaptchaChallenge(val id: String, val cookies: Map<String, String>)
    private class CaptchaAnswer(val challenge: CaptchaChallenge, val code: String)

    override fun cookieHeader(): String? {
        val session = activeSession ?: return null
        return NgaCookieParser.formatSessionCookie(session.uid, session.cid)
    }

    override fun uid(): Long? = activeSession?.uid

    override suspend fun restore() {
        mutex.withLock {
            val saved = withContext(Dispatchers.IO) { store.load() }
            if (saved == null) {
                activeSession = null
                _state.value = AuthState.LoggedOut
                return
            }

            activeSession = saved
            _state.value = AuthState.Restoring

            when (val validation = checkIdentity(saved.uid, saved.cid)) {
                is SessionValidation.Valid -> {
                    persistValidated(validation.identity, saved.cid, saved)
                }
                is SessionValidation.Invalid -> {
                    expireSession(validation.message)
                }
                is SessionValidation.Transient -> {
                    // Keep the saved session; a transient failure must not force login.
                    _state.value = AuthState.Error(
                        message = validation.message,
                        hasSession = true,
                    )
                }
            }
        }
    }

    override suspend fun login(
        phone: String,
        password: String,
        captcha: String?,
        captchaId: String?,
    ): NgaResult<UserIdentity> = mutex.withLock {
        val normalizedPhone = phone.trim()
        val normalizedPassword = password.trim()
        if (normalizedPhone.isEmpty() || normalizedPassword.isEmpty()) {
            return@withLock NgaResult.Failure(
                NgaError.Server(
                    NgaAuthErrorCodes.INVALID_INPUT,
                    "请输入手机号和密码",
                ),
            )
        }

        val answer = when (val result = resolveCaptchaAnswer(captcha, captchaId)) {
            is NgaResult.Success -> result.value
            is NgaResult.Failure -> return@withLock result
        }
        val encryptedPassword = try {
            withContext(Dispatchers.Default) { NgaRsa.encrypt(normalizedPassword) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withLock NgaResult.Failure(
                NgaError.Unknown("密码加密失败", e),
            )
        }

        when (val response = requestPhoneLogin(normalizedPhone, encryptedPassword, answer)) {
            is NgaResult.Success -> finishPhoneLogin(response.value)
            is NgaResult.Failure -> response
        }
    }

    private fun resolveCaptchaAnswer(code: String?, id: String?): NgaResult<CaptchaAnswer?> {
        if (code.isNullOrBlank() && id.isNullOrBlank()) return NgaResult.Success(null)
        if (code.isNullOrBlank() || id.isNullOrBlank()) {
            return NgaResult.Failure(NgaError.Server(NgaAuthErrorCodes.INVALID_INPUT, "请输入图形验证码"))
        }
        val challenge = captchaChallenge
        if (challenge == null || challenge.id != id || challenge.cookies.isEmpty()) {
            return NgaResult.Failure(
                NgaError.Server(NgaAuthErrorCodes.CAPTCHA_REQUIRED, "图形验证码已失效，请刷新后重试"),
            )
        }
        return NgaResult.Success(CaptchaAnswer(challenge, code))
    }

    private suspend fun requestPhoneLogin(
        phone: String,
        encryptedPassword: String,
        answer: CaptchaAnswer?,
    ): NgaResult<NgaAuthHttp.ResponseData> {
        val fields = buildList {
            add("__lib" to "login")
            add("__act" to "login")
            add("__output" to "11")
            add("app_id" to "5004")
            add("name" to phone)
            add("type" to "phone")
            add("password" to encryptedPassword)
            add("__ngaClientChecksum" to "")
            add("__inchst" to "UTF-8")
            if (answer != null) {
                add("rid" to answer.challenge.id)
                add("captcha" to answer.code)
                add("prid" to newPageId())
            }
        }
        val response = try {
            http.postMultipart(
                url = LOGIN_URL.toHttpUrl(),
                fields = fields,
                cookieHeader = answer?.challenge?.cookies?.cookieHeaderOrNull(),
                extraHeaders = mapOf(
                    "Origin" to "https://bbs.nga.cn",
                    "Referer" to WEB_LOGIN_URL,
                    "X-Requested-With" to "XMLHttpRequest",
                ),
            )
        } catch (e: Exception) {
            return NgaResult.Failure(mapNetworkFailure(e, "登录请求失败"))
        }

        return when (val code = response.code) {
            in 200..299 -> NgaResult.Success(response)
            401, 403 -> NgaResult.Failure(NgaError.Unauthorized("登录被服务器拒绝 (HTTP $code)"))
            else -> NgaResult.Failure(NgaError.Server(code, "登录失败 (HTTP $code)"))
        }
    }

    private suspend fun finishPhoneLogin(response: NgaAuthHttp.ResponseData): NgaResult<UserIdentity> {
        val parsed = NgaAuthParser.parseLogin(response.body, response.setCookieHeaders)
        clearCaptchaState()
        return when (parsed) {
            is LoginParseResult.Success -> validateAndSaveLogin(parsed.uid, parsed.cid)
            is LoginParseResult.Rejected -> {
                val code = when (parsed.kind) {
                    LoginRejection.CAPTCHA -> NgaAuthErrorCodes.CAPTCHA_REQUIRED
                    LoginRejection.INVALID_CREDENTIALS -> NgaAuthErrorCodes.INVALID_CREDENTIALS
                    LoginRejection.SERVER -> NgaAuthErrorCodes.SERVER_REJECTED
                }
                NgaResult.Failure(NgaError.Server(code, parsed.message))
            }
            is LoginParseResult.Malformed -> NgaResult.Failure(NgaError.Parse(parsed.message))
        }
    }

    override suspend fun loginWithCookieHeader(
        cookieHeader: String,
    ): NgaResult<UserIdentity> = mutex.withLock {
        val cookies = NgaCookieParser.parseSessionCookies(cookieHeader)
            ?: return@withLock NgaResult.Failure(
                NgaError.Parse("未找到有效的 NGA 登录 Cookie"),
            )

        validateAndSaveLogin(cookies.uid, cookies.cid)
    }

    private suspend fun validateAndSaveLogin(uid: Long, cid: String): NgaResult<UserIdentity> =
        when (val validation = checkIdentity(uid, cid)) {
            is SessionValidation.Valid -> persistValidated(validation.identity, cid)
            is SessionValidation.Invalid -> NgaResult.Failure(NgaError.Unauthorized(validation.message))
            is SessionValidation.Transient -> NgaResult.Failure(validation.error)
        }

    override suspend fun refreshIdentity(): NgaResult<UserIdentity> = mutex.withLock {
        val session = activeSession
            ?: withContext(Dispatchers.IO) { store.load() }?.also { activeSession = it }
        if (session == null) {
            _state.value = AuthState.LoggedOut
            return@withLock NgaResult.Failure(
                NgaError.Unauthorized("尚未登录"),
            )
        }

        when (val validation = checkIdentity(session.uid, session.cid)) {
            is SessionValidation.Valid -> {
                persistValidated(validation.identity, session.cid, session)
            }
            is SessionValidation.Invalid -> {
                expireSession(validation.message)
                NgaResult.Failure(NgaError.Unauthorized(validation.message))
            }
            is SessionValidation.Transient -> {
                _state.value = AuthState.Error(
                    message = validation.message,
                    hasSession = true,
                )
                NgaResult.Failure(validation.error)
            }
        }
    }

    override suspend fun logout() {
        mutex.withLock {
            val session = activeSession
            _state.value = AuthState.Restoring
            withContext(NonCancellable) {
                clearLocalSession()
                clearCaptchaState()
                clearWebViewData()
                try {
                    clearReaderData()
                } finally {
                    _state.value = AuthState.LoggedOut
                }
            }
            withTimeoutOrNull(5_000) { bestEffortServerLogout(session) }
        }
    }

    override fun webLoginUrl(): String = WEB_LOGIN_URL

    override fun captchaUrl(captchaId: String): String {
        return CAPTCHA_URL.toHttpUrl().newBuilder()
            .addQueryParameter("id", captchaId)
            .addQueryParameter("from", "login")
            .build()
            .toString()
    }

    override suspend fun fetchCaptcha(): NgaResult<LoginCaptcha> = mutex.withLock {
        val newId = newCaptchaId()
        val handshakeCookies = linkedMapOf<String, String>()

        // NGA's captcha endpoint expects a guest session. Load the login page first
        // so ngaPassportUid/Oid are available, then fetch the image with the same
        // in-memory handshake. The real server does not always set reg_vcode; do not
        // reject a valid image merely because that cookie is absent.
        try {
            val loginPage = http.get(
                url = WEB_LOGIN_URL.toHttpUrl(),
                cookieHeader = null,
            )
            if (loginPage.code !in 200..299) {
                return@withLock NgaResult.Failure(
                    NgaError.Server(loginPage.code, "登录页加载失败 (HTTP ${loginPage.code})"),
                )
            }
            collectHandshakeCookies(loginPage, handshakeCookies)

            val response = http.get(
                url = captchaUrl(newId).toHttpUrl(),
                cookieHeader = handshakeCookies.cookieHeaderOrNull(),
                extraHeaders = mapOf(
                    "Referer" to WEB_LOGIN_URL,
                    "Accept" to "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
                ),
            )

            if (response.code !in 200..299) {
                return@withLock NgaResult.Failure(
                    NgaError.Server(response.code, "验证码加载失败 (HTTP ${response.code})"),
                )
            }
            if (!looksLikeImage(response.body)) {
                return@withLock NgaResult.Failure(
                    NgaError.Parse("验证码响应不是有效图片"),
                )
            }
            collectHandshakeCookies(response, handshakeCookies)

            // Keep every NGA handshake cookie (guest uid/oid and, when present,
            // reg_vcode) for the login POST. These values stay in memory only.
            captchaChallenge = CaptchaChallenge(newId, handshakeCookies)
            NgaResult.Success(LoginCaptcha(id = newId, imageBytes = response.body))
        } catch (e: Exception) {
            NgaResult.Failure(mapNetworkFailure(e, "验证码加载失败"))
        }
    }

    private fun collectHandshakeCookies(
        response: NgaAuthHttp.ResponseData,
        target: MutableMap<String, String>,
    ) {
        for (setCookieHeader in response.setCookieHeaders) {
            val cookie = NgaCookieParser.parseSetCookie(setCookieHeader) ?: continue
            target[cookie.name] = cookie.value
        }
    }

    private fun Map<String, String>.cookieHeaderOrNull(): String? =
        entries.joinToString("; ") { (name, value) -> "$name=$value" }
            .takeIf { it.isNotBlank() }

    private suspend fun checkIdentity(
        expectedUid: Long,
        cid: String,
    ): SessionValidation {
        val url = IDENTITY_URL.toHttpUrl().newBuilder()
            .addQueryParameter("__lib", "ucp")
            .addQueryParameter("__act", "get")
            .addQueryParameter("uid", expectedUid.toString())
            .addQueryParameter("__output", "11")
            .build()

        val cookie = NgaCookieParser.formatSessionCookie(expectedUid, cid)
        val response = try {
            http.get(url, cookieHeader = cookie)
        } catch (e: Exception) {
            val error = mapNetworkFailure(e, "身份验证失败")
            return SessionValidation.Transient(error.message, error)
        }

        return when (response.code) {
            401, 403 -> SessionValidation.Invalid("登录状态已失效，请重新登录")
            in 200..299 -> {
                when (val parsed = NgaAuthParser.parseIdentity(response.body)) {
                    is IdentityParseResult.Success -> {
                        if (parsed.identity.uid == expectedUid) {
                            SessionValidation.Valid(parsed.identity)
                        } else {
                            SessionValidation.Invalid("登录身份与本地会话不一致")
                        }
                    }
                    is IdentityParseResult.InvalidSession ->
                        SessionValidation.Invalid(parsed.message)
                    is IdentityParseResult.Malformed -> {
                        SessionValidation.Transient(
                            parsed.message,
                            NgaError.Parse(parsed.message),
                        )
                    }
                }
            }
            else -> {
                val message = "身份验证失败 (HTTP ${response.code})"
                SessionValidation.Transient(
                    message,
                    NgaError.Server(response.code, message),
                )
            }
        }
    }

    private suspend fun persistValidated(
        identity: UserIdentity,
        cid: String,
        previous: StoredSession? = null,
    ): NgaResult<UserIdentity> = withContext(Dispatchers.IO) {
        val savedAt = previous?.savedAt ?: clock()
        val session = StoredSession(
            uid = identity.uid,
            cid = cid,
            username = identity.username,
            savedAt = savedAt,
        )
        try {
            if (session != previous) store.save(session)
            activeSession = session
            _state.value = AuthState.LoggedIn(identity)
            NgaResult.Success(identity)
        } catch (e: Exception) {
            val message = "无法保存登录状态"
            if (previous != null) {
                _state.value = AuthState.Error(message = message, hasSession = true)
            }
            NgaResult.Failure(NgaError.Unknown(message, e))
        }
    }

    private suspend fun expireSession(message: String) = withContext(NonCancellable) {
        clearLocalSession()
        _state.value = AuthState.Expired(message)
    }

    private suspend fun clearLocalSession() = withContext(Dispatchers.IO) {
        activeSession = null
        try {
            store.clear()
        } catch (_: Exception) {
            // Best effort; the in-memory session is already gone.
        }
    }

    private fun clearCaptchaState() {
        captchaChallenge = null
    }

    private suspend fun bestEffortServerLogout(session: StoredSession?) {
        if (session == null) return
        try {
            http.postForm(
                LOGOUT_URL.toHttpUrl(),
                fields = listOf(
                    "__lib" to "login",
                    "__act" to "logout",
                    "__output" to "11",
                ),
                cookieHeader = NgaCookieParser.formatSessionCookie(session.uid, session.cid),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // Local logout has already completed.
        }
    }

    private suspend fun clearWebViewData() {
        try {
            val cookieManager = withContext(Dispatchers.Main.immediate) {
                WebStorage.getInstance().deleteAllData()
                val cookies = CookieManager.getInstance()
                suspendCancellableCoroutine<Unit> { continuation ->
                    cookies.removeAllCookies { continuation.resume(Unit) }
                }
                cookies
            }
            withContext(Dispatchers.IO) { cookieManager.flush() }
        } catch (_: Exception) {
            // WebView may be unavailable. The native session is already cleared.
        }
    }

    private fun mapNetworkFailure(error: Exception, prefix: String): NgaError {
        return when (error) {
            is CancellationException -> throw error
            is SocketTimeoutException,
            is InterruptedIOException,
            -> NgaError.Timeout("$prefix：网络超时", error)
            is NgaAuthPolicyException -> NgaError.Network(
                error.message ?: "拒绝非 NGA 请求",
                error,
            )
            is IOException -> NgaError.Network("$prefix：网络连接失败", error)
            else -> NgaError.Unknown("$prefix：未知错误", error)
        }
    }

    private fun newCaptchaId(): String = "login" + (10_000_000 + random.nextInt(90_000_000))

    private fun newPageId(): String = "P" + (10_000_000 + random.nextInt(90_000_000))

    private fun looksLikeImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val png = bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        val gif = bytes[0] == 0x47.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x38.toByte()
        val webp = bytes[0] == 0x52.toByte() &&
            bytes[1] == 0x49.toByte() &&
            bytes[2] == 0x46.toByte() &&
            bytes[3] == 0x46.toByte() &&
            bytes[8] == 0x57.toByte() &&
            bytes[9] == 0x45.toByte() &&
            bytes[10] == 0x42.toByte() &&
            bytes[11] == 0x50.toByte()
        return jpeg || png || gif || webp
    }

    private companion object {
        const val LOGIN_URL = "https://bbs.nga.cn/nuke.php"
        const val LOGOUT_URL = "https://bbs.nga.cn/nuke.php"
        const val IDENTITY_URL = "https://bbs.nga.cn/nuke.php"
        const val CAPTCHA_URL = "https://bbs.nga.cn/login_check_code.php"
        const val WEB_LOGIN_URL =
            "https://bbs.nga.cn/nuke.php?__lib=login&__act=account&login"
    }
}
