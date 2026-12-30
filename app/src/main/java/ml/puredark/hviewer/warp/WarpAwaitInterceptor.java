package ml.puredark.hviewer.warp;

import java.io.IOException;

import ml.puredark.hviewer.BuildConfig;
import ml.puredark.hviewer.HViewerApplication;
import okhttp3.Interceptor;
import okhttp3.Response;

/**
 * Holds requests while WARP is still connecting at launch. Without this,
 * the first list request goes direct (tunnel not up yet), fails with a
 * network error, and only a manual pull-to-refresh recovers. Waits on the
 * OkHttp dispatcher thread; no-op when WARP is off / already up / failed.
 */
public final class WarpAwaitInterceptor implements Interceptor {
    public static final WarpAwaitInterceptor INSTANCE = new WarpAwaitInterceptor();
    private static final long WAIT_MS = 30000;

    private WarpAwaitInterceptor() {}

    @Override
    public Response intercept(Chain chain) throws IOException {
        if (!BuildConfig.HAS_PROXY) return chain.proceed(chain.request());
        try {
            ml.puredark.hviewer.vless.VlessManager.get(HViewerApplication.mContext)
                    .awaitReady(WAIT_MS);
            WarpManager.get(HViewerApplication.mContext).awaitReady(WAIT_MS);
        } catch (Throwable ignored) {}
        return chain.proceed(chain.request());
    }
}
