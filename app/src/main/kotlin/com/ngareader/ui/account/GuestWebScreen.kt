package com.ngareader.ui.account

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.ngareader.data.auth.NgaHostPolicy
import com.ngareader.ui.common.ReaderEmpty
import com.ngareader.ui.common.ReaderError
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val GUEST_PROFILE = "nga_reader_guest"

@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun GuestWebScreen(url: String, onBack: () -> Unit, onLogin: () -> Unit, modifier: Modifier = Modifier) {
    val separateProfile = remember {
        runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) }.getOrDefault(false)
    }
    val browser = LocalUriHandler.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun back() {
        val view = webView
        if (view?.canGoBack() == true) view.goBack() else onBack()
    }
    BackHandler { back() }
    Column(modifier.fillMaxSize()) {
        AccountToolbar("游客网页浏览", ::back) {
            TextButton(onClick = onLogin) { Text("登录 NGA") }
        }
        Box(Modifier.weight(1f)) {
            if (!separateProfile) {
                ReaderEmpty(
                    message = error ?: "此设备可通过浏览器使用 NGA 游客模式",
                    actionLabel = "打开 NGA 网页",
                    onAction = {
                        if (allowedGuestPage(url)) try {
                            browser.openUri(url)
                        } catch (_: ActivityNotFoundException) {
                            error = "无法打开浏览器"
                        } catch (_: IllegalArgumentException) {
                            error = "无法打开浏览器"
                        }
                    },
                )
            } else {
                val setupError = error
                if (setupError != null) {
                    ReaderError(setupError, onRetry = { error = null })
                } else {
                    AndroidView(
                        factory = { context ->
                            WebView(context).apply {
                                if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                                    WebViewCompat.setProfile(this, GUEST_PROFILE)
                                    WebViewCompat.getProfile(this).cookieManager.setAcceptThirdPartyCookies(this, false)
                                } else {
                                    error = "暂时无法启动访客浏览"
                                    return@apply
                                }
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                        request.isForMainFrame && !allowedGuestPage(request.url.toString())

                                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                        if (request.isForMainFrame && !allowedGuestPage(request.url.toString())) {
                                            WebResourceResponse("text/plain", "UTF-8", null)
                                        } else null

                                    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                        if (url == "about:blank" || url != null && allowedGuestPage(url)) return
                                        view.stopLoading()
                                        error = "此链接需要使用 NGA 登录入口"
                                    }
                                }
                                webView = this
                                if (allowedGuestPage(url)) loadUrl(url)
                            }
                        },
                        onRelease = {
                            webView = null
                            it.stopLoading()
                            it.destroy()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

internal fun allowedGuestPage(value: String): Boolean {
    val address = value.toHttpUrlOrNull() ?: return false
    return NgaHostPolicy.isAllowedHttpsUrl(address) &&
        address.encodedPath in setOf("/", "/thread.php", "/read.php", "/forum.php")
}
