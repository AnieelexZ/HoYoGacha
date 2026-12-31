package com.hoyogacha.app.ui.components

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hoyogacha.app.model.GeetestChallengeRequest
import com.hoyogacha.app.model.GeetestProof
import com.hoyogacha.app.ui.theme.GachaColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val SAFE_GEETEST_TOKEN = Regex("^[A-Za-z0-9_-]{8,128}$")
private val ALLOWED_VERIFY_HOSTS = listOf("geetest.com", "mihoyo.com", "miyoushe.com")

/**
 * Interactive Geetest v3 verification dialog operated exclusively by the user.
 * Never performs automated solving or CAPTCHA bypass.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GeetestVerifyWebViewDialog(
    challenge: GeetestChallengeRequest?,
    onProofReady: (GeetestProof) -> Unit,
    onDismiss: () -> Unit
) {
    if (challenge == null) return

    val uriHandler = LocalUriHandler.current
    val haptics = rememberAppHaptics()
    val validTokens = remember(challenge.gt, challenge.challenge) {
        SAFE_GEETEST_TOKEN.matches(challenge.gt) && SAFE_GEETEST_TOKEN.matches(challenge.challenge)
    }
    var hasDispatched by remember(challenge.targetKey, challenge.challenge) { mutableStateOf(false) }
    var loadError by remember(challenge.targetKey, challenge.challenge) {
        mutableStateOf(if (validTokens) null else "安全验证参数格式异常，请取消后重试或打开官方网页。")
    }

    val htmlContent = remember(challenge.gt, challenge.challenge) {
        if (!validTokens) {
            ""
        } else {
            """
            <!DOCTYPE html>
            <html lang="zh-CN">
            <head>
              <meta charset="UTF-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no" />
              <style>
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: flex;
                  flex-direction: column;
                  align-items: center;
                  justify-content: center;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  background: #f6f7f9;
                  color: #222;
                  padding: 16px;
                  box-sizing: border-box;
                }
                .tip { font-size: 14px; color: #555; text-align: center; line-height: 1.5; }
              </style>
              <script src="https://static.geetest.com/static/js/gt.0.5.2.js"></script>
            </head>
            <body>
              <p class="tip" id="tip">正在加载官方安全验证组件，请稍候...</p>
              <script>
                (function () {
                  var tip = document.getElementById("tip");
                  if (!window.initGeetest) {
                    if (window.HoYoBridge) window.HoYoBridge.onError("验证组件加载失败，请检查网络或打开官方网页");
                    return;
                  }
                  window.initGeetest({
                    gt: "${challenge.gt}",
                    challenge: "${challenge.challenge}",
                    offline: false,
                    new_captcha: true,
                    product: "bind",
                    lang: "zh-cn",
                    api_server: "api.geetest.com",
                    https: true
                  }, function (captchaObj) {
                    captchaObj.onReady(function () {
                      tip.textContent = "请按提示手动完成安全验证";
                      captchaObj.verify();
                    });
                    captchaObj.onSuccess(function () {
                      var res = captchaObj.getValidate();
                      if (res && window.HoYoBridge) {
                        window.HoYoBridge.onSuccess(
                          String(res.geetest_challenge || "${challenge.challenge}"),
                          String(res.geetest_validate || ""),
                          String(res.geetest_seccode || "")
                        );
                      } else if (window.HoYoBridge) {
                        window.HoYoBridge.onError("未获取到有效验证凭证");
                      }
                    });
                    captchaObj.onClose(function () {
                      if (window.HoYoBridge) window.HoYoBridge.onClose();
                    });
                    captchaObj.onError(function () {
                      if (window.HoYoBridge) window.HoYoBridge.onError("验证组件发生错误，请稍后重试");
                    });
                  });
                })();
              </script>
            </body>
            </html>
            """.trimIndent()
        }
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
                        text = challenge.title,
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        text = challenge.subtitle,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val fallbackUrl = challenge.fallbackWebUrl
                    if (!fallbackUrl.isNullOrBlank()) {
                        TextButton(
                            text = "官方网页",
                            onClick = {
                                haptics.tap()
                                val opened = runCatching { uriHandler.openUri(fallbackUrl) }.isSuccess
                                if (opened) {
                                    onDismiss()
                                } else {
                                    loadError = "未找到可用的浏览器应用，请检查系统浏览器设置"
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                    TextButton(
                        text = "取消",
                        onClick = {
                            haptics.tap()
                            onDismiss()
                        },
                        colors = ButtonDefaults.textButtonColors()
                    )
                }
            }
            HorizontalDivider()

            val currentError = loadError
            if (currentError != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = currentError,
                        style = MiuixTheme.textStyles.body2,
                        color = GachaColors.UnluckyCoral
                    )
                    val fallbackUrl = challenge.fallbackWebUrl
                    if (!fallbackUrl.isNullOrBlank()) {
                        TextButton(
                            text = "打开官方网页",
                            onClick = {
                                haptics.tap()
                                val opened = runCatching { uriHandler.openUri(fallbackUrl) }.isSuccess
                                if (opened) {
                                    onDismiss()
                                } else {
                                    loadError = "未找到可用的浏览器应用，请检查系统浏览器设置"
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            } else {
                val mainHandler = remember { Handler(Looper.getMainLooper()) }
                val latestOnProofReady by rememberUpdatedState(onProofReady)
                val latestOnDismiss by rememberUpdatedState(onDismiss)
                key(challenge.targetKey, challenge.challenge) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        factory = { context ->
                            WebView(context).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                webChromeClient = WebChromeClient()
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val url = request?.url ?: return true
                                        val scheme = url.scheme?.lowercase().orEmpty()
                                        val host = url.host?.lowercase().orEmpty()
                                        val hostAllowed = ALLOWED_VERIFY_HOSTS.any { allowed ->
                                            host == allowed || host.endsWith(".$allowed")
                                        }
                                        return scheme != "https" || !hostAllowed
                                    }
                                }
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onSuccess(resChallenge: String, validate: String, seccode: String) {
                                            mainHandler.post {
                                                if (!hasDispatched && validate.isNotBlank() && seccode.isNotBlank()) {
                                                    hasDispatched = true
                                                    latestOnProofReady(
                                                        GeetestProof(
                                                            challenge = resChallenge.ifBlank { challenge.challenge },
                                                            validate = validate,
                                                            seccode = seccode
                                                        )
                                                    )
                                                }
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onClose() {
                                            mainHandler.post {
                                                if (!hasDispatched) {
                                                    latestOnDismiss()
                                                }
                                            }
                                        }

                                        @JavascriptInterface
                                        fun onError(message: String) {
                                            mainHandler.post {
                                                if (!hasDispatched) {
                                                    loadError = message.ifBlank { "验证加载失败，请稍后重试" }
                                                }
                                            }
                                        }
                                    },
                                    "HoYoBridge"
                                )
                                loadDataWithBaseURL(
                                    "https://act.mihoyo.com/",
                                    htmlContent,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            }
                        },
                        onRelease = { webView ->
                            mainHandler.removeCallbacksAndMessages(null)
                            try {
                                webView.removeJavascriptInterface("HoYoBridge")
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
    }
}
