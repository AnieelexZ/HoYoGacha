package com.hoyogacha.app.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hoyogacha.app.data.remote.CloudGameTarget
import com.hoyogacha.app.data.remote.CloudGameUrlExtractor
import kotlinx.coroutines.delay
import org.json.JSONTokener
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun CloudGameWebViewDialog(
    target: CloudGameTarget,
    onDismiss: () -> Unit,
    onUrlCaptured: (String) -> Unit
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        CloudGameWebViewContent(
            target = target,
            onDismiss = onDismiss,
            onUrlCaptured = onUrlCaptured
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun CloudGameWebViewContent(
    target: CloudGameTarget,
    onDismiss: () -> Unit,
    onUrlCaptured: (String) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = rememberAppHaptics()
    val activity = context as? Activity
    val dialogWindow = (view.parent as? DialogWindowProvider)?.window

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnUrlCaptured by rememberUpdatedState(onUrlCaptured)
    val capturedOnce = remember(target) { AtomicBoolean(false) }
    val released = remember(target) { AtomicBoolean(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var pageLoadError by remember(target) { mutableStateOf<String?>(null) }
    var showExitConfirm by remember { mutableStateOf(false) }
    var showHintBanner by remember(target) { mutableStateOf(true) }
    var inlineStatusText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(inlineStatusText) {
        if (inlineStatusText != null) {
            delay(3000L)
            inlineStatusText = null
        }
    }

    // Pause/resume WebView media & JS when host activity goes to background (e.g. WeChat/Alipay jump)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> try { wv.onPause() } catch (_: Exception) {}
                Lifecycle.Event.ON_RESUME -> try { wv.onResume() } catch (_: Exception) {}
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Immersive fullscreen landscape lifecycle (applies to both Dialog window and host Activity window)
    DisposableEffect(activity, dialogWindow, view) {
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        val activityController = activity?.window?.let { win ->
            WindowCompat.getInsetsController(win, win.decorView)
        }
        val dialogController = dialogWindow?.let { win ->
            WindowCompat.getInsetsController(win, win.decorView)
        }

        val barTypes = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
        listOfNotNull(activityController, dialogController).forEach { controller ->
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(barTypes)
        }

        onDispose {
            released.set(true)
            mainHandler.removeCallbacksAndMessages(null)
            activity?.requestedOrientation = prevOrientation
            listOfNotNull(activityController, dialogController).forEach { controller ->
                controller.show(barTypes)
            }
        }
    }

    fun dispatchCapturedUrl(capturedUrl: String) {
        if (released.get()) return
        if (capturedOnce.compareAndSet(false, true)) {
            mainHandler.post {
                if (released.get()) return@post
                try {
                    CookieManager.getInstance().flush()
                } catch (_: Exception) {
                }
                haptics.confirm()
                currentOnUrlCaptured(capturedUrl)
            }
        }
    }

    fun inspectCandidateUrl(candidate: String?) {
        if (released.get()) return
        val extracted = CloudGameUrlExtractor.extractFromWebRequestUrl(candidate, target.gameType)
        if (extracted != null) {
            dispatchCapturedUrl(extracted)
        }
    }

    fun triggerManualExtract() {
        val wv = webViewRef ?: return
        val script = """
            (function() {
                try {
                    var out = [];
                    var frames = document.querySelectorAll('iframe');
                    for (var i = 0; i < frames.length; i++) {
                        if (frames[i].src) out.push(frames[i].src);
                    }
                    if (window.performance && window.performance.getEntriesByType) {
                        var entries = window.performance.getEntriesByType('resource');
                        for (var j = 0; j < entries.length; j++) {
                            if (entries[j].name && entries[j].name.indexOf('authkey=') !== -1) {
                                out.push(entries[j].name);
                            }
                        }
                    }
                    out.push(document.documentElement ? document.documentElement.outerHTML : '');
                    return JSON.stringify(out);
                } catch (e) {
                    return document.documentElement ? document.documentElement.outerHTML : '';
                }
            })();
        """.trimIndent()

        wv.evaluateJavascript(script) { rawResult ->
            if (released.get()) return@evaluateJavascript
            if (rawResult.isNullOrBlank() || rawResult == "null") {
                inlineStatusText = "暂未检测到抽卡记录，请先在游戏内打开历史记录并翻页"
                return@evaluateJavascript
            }
            val decoded = runCatching { JSONTokener(rawResult).nextValue()?.toString() }
                .getOrNull()
                .orEmpty()
            val extracted = CloudGameUrlExtractor.extractValidGachaUrl(decoded, target.gameType)
                ?: CloudGameUrlExtractor.extractValidGachaUrl(rawResult, target.gameType)
            if (extracted != null) {
                dispatchCapturedUrl(extracted)
            } else {
                inlineStatusText = "暂未检测到抽卡记录，请先在游戏内打开历史记录并翻页"
            }
        }
    }

    BackHandler(enabled = true) {
        showExitConfirm = !showExitConfirm
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                CloudAwareWebView(
                    context = ctx,
                    onBackRequested = { showExitConfirm = !showExitConfirm }
                ).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    // Preserve existing miHoYo Passport cookies across cloud game sessions
                    val cookieManager = CookieManager.getInstance()
                    cookieManager.setAcceptCookie(true)
                    cookieManager.setAcceptThirdPartyCookies(this, true)

                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.setSupportMultipleWindows(false)
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.userAgentString = buildCleanMobileUserAgent(ctx)

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            loadProgress = newProgress
                        }

                        override fun onPermissionRequest(request: PermissionRequest?) {
                            if (request == null) return
                            val originScheme = request.origin?.scheme
                            if (!originScheme.equals("https", ignoreCase = true) ||
                                !CloudGameUrlExtractor.isTrustedOfficialOriginHost(request.origin?.host)
                            ) {
                                request.deny()
                                return
                            }
                            val drmResources = request.resources
                                ?.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
                                ?.toTypedArray()
                            if (!drmResources.isNullOrEmpty()) {
                                request.grant(drmResources)
                            } else {
                                request.deny()
                            }
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            pageLoadError = null
                            inspectCandidateUrl(url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            inspectCandidateUrl(url)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true) {
                                pageLoadError = error?.description?.toString()?.takeIf { it.isNotBlank() }
                                    ?: "网络连接失败，请检查网络后点击重载"
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?
                        ): Boolean {
                            released.set(true)
                            mainHandler.post {
                                webViewRef = null
                                currentOnDismiss()
                            }
                            return true
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView?,
                            url: String?,
                            isReload: Boolean
                        ) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            inspectCandidateUrl(url)
                        }

                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            inspectCandidateUrl(request?.url?.toString())
                            return super.shouldInterceptRequest(view, request)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val url = request?.url?.toString().orEmpty()
                            inspectCandidateUrl(url)
                            val scheme = request?.url?.scheme?.lowercase().orEmpty()
                            if (scheme == "https") {
                                return false
                            }
                            if (CloudGameUrlExtractor.isAllowedCloudExternalScheme(url)) {
                                return try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    view?.context?.startActivity(intent)
                                    true
                                } catch (_: Exception) {
                                    true
                                }
                            }
                            if (scheme == "intent") {
                                return try {
                                    val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                                        component = null
                                        selector = null
                                        flags = flags and (
                                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                                                Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                                            ).inv()
                                        addCategory(Intent.CATEGORY_BROWSABLE)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    val targetPkg = intent.`package`
                                    if (targetPkg != null && targetPkg in CloudGameUrlExtractor.ALLOWED_INTENT_PACKAGES) {
                                        view?.context?.startActivity(intent)
                                    }
                                    true
                                } catch (_: Exception) {
                                    true
                                }
                            }
                            // Block all other non-HTTPS schemes (file://, content://, javascript:, http://, etc.)
                            return true
                        }
                    }

                    loadUrl(target.cloudUrl)
                    webViewRef = this
                }
            },
            onRelease = { webView ->
                released.set(true)
                mainHandler.removeCallbacksAndMessages(null)
                webViewRef = null
                try {
                    webView.onPause()
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.webChromeClient = null
                    webView.webViewClient = WebViewClient()
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    webView.removeAllViews()
                    webView.destroy()
                } catch (_: Exception) {
                }
            }
        )

        // Subtle floating HUD pill at TopEnd
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .displayCutoutPadding()
                .padding(top = 10.dp, end = 12.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val hasLoadError = pageLoadError != null
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            hasLoadError -> Color(0xFFFF5252)
                            loadProgress in 1..99 -> Color(0xFFFFC107)
                            else -> Color(0xFF4CAF50)
                        }
                    )
            )
            Text(
                text = when {
                    hasLoadError -> "页面加载失败"
                    loadProgress in 1..99 -> "加载中 $loadProgress%"
                    else -> "${target.title} · 监听中"
                },
                style = MiuixTheme.textStyles.footnote2,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasLoadError) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.20f))
                        .clickable {
                            haptics.tap()
                            pageLoadError = null
                            webViewRef?.reload()
                        }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "重载",
                        style = MiuixTheme.textStyles.footnote2,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable {
                        haptics.tap()
                        triggerManualExtract()
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "提取凭证",
                    style = MiuixTheme.textStyles.footnote2,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFFE53935).copy(alpha = 0.78f))
                    .clickable {
                        haptics.tap()
                        showExitConfirm = true
                    }
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "退出",
                    style = MiuixTheme.textStyles.footnote2,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1
                )
            }
        }

        // Dismissible 1-line navigation hint at TopStart
        AnimatedVisibility(
            visible = showHintBanner,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .displayCutoutPadding()
                .padding(top = 10.dp, start = 12.dp, end = 250.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .clickable {
                        haptics.tick()
                        showHintBanner = false
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = target.hintText,
                    style = MiuixTheme.textStyles.footnote2,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = "收起",
                    style = MiuixTheme.textStyles.footnote2,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }
        }

        // Inline toast banner for manual extraction feedback
        AnimatedVisibility(
            visible = inlineStatusText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .displayCutoutPadding()
                .padding(bottom = 18.dp, start = 24.dp, end = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = inlineStatusText.orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = Color.White
                )
            }
        }

        // In-dialog MIUIX exit confirmation overlay (avoids nested Dialog windows)
        AnimatedVisibility(
            visible = showExitConfirm,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showExitConfirm = false }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .padding(horizontal = 24.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "退出${target.title}？",
                            style = MiuixTheme.textStyles.title4,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "退出后若还未捕获抽卡凭证，下次进入可能需要重新排队。确认要退出吗？",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TextButton(
                                text = "继续等待",
                                onClick = {
                                    haptics.tap()
                                    showExitConfirm = false
                                },
                                colors = ButtonDefaults.textButtonColors(),
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                text = "确认退出",
                                onClick = {
                                    haptics.confirm()
                                    showExitConfirm = false
                                    currentOnDismiss()
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildCleanMobileUserAgent(context: Context): String {
    val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrNull().orEmpty()
    if (defaultUa.isBlank()) {
        return "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
    return defaultUa
        .replace("; wv", "")
        .replace("Version/4.0 ", "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
}

/**
 * Cloud gaming pages swallow back key presses before Compose BackHandler sees them;
 * intercept ACTION_UP here so the user always gets the exit confirmation overlay.
 */
private class CloudAwareWebView(
    context: Context,
    private val onBackRequested: () -> Unit
) : WebView(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            onBackRequested()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
