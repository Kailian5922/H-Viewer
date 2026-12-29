package ml.puredark.hviewer.helpers;

import android.content.Context;
import android.webkit.WebSettings;

/**
 * User-Agent for interactive WebViews (login / verification pages).
 *
 * The rule engine and OkHttp use a desktop UA (R.string.UA) so sites return
 * desktop HTML the selectors were written against. That UA must NOT be used
 * in a real WebView: the engine still reports an Android platform, touch
 * points, mobile GPU and Sec-CH-UA-Platform "Android", so bot checks such
 * as Cloudflare Turnstile see a Windows UA on Android hardware and loop the
 * challenge forever ("陷入循环？" on Danbooru, with WARP and VLESS alike).
 *
 * Use the engine's own UA with the WebView markers removed ("; wv" and
 * "Version/4.0"), which makes it indistinguishable from mobile Chrome of
 * the same Chromium version. Cookies earned under this UA (notably
 * cf_clearance, which Cloudflare binds to the UA) are replayed by OkHttp
 * with this same UA; see HViewerHttpClient's cookie sync interceptor.
 */
public final class WebViewHelper {
    private static volatile String cachedUserAgent;

    private WebViewHelper() {
    }

    public static String browserUserAgent(Context context) {
        String cached = cachedUserAgent;
        if (cached == null && context != null) {
            try {
                String ua = WebSettings.getDefaultUserAgent(context.getApplicationContext());
                if (ua != null) {
                    ua = ua.replace("; wv", "").replace(" Version/4.0", "");
                }
                cachedUserAgent = ua;
                cached = ua;
            } catch (Throwable ignored) {
            }
        }
        return cached;
    }
}
