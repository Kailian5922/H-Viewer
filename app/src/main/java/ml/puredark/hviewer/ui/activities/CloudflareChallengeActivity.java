package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.widget.Toast;

import ml.puredark.hviewer.helpers.WebViewHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.ComposeHost;

/**
 * Interactive WebView screen opened automatically when a site returns a
 * Cloudflare 403/503 challenge. Lets the user complete the verification
 * directly in WebView (using the engine-matched mobile UA so Turnstile does
 * not loop), captures the fresh cf_clearance cookie into CookieManager, and
 * returns RESULT_OK so the caller can immediately retry the request.
 */
public class CloudflareChallengeActivity extends BaseActivity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";
    public static final String RESULT_COOKIES = "cookies";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private String targetUrl;
    private String initialClearance;
    private String initialCookies;
    private boolean finishedWithResult = false;
    private boolean hintShown = false;

    private final Runnable pollClearance = new Runnable() {
        @Override
        public void run() {
            if (finishedWithResult || isFinishing() || isDestroyed()) return;
            if (hasFreshClearance()) {
                completeSuccess();
                return;
            }
            mainHandler.postDelayed(this, 800);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        targetUrl = getIntent() != null ? getIntent().getStringExtra(EXTRA_URL) : null;
        String siteTitle = getIntent() != null ? getIntent().getStringExtra(EXTRA_TITLE) : null;
        if (TextUtils.isEmpty(targetUrl)) {
            finish();
            return;
        }
        initialCookies = HViewerHttpClient.webViewCookies(targetUrl);
        initialClearance = extractClearance(initialCookies);
        String headerTitle = TextUtils.isEmpty(siteTitle)
                ? "安全验证" : (siteTitle + " · 安全验证");

        ComposeHost.setLoginWebViewContent(
                this,
                headerTitle,
                targetUrl,
                WebViewHelper.browserUserAgent(this),
                cookies -> {
                    if (hasFreshClearance()) {
                        completeSuccess();
                    }
                },
                () -> {
                    if (!hintShown) {
                        hintShown = true;
                        Toast.makeText(this, "请完成页面人机验证，通过后将自动返回", Toast.LENGTH_SHORT).show();
                    }
                    checkPagePassed();
                },
                wv -> this.webView = wv,
                this::completeSuccess,
                this::cancelAndBack
        );
        mainHandler.postDelayed(pollClearance, 1200);
    }

    private void checkPagePassed() {
        if (finishedWithResult || webView == null) return;
        if (hasFreshClearance()) {
            String title = webView.getTitle();
            if (title == null || (!title.contains("Just a moment") && !title.contains("Attention Required"))) {
                completeSuccess();
            }
        }
    }

    private boolean hasFreshClearance() {
        String currentUrl = null;
        try {
            if (webView != null) currentUrl = webView.getUrl();
        } catch (Throwable ignored) {}
        String merged = HViewerHttpClient.webViewCookies(currentUrl, targetUrl);
        String nowClearance = extractClearance(merged);
        if (!TextUtils.isEmpty(nowClearance)
                && (TextUtils.isEmpty(initialClearance) || !nowClearance.equals(initialClearance))) {
            return true;
        }
        // Generic JS browser-check (non-Cloudflare, e.g. Zerochan): the check
        // page sets some cookie then refreshes to the real page. Treat any
        // cookie change plus a non-challenge title as passed.
        if (merged == null || merged.equals(initialCookies)) return false;
        String title = null;
        try {
            if (webView != null) title = webView.getTitle();
        } catch (Throwable ignored) {}
        return title == null || (!title.contains("Checking browser")
                && !title.contains("Just a moment")
                && !title.contains("Attention Required"));
    }

    private static String extractClearance(String cookieStr) {
        if (TextUtils.isEmpty(cookieStr)) return "";
        for (String part : cookieStr.split(";")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("cf_clearance=")) {
                return trimmed.substring("cf_clearance=".length()).trim();
            }
        }
        return "";
    }

    private void completeSuccess() {
        if (finishedWithResult) return;
        finishedWithResult = true;
        mainHandler.removeCallbacks(pollClearance);
        String currentUrl = null;
        try {
            if (webView != null) currentUrl = webView.getUrl();
        } catch (Throwable ignored) {}
        String freshCookies = HViewerHttpClient.webViewCookies(currentUrl, targetUrl);
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {}
        Intent data = new Intent();
        data.putExtra(RESULT_COOKIES, freshCookies);
        data.putExtra(EXTRA_URL, targetUrl);
        setResult(RESULT_OK, data);
        finish();
    }

    private void cancelAndBack() {
        if (finishedWithResult) return;
        finishedWithResult = true;
        mainHandler.removeCallbacks(pollClearance);
        setResult(RESULT_CANCELED);
        finish();
    }

    @Override
    public void onBackPressed() {
        cancelAndBack();
    }

    @Override
    public void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.loadUrl("about:blank");
                webView.destroy();
            } catch (Throwable ignored) {}
            webView = null;
        }
        super.onDestroy();
    }
}
