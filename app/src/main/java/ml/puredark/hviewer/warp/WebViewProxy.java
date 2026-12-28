package ml.puredark.hviewer.warp;

import android.os.Handler;
import android.os.Looper;

import androidx.webkit.ProxyConfig;
import androidx.webkit.ProxyController;
import androidx.webkit.WebViewFeature;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import ml.puredark.hviewer.helpers.Logger;

/**
 * Routes WebView traffic through the WARP/VLESS SOCKS5 via androidx.webkit
 * ProxyController. Direct API use (not reflection): R8 shrinks reflectively
 * referenced classes out of the release build, which silently disabled this.
 * Returns false when the device WebView lacks PROXY_OVERRIDE.
 */
public final class WebViewProxy {
    private static final Executor DIRECT = runnable -> runnable.run();
    private static final Runnable NOOP = () -> {};

    public static boolean apply(final int socksPort) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            final AtomicBoolean result = new AtomicBoolean(false);
            final CountDownLatch latch = new CountDownLatch(1);
            new Handler(Looper.getMainLooper()).post(() -> {
                try { result.set(apply(socksPort)); }
                catch (Throwable ignored) {}
                latch.countDown();
            });
            try { latch.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
            return result.get();
        }
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                Logger.d("Warp", "WebView PROXY_OVERRIDE not supported");
                return false;
            }
            ProxyConfig config = new ProxyConfig.Builder()
                    .addProxyRule("socks5://127.0.0.1:" + socksPort)
                    .addDirect()
                    .build();
            ProxyController.getInstance().setProxyOverride(config, DIRECT, NOOP);
            return true;
        } catch (Throwable t) {
            Logger.d("Warp", "WebView proxy apply failed: " + t);
            return false;
        }
    }

    public static void clear() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(WebViewProxy::clear);
            return;
        }
        try {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return;
            ProxyController.getInstance().clearProxyOverride(DIRECT, NOOP);
        } catch (Throwable ignored) {}
    }
}
