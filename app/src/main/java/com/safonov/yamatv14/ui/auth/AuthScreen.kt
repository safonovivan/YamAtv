package com.safonov.yamatv14.ui.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.safonov.yamatv14.ui.theme.Yam

private const val AUTH_URL =
    "https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d"

private val TRUSTED_HOSTS = listOf("yandex.ru", "yandex.com", "yandex.by", "yandex.kz", "ya.ru")

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AuthScreen(
    storageError: String?,
    notice: String?,
    onToken: (String) -> Boolean,
    onAuthorized: () -> Unit,
    /** Если задан — Back возвращает в приложение (добавление аккаунта из «Настроек»). */
    onCancel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var webView by remember { mutableStateOf<WebView?>(null) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val currentOnToken by rememberUpdatedState(onToken)
    val currentOnAuthorized by rememberUpdatedState(onAuthorized)

    BackHandler(enabled = true) {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else if (onCancel != null) {
            onCancel()
        } else {
            activity?.finish()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Yam.Background)
            .padding(horizontal = 64.dp, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Вход в Яндекс Музыку",
            color = Yam.TextPrimary,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Войдите аккаунтом с активной подпиской Яндекс Плюс. Пультом управляйте страницей входа (OK — нажать), текст вводите экранной клавиатурой или USB-клавиатурой.",
            color = Yam.TextSecondary,
            fontSize = 16.sp
        )
        if (notice != null) {
            Text(
                text = notice,
                color = Yam.Accent,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        val error = storageError ?: saveError
        if (error != null) {
            Text(
                text = error,
                color = Yam.Love,
                fontSize = 14.sp
            )
        }
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp)),
            factory = { viewContext ->
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                var tokenHandled = false

                fun handleUrl(url: String?): Boolean {
                    if (tokenHandled || url.isNullOrBlank()) return false
                    val token = extractAccessToken(url) ?: return false
                    tokenHandled = true
                    if (currentOnToken(token)) {
                        currentOnAuthorized()
                    } else {
                        tokenHandled = false
                        saveError = "Не удалось сохранить вход: защищённое хранилище недоступно."
                    }
                    return true
                }

                WebView(viewContext).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    isFocusable = true
                    isFocusableInTouchMode = true
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.builtInZoomControls = false
                    settings.displayZoomControls = false
                    settings.mediaPlaybackRequiresUserGesture = false
                    setBackgroundColor(0xFF0B0D12.toInt())
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            handleUrl(url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.requestFocus()
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            handleUrl(url)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val uri = request?.url ?: return true
                            if (handleUrl(uri.toString())) return true
                            return uri.scheme != "https"
                        }
                    }
                    loadUrl(AUTH_URL)
                    post { requestFocus() }
                    webView = this
                }
            },
            onRelease = { view ->
                view.stopLoading()
                view.destroy()
                if (webView === view) webView = null
            }
        )
    }
}

internal fun extractAccessToken(url: String): String? {
    if (!isTrustedYandexUrl(url)) return null
    val fragment = url.substringAfter('#', "")
    if (fragment.isEmpty()) return null
    return fragment.split('&')
        .firstOrNull { it.startsWith("access_token=") }
        ?.substringAfter('=')
        ?.takeIf { it.isNotBlank() }
}

internal fun isTrustedYandexUrl(url: String): Boolean {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    if (uri.scheme?.lowercase() != "https") return false
    val host = uri.host?.lowercase() ?: return false
    return TRUSTED_HOSTS.any { host == it || host.endsWith(".$it") }
}
