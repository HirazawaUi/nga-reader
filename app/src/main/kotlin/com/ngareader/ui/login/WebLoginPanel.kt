package com.ngareader.ui.login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Composable
internal fun WebLoginPanel(
    loginUrl: String,
    onWebViewChanged: (WebView?) -> Unit,
    onBlocked: (String) -> Unit,
    loading: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        configureWebView(this, onBlocked)
                        onWebViewChanged(this)
                        if (isAllowedWebPage(loginUrl)) {
                            loadUrl(loginUrl)
                        } else {
                            onBlocked(WEB_PAGE_BLOCKED)
                        }
                    }
                },
                onRelease = {
                    onWebViewChanged(null)
                    it.stopLoading()
                    it.destroy()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        Text(
            text = "在网页中完成 NGA 登录后，回到这里点击确认。不会自动导入 Cookie。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onConfirm,
                enabled = !loading,
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("确认中…")
                } else {
                    Text("网页登录完成后点此确认")
                }
            }
            TextButton(
                onClick = onReload,
                enabled = !loading,
            ) {
                Text("重新加载")
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebView(
    webView: WebView,
    onBlocked: (String) -> Unit,
) {
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        cacheMode = WebSettings.LOAD_NO_CACHE
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        mediaPlaybackRequiresUserGesture = true
    }

    CookieManager.getInstance().apply {
        setAcceptCookie(true)
        setAcceptThirdPartyCookies(webView, false)
    }

    webView.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            request ?: return true
            if (request.isForMainFrame && !isAllowedWebPage(request.url.toString())) {
                onBlocked(WEB_PAGE_BLOCKED)
                return true
            }
            return false
        }

        override fun shouldInterceptRequest(
            view: WebView,
            request: WebResourceRequest,
        ): WebResourceResponse? {
            if (request.isForMainFrame && !isAllowedWebPage(request.url.toString())) {
                view.post { onBlocked(WEB_PAGE_BLOCKED) }
                return WebResourceResponse("text/plain", "UTF-8", ByteArray(0).inputStream())
            }
            return null
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            if (url != "about:blank" && !isAllowedWebPage(url)) {
                view.stopLoading()
                view.loadUrl("about:blank")
                onBlocked(WEB_PAGE_BLOCKED)
            }
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?,
        ) {
            if (request?.isForMainFrame == true) {
                onBlocked("网页加载失败，请检查网络后重试")
            }
        }
    }
}

internal const val WEB_PAGE_BLOCKED = "仅允许访问 NGA 官方 HTTPS 登录页面"
private val WEB_LOGIN_HOSTS = setOf("bbs.nga.cn", "ngabbs.com", "nga.cn", "www.nga.cn", "nga.178.com")

internal fun isAllowedWebPage(value: String): Boolean {
    val url = value.toHttpUrlOrNull() ?: return false
    return url.isHttps && url.port == 443 && url.host in WEB_LOGIN_HOSTS &&
        url.username.isEmpty() && url.password.isEmpty()
}
