package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.widget.Toast;

import ml.puredark.hviewer.R;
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
    private int normalTitlePolls = 0;

    private final Runnable pollClearance = new Runnable() {
        @Override
        public void run() {
            if (finishedWithResult || isFinishing() || isDestroyed()) return;
            if (hasFreshClearance()) {
                completeSuccess();
                return;
            }
            probePageContent();
            mainHandler.postDelayed(this, 800);
        }
    };

    private static boolean isChallengeTitle(String title) {
        if (TextUtils.isEmpty(title)) return false;
        String lower = title.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("just a moment")
                || lower.contains("attention required")
                || lower.contains("checking browser")
                || lower.contains("checking your browser")
                || lower.contains("one more step")
                || lower.contains("security check")
                || lower.contains("ddos-guard")
                || title.contains("请稍候")
                || title.contains("稍等");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        targetUrl = getIntent() != null ? getIntent().getStringExtra(EXTRA_URL) : null;
        String siteTitle = getIntent() != null ? getIntent().getStringExtra(EXTRA_TITLE) : null;
        if (TextUtils.isEmpty(targetUrl)) {
            finish();
            return;
        }
        HViewerHttpClient.markChallengedOrigin(targetUrl);
        initialCookies = HViewerHttpClient.webViewCookies(targetUrl);
        initialClearance = extractClearance(initialCookies);
        String headerTitle = TextUtils.isEmpty(siteTitle)
                ? "安全验证" : (siteTitle + " · 安全验证");
        String userAgent = WebViewHelper.browserUserAgent(this);
        if (TextUtils.isEmpty(userAgent)) {
            userAgent = getResources().getString(R.string.UA);
        }

        ComposeHost.setLoginWebViewContent(
                this,
                headerTitle,
                targetUrl,
                userAgent,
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
            completeSuccess();
            return;
        }
        probePageContent();
    }

    /**
     * Already-passed or generic JS-check case: verify via DOM inspection that
     * challenge widgets/titles are absent and real content (or JSON source)
     * has rendered before auto-completing. Title-only fallback is only used
     * when JS evaluation is unavailable.
     */
    private void probePageContent() {
        if (finishedWithResult || webView == null) return;
        try {
            webView.evaluateJavascript(
                    "(function(){var t=(document.title||'').trim();"
                            + "var tl=t.toLowerCase();"
                            + "var h=(document.documentElement?document.documentElement.innerHTML:'').slice(0,200000);"
                            + "var bad=tl.indexOf('checking browser')>=0||tl.indexOf('checking your browser')>=0"
                            + "||tl.indexOf('just a moment')>=0||tl.indexOf('attention required')>=0"
                            + "||tl.indexOf('one more step')>=0||tl.indexOf('security check')>=0"
                            + "||tl.indexOf('ddos-guard')>=0||t.indexOf('\\u8bf7\\u7a0d\\u5019')>=0||t.indexOf('\\u7a0d\\u7b49')>=0"
                            + "||h.indexOf('challenge-platform')>=0||h.indexOf('cf-turnstile')>=0"
                            + "||h.indexOf('__cf_chl_')>=0||h.indexOf('Checking browser...')>=0;"
                            + "if(bad)return 'waiting';"
                            + "if(t.length>0&&t!==location.href&&t!==location.host)return 'passed';"
                            + "var pre=document.querySelector('pre');"
                            + "if(pre){var tx=(pre.textContent||'').trim();if(tx.startsWith('{')||tx.startsWith('['))return 'passed';}"
                            + "return 'waiting';})()",
                    value -> {
                        if (finishedWithResult) return;
                        if (value != null && value.contains("passed")) {
                            completeSuccess();
                        } else if (value == null || "null".equals(value)) {
                            checkTitleFallback();
                        } else {
                            normalTitlePolls = 0;
                        }
                    });
        } catch (Throwable ignored) {
            checkTitleFallback();
        }
    }

    private void checkTitleFallback() {
        if (finishedWithResult || webView == null) return;
        try {
            String title = webView.getTitle();
            String currentUrl = webView.getUrl();
            int progress = webView.getProgress();
            boolean normalTitle = !TextUtils.isEmpty(title) && !title.trim().isEmpty()
                    && !title.equals(currentUrl)
                    && !isChallengeTitle(title);
            if (normalTitle && progress >= 100) {
                if (++normalTitlePolls >= 2) {
                    completeSuccess();
                }
            } else {
                normalTitlePolls = 0;
            }
        } catch (Throwable ignored) {
        }
    }

    private boolean hasFreshClearance() {
        String currentUrl = null;
        String title = null;
        try {
            if (webView != null) {
                currentUrl = webView.getUrl();
                title = webView.getTitle();
            }
        } catch (Throwable ignored) {}
        String merged = HViewerHttpClient.webViewCookies(currentUrl, targetUrl);
        String nowClearance = extractClearance(merged);
        if (!TextUtils.isEmpty(nowClearance)
                && (TextUtils.isEmpty(initialClearance) || !nowClearance.equals(initialClearance))) {
            return !isChallengeTitle(title);
        }
        return false;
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
        HViewerHttpClient.markChallengedOrigin(targetUrl);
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
            } catch (Throwable ignored) {}
            webView = null;
        }
        super.onDestroy();
    }
}
