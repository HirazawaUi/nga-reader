package com.ngareader.ui.login

import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ngareader.core.model.NgaError
import com.ngareader.core.model.NgaResult
import com.ngareader.data.auth.AuthRepository
import com.ngareader.data.auth.CaptchaLoginSource
import com.ngareader.data.auth.LoginCaptcha
import com.ngareader.data.auth.NgaCookieParser
import com.ngareader.data.auth.isCaptchaRequired
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Login entry with two tabs:
 *  - native phone/password login with a graphical captcha;
 *  - the official NGA WebView login page plus an explicit cookie-import button.
 *
 * The WebView never imports cookies on page load. Only the visible confirmation
 * button reads NGA cookies and asks the repository to validate them.
 */
@Composable
fun LoginRoute(
    authRepository: AuthRepository,
    onLoggedIn: () -> Unit,
    onBrowseAsGuest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val captchaSource = remember(authRepository) {
        authRepository as? CaptchaLoginSource
    }
    var webView by remember { mutableStateOf<WebView?>(null) }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var captchaText by remember { mutableStateOf("") }
    var captcha by remember { mutableStateOf<LoginCaptcha?>(null) }
    var captchaAttempt by remember { mutableIntStateOf(0) }
    var captchaLoading by remember { mutableStateOf(false) }
    var captchaError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var webLoading by remember { mutableStateOf(false) }
    var webError by remember { mutableStateOf<String?>(null) }

    fun refreshCaptcha() {
        if (loading || captchaLoading || captchaSource == null) return
        captcha = null
        captchaText = ""
        captchaAttempt++
    }

    fun submitNativeLogin() {
        if (loading || captchaLoading) return
        val currentCaptcha = captcha
        val captchaValue = currentCaptcha?.let { captchaText.trim() }
        if (currentCaptcha != null && captchaValue.isNullOrEmpty()) {
            error = "请输入 6 位图形验证码"
            return
        }
        if (currentCaptcha != null && captchaValue?.length != 6) {
            error = "图形验证码应为 6 位"
            return
        }
        if (phone.isBlank() || password.isBlank()) {
            error = "请输入手机号和密码"
            return
        }

        error = null
        loading = true
        scope.launch {
            val result = authRepository.login(
                phone = phone.trim(),
                password = password,
                captcha = captchaValue,
                captchaId = currentCaptcha?.id,
            )
            loading = false
            when (result) {
                is NgaResult.Success -> {
                    password = ""
                    onLoggedIn()
                }
                is NgaResult.Failure -> {
                    error = authErrorMessage(result.error)
                    if (result.error.isCaptchaRequired()) {
                        captchaText = ""
                        refreshCaptcha()
                    }
                }
            }
        }
    }

    fun confirmWebLogin() {
        if (webLoading) return
        webError = null
        val currentUrl = webView?.url?.takeIf(::isAllowedWebPage)
        if (currentUrl == null) {
            webError = "请先在网页中完成登录"
            return
        }
        webLoading = true
        scope.launch {
            val session = withContext(Dispatchers.IO) {
                val cookies = CookieManager.getInstance()
                sequenceOf(currentUrl, "https://bbs.nga.cn/", "https://ngabbs.com/")
                    .distinct()
                    .mapNotNull { cookies.getCookie(it) }
                    .mapNotNull(NgaCookieParser::parseSessionCookies)
                    .firstOrNull()
            }
            if (session == null) {
                webLoading = false
                webError = "未读取到有效的 NGA 登录信息，请先在网页中完成登录"
                return@launch
            }
            when (val result = authRepository.loginWithCookieHeader(session.header())) {
                is NgaResult.Success -> {
                    webLoading = false
                    onLoggedIn()
                }
                is NgaResult.Failure -> {
                    webLoading = false
                    webError = authErrorMessage(result.error)
                }
            }
        }
    }

    LaunchedEffect(tab, captchaSource, captchaAttempt) {
        if (tab != 0 || captcha != null) return@LaunchedEffect
        val source = captchaSource ?: return@LaunchedEffect
        captchaLoading = true
        captchaError = null
        try {
            when (val result = source.fetchCaptcha()) {
                is NgaResult.Success -> captcha = result.value
                is NgaResult.Failure -> captchaError = authErrorMessage(result.error)
            }
        } finally {
            captchaLoading = false
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        val compact = maxHeight < 500.dp
        Column(Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Column(
                    Modifier.padding(horizontal = 20.dp, vertical = if (compact) 4.dp else 16.dp),
                ) {
                    Text(
                        text = "登录 NGA",
                        style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge,
                        modifier = Modifier.semantics { heading() },
                    )
                    if (!compact) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "使用 NGA 账号登录，应用仅保存会话信息。",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    FilledTonalButton(onClick = onBrowseAsGuest, enabled = !loading && !webLoading) {
                        Text("以游客身份浏览")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf("账号密码", "网页登录").forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = tab == index,
                        onClick = { tab = index },
                        enabled = !loading && !webLoading,
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                        label = { Text(label, textAlign = TextAlign.Center) },
                    )
                }
            }
            Spacer(Modifier.height(if (compact) 4.dp else 16.dp))

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (tab == 0) {
                    NativeLoginPanel(
                        phone = phone,
                        onPhoneChange = { phone = it },
                        password = password,
                        onPasswordChange = { password = it },
                        captcha = captcha,
                        captchaText = captchaText,
                        onCaptchaTextChange = { captchaText = it.take(6) },
                        captchaLoading = captchaLoading,
                        captchaError = captchaError,
                        loading = loading,
                        error = error,
                        onRefreshCaptcha = ::refreshCaptcha,
                        onLogin = ::submitNativeLogin,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    WebLoginPanel(
                        loginUrl = authRepository.webLoginUrl(),
                        onWebViewChanged = { webView = it },
                        onBlocked = { webError = it },
                        loading = webLoading,
                        error = webError,
                        onConfirm = ::confirmWebLogin,
                        onReload = {
                            webError = null
                            webView?.let { view ->
                                val loginUrl = authRepository.webLoginUrl()
                                if (view.url?.let(::isAllowedWebPage) == true) {
                                    view.reload()
                                } else if (isAllowedWebPage(loginUrl)) {
                                    view.loadUrl(loginUrl)
                                } else {
                                    webError = WEB_PAGE_BLOCKED
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

private fun authErrorMessage(error: NgaError): String {
    return when (error) {
        is NgaError.Timeout -> "网络超时，请稍后重试"
        is NgaError.Network -> "网络连接失败，请检查网络后重试"
        is NgaError.Unauthorized -> error.message
        is NgaError.Parse -> "服务器返回内容无法解析，请重试"
        is NgaError.Server -> {
            if (error.isCaptchaRequired()) {
                "需要图形验证码，请刷新后重试"
            } else {
                error.message
            }
        }
        else -> error.message
    }
}
