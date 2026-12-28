package com.hoyogacha.app.ui.components

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun HoyolabLoginWebViewDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onCookiesCaptured: (String) -> Unit
) {
    if (!show) return

    var hasDispatched by remember { mutableStateOf(false) }

    fun collectHoyolabCookies(): String {
        val cm = CookieManager.getInstance()
        cm.flush()
        val parts = listOf(
            cm.getCookie("https://www.hoyolab.com").orEmpty(),
            cm.getCookie("https://account.hoyoverse.com").orEmpty(),
            cm.getCookie("https://api-account-os.hoyoverse.com").orEmpty(),
            cm.getCookie("https://api-account-os.hoyolab.com").orEmpty()
        ).filter { it.isNotBlank() }
        return parts.joinToString("; ")
    }

    fun hasValidAuthCookie(raw: String): Boolean {
        val hasId = raw.contains("account_id_v2=") || raw.contains("ltuid_v2=") || raw.contains("ltuid=")
        val hasToken = raw.contains("cookie_token_v2=") || raw.contains("ltoken_v2=")
        return hasId && hasToken
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "HoYoLAB（国际服）官方登录",
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "登录后自动捕获本地凭证，或点击右侧「完成」读取",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        text = "取消",
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors()
                    )
                    TextButton(
                        text = "完成",
                        onClick = {
                            val raw = collectHoyolabCookies()
                            if (!hasDispatched) {
                                hasDispatched = true
                                onCookiesCaptured(raw)
                            }
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                }
            }
            HorizontalDivider()

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                factory = { context ->
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    val hoyolabOrigins = listOf(
                        "https://www.hoyolab.com",
                        "https://account.hoyoverse.com",
                        "https://api-account-os.hoyoverse.com",
                        "https://api-account-os.hoyolab.com"
                    )
                    val authCookieNames = listOf(
                        "account_id_v2", "ltuid_v2", "ltuid",
                        "account_mid_v2", "ltmid_v2",
                        "cookie_token_v2", "cookie_token",
                        "ltoken_v2", "ltoken",
                        "stoken", "stoken_v2"
                    )
                    for (origin in hoyolabOrigins) {
                        for (name in authCookieNames) {
                            cookieManager.setCookie(origin, "$name=; Max-Age=0; Path=/; Secure")
                        }
                    }
                    cookieManager.flush()

                    WebView(context).apply {
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                return scheme != "https"
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                if (!hasDispatched) {
                                    val raw = collectHoyolabCookies()
                                    if (hasValidAuthCookie(raw)) {
                                        hasDispatched = true
                                        onCookiesCaptured(raw)
                                    }
                                }
                            }
                        }
                        loadUrl("https://www.hoyolab.com/home")
                    }
                },
                onRelease = { webView ->
                    try {
                        webView.stopLoading()
                        webView.loadUrl("about:blank")
                        webView.webChromeClient = null
                        webView.webViewClient = WebViewClient()
                        webView.removeAllViews()
                        webView.destroy()
                    } catch (_: Exception) {
                    }
                }
            )
        }
    }
}
