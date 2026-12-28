package ml.puredark.hviewer.warp;

import android.os.Handler;
import android.os.Looper;

import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executor;

import ml.puredark.hviewer.helpers.Logger;

/**
 * Routes WebView traffic (embed video pages etc.) through the WARP SOCKS5
 * via androidx.webkit ProxyController, accessed reflectively so the old
 * support-library build needs no AndroidX compile dependency (the webkit
 * classes.jar is vendored in app/libs). Returns false when the device
 * WebView does not support PROXY_OVERRIDE; then WebView stays direct.
 */
public final class WebViewProxy {
    private static final Executor DIRECT = runnable -> runnable.run();
    private static final Runnable NOOP = () -> {};

    public static boolean apply(final int socksPort) {
        // ProxyController.setProxyOverride must run on the UI thread; calling
        // it from the warp worker can throw asynchronously on the main
        // thread and kill the app right after a successful handshake.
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
            Class<?> feature = Class.forName("androidx.webkit.WebViewFeature");
            Method isSupported = feature.getMethod("isFeatureSupported", String.class);
            if (!Boolean.TRUE.equals(isSupported.invoke(null, "PROXY_OVERRIDE"))) {
                Logger.d("Warp", "WebView PROXY_OVERRIDE not supported");
                return false;
            }
            Class<?> builderCls = Class.forName("androidx.webkit.ProxyConfig$Builder");
            Object builder = builderCls.getConstructor().newInstance();
            builderCls.getMethod("addProxyRule", String.class)
                    .invoke(builder, "socks5://127.0.0.1:" + socksPort);
            builderCls.getMethod("addDirect").invoke(builder);
            Object config = builderCls.getMethod("build").invoke(builder);

            Class<?> controllerCls = Class.forName("androidx.webkit.ProxyController");
            Object controller = controllerCls.getMethod("getInstance").invoke(null);
            Class<?> configCls = Class.forName("androidx.webkit.ProxyConfig");
            controllerCls.getMethod("setProxyOverride", configCls, Executor.class, Runnable.class)
                    .invoke(controller, config, DIRECT, NOOP);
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
            Class<?> feature = Class.forName("androidx.webkit.WebViewFeature");
            Method isSupported = feature.getMethod("isFeatureSupported", String.class);
            if (!Boolean.TRUE.equals(isSupported.invoke(null, "PROXY_OVERRIDE"))) return;
            Class<?> controllerCls = Class.forName("androidx.webkit.ProxyController");
            Object controller = controllerCls.getMethod("getInstance").invoke(null);
            controllerCls.getMethod("clearProxyOverride", Executor.class, Runnable.class)
                    .invoke(controller, DIRECT, NOOP);
        } catch (Throwable ignored) {}
    }
}
