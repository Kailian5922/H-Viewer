package ml.puredark.hviewer.ui.compose.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ml.puredark.hviewer.ui.compose.components.HViewerIcons
import ml.puredark.hviewer.ui.compose.components.HViewerTopBar

/**
 * Migrated from res/layout/activity_login.xml.
 * Hosts an interactive AndroidView WebView inside a Compose Scaffold with cookie sync.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginWebViewScreen(
    title: String,
    loginUrl: String,
    userAgent: String,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onCookieUpdated: (String?) -> Unit,
    onPageFinished: (isChecking: Boolean) -> Unit,
    onWebViewReady: (WebView) -> Unit,
    onCheckIndex: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            HViewerTopBar(
                title = title,
                onBack = onBack,
                actions = {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable(onClick = onCheckIndex),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = HViewerIcons.Check,
                            contentDescription = "验证登录",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            factory = { context ->
                WebView(context).apply {
                    settings.apply {
                        setSupportZoom(true)
                        builtInZoomControls = true
                        // Pinch zoom only: without this the legacy +/-
                        // overlay buttons float over the page corner.
                        displayZoomControls = false
                        // Mobile UA pages expect a device-width viewport;
                        // without it they render zoomed-in desktop layout.
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        userAgentString = userAgent
                        defaultTextEncodingName = "UTF-8"
                        javaScriptEnabled = true
                        // Login / verification flows open popups
                        // (window.open, target=_blank); with these off the
                        // click silently does nothing.
                        javaScriptCanOpenWindowsAutomatically = true
                        setSupportMultipleWindows(true)
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        // Pixiv etc. are Next.js apps: without DOM storage
                        // localStorage access throws and the page dies with
                        // "client-side exception" right after login.
                        domStorageEnabled = true
                        databaseEnabled = true
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    // Turnstile/reCAPTCHA iframes are third-party: their
                    // cookies must be accepted or the challenge can never
                    // remember it was solved and loops.
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?,
                        ): Boolean {
                            val transport = resultMsg?.obj as? WebView.WebViewTransport
                                ?: return false
                            val host = view ?: return false
                            // Route popup navigations into the main view
                            // instead of dropping them.
                            val popup = WebView(host.context)
                            popup.webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    v: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    request?.url?.let { host.loadUrl(it.toString()) }
                                    v?.post {
                                        try {
                                            v.stopLoading()
                                            v.destroy()
                                        } catch (_: Throwable) {
                                        }
                                    }
                                    return true
                                }

                                override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                                    if (!url.isNullOrEmpty()) {
                                        host.loadUrl(url)
                                    }
                                    v?.post {
                                        try {
                                            v.stopLoading()
                                            v.destroy()
                                        } catch (_: Throwable) {
                                        }
                                    }
                                }
                            }
                            transport.webView = popup
                            resultMsg.sendToTarget()
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            url?.let { onCookieUpdated(CookieManager.getInstance().getCookie(it)) }
                            super.onPageStarted(view, url, favicon)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            url?.let { onCookieUpdated(CookieManager.getInstance().getCookie(it)) }
                            onPageFinished(false)
                            super.onPageFinished(view, url)
                        }
                    }
                    onWebViewReady(this)
                    loadUrl(loginUrl)
                }
            },
            onRelease = { wv ->
                try {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.removeAllViews()
                    wv.destroy()
                } catch (_: Throwable) {
                }
            },
        )
    }
}
