package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Toast;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.helpers.WebViewHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.ComposeHost;

public class LoginActivity extends BaseActivity {

    private Site site;
    private WebView webView;
    private boolean checking = false;
    private boolean backing = false;
    private boolean hintShown = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (HViewerApplication.temp instanceof Site)
            site = (Site) HViewerApplication.temp;

        if (site == null || site.loginUrl == null || "".equals(site.loginUrl)) {
            Toast.makeText(this, "没有定义登录地址", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        ComposeHost.setLoginWebViewContent(
                this,
                "登录" + site.title,
                site.loginUrl,
                // Engine-matched mobile UA, not the desktop rule UA:
                // a Windows UA on an Android WebView makes Cloudflare
                // Turnstile loop the challenge (Danbooru "陷入循环？").
                WebViewHelper.browserUserAgent(this),
                cookies -> {
                    if (cookies != null && !cookies.trim().isEmpty())
                        site.cookie = HViewerHttpClient.mergeCookies(site.cookie, cookies);
                },
                () -> {
                    if (checking) {
                        back();
                    } else if (!hintShown) {
                        hintShown = true;
                        Toast.makeText(this, "登录成功后请点击右上角图标进行首页访问测试", Toast.LENGTH_SHORT).show();
                    }
                },
                wv -> this.webView = wv,
                this::check,
                this::back
        );
    }

    @Override
    public void onBackPressed() {
        if (backing) {
            super.onBackPressed();
            return;
        }
        back();
    }

    void back() {
        if (backing) return;
        backing = true;
        // Re-capture at exit: SPA logins set the session cookie via XHR and
        // navigate client-side, so onPageFinished may never fire after the
        // real login cookie lands. Merge current/login/index origins.
        if (site != null) {
            String currentUrl = null;
            try {
                if (webView != null) currentUrl = webView.getUrl();
            } catch (Throwable ignored) {
            }
            String fresh = HViewerHttpClient.webViewCookies(
                    currentUrl, site.loginUrl, site.indexUrl);
            if (!fresh.isEmpty())
                site.cookie = HViewerHttpClient.mergeCookies(site.cookie, fresh);
            HViewerApplication.temp = site;
        }
        try {
            android.webkit.CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
        Intent intent = new Intent();
        setResult(RESULT_OK, intent);
        super.onBackPressed();
    }

    void check() {
        if (checking || webView == null)
            return;
        if (site == null || site.indexUrl == null || site.indexUrl.isEmpty()) {
            Toast.makeText(this, "没有定义首页地址", Toast.LENGTH_SHORT).show();
            back();
            return;
        }
        checking = true;
        Toast.makeText(this, "正在打开首页，成功自动返回主界面", Toast.LENGTH_SHORT).show();
        webView.loadUrl(site.indexUrl.replaceAll("\\{[^}]*\\}", "1"));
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
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.loadUrl("about:blank");
                if (webView.getParent() instanceof ViewGroup) {
                    ((ViewGroup) webView.getParent()).removeView(webView);
                }
                webView.removeAllViews();
                webView.destroy();
            } catch (Throwable ignored) {
            }
            webView = null;
        }
        super.onDestroy();
    }
}
