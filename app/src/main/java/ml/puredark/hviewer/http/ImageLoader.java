package ml.puredark.hviewer.http;

import android.content.Context;
import android.net.Uri;
import android.text.TextUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.helpers.AppLog;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Created by PureDark on 2016/9/2.
 */

public class ImageLoader {

    public interface ImageBytesCallback {
        void onSuccess(byte[] bytes);

        void onFailure(Throwable error);
    }

    /**
     * Fetch raw image bytes asynchronously using the shared image OkHttpClient
     * (Dispatcher/ConnectionPool/ProxySelector/WarpAwaitInterceptor + per-hop
     * ImageHeaderRegistry/WebView Cookie/cf_clearance UA). Also supports local
     * content:// and file:// URIs on the shared OkHttp dispatcher executor.
     */
    public static void fetchImageBytes(Context context, String url, String cookie, String referer, ImageBytesCallback callback) {
        if (callback == null) return;
        if (TextUtils.isEmpty(url)) {
            AppLog.append("img", "fetchImageBytes failed: empty url");
            callback.onFailure(new IllegalArgumentException("Empty image URL"));
            return;
        }
        final Context appCtx = context != null ? context.getApplicationContext() : HViewerApplication.mContext;
        if (appCtx == null) {
            callback.onFailure(new IllegalStateException("Context unavailable"));
            return;
        }
        final OkHttpClient client = CoilSetup.getImageClient(appCtx);
        if (url.startsWith("http://") || url.startsWith("https://")) {
            final Request request;
            try {
                Request.Builder builder = new Request.Builder().url(url).get();
                if (!TextUtils.isEmpty(cookie)) {
                    builder.header("Cookie", cookie.trim());
                }
                if (!TextUtils.isEmpty(referer)) {
                    builder.header("Referer", referer.trim());
                }
                request = builder.build();
            } catch (IllegalArgumentException e) {
                AppLog.append("img", "fetchImageBytes failed: invalid url "
                        + AppLog.safeUrl(url) + " " + e.getMessage());
                callback.onFailure(e);
                return;
            }
            client.dispatcher().executorService().execute(() -> {
                byte[] cached = CoilSetup.readDiskCachedBytes(appCtx, url);
                if (cached != null && cached.length > 0) {
                    callback.onSuccess(cached);
                    return;
                }
                client.newCall(request).enqueue(new Callback() {
                    @Override
                    public void onFailure(Call call, IOException e) {
                        callback.onFailure(e);
                    }

                    @Override
                    public void onResponse(Call call, Response response) {
                        try (Response res = response) {
                            if (!res.isSuccessful()) {
                                callback.onFailure(new IOException("Unexpected HTTP code " + res.code()));
                                return;
                            }
                            String ct = res.header("Content-Type");
                            if (ct != null) {
                                String lower = ct.toLowerCase(java.util.Locale.ROOT);
                                if (lower.startsWith("text/") || lower.startsWith("application/json")
                                        || lower.startsWith("application/xml")
                                        || lower.startsWith("application/xhtml")) {
                                    callback.onFailure(new IOException("Non-image Content-Type: " + ct));
                                    return;
                                }
                            }
                            ResponseBody body = res.body();
                            if (body == null) {
                                callback.onFailure(new IOException("Empty response body"));
                                return;
                            }
                            byte[] bytes = body.bytes();
                            if (bytes.length == 0) {
                                callback.onFailure(new IOException("Empty image bytes"));
                                return;
                            }
                            callback.onSuccess(bytes);
                        } catch (Throwable t) {
                            callback.onFailure(t);
                        }
                    }
                });
            });
            return;
        }

        // Local file:// or content:// URI fallback
        client.dispatcher().executorService().execute(() -> {
            try {
                Uri uri = Uri.parse(url);
                InputStream in = appCtx.getContentResolver().openInputStream(uri);
                if (in == null && "file".equals(uri.getScheme()) && uri.getPath() != null) {
                    in = new FileInputStream(new File(uri.getPath()));
                }
                if (in == null) {
                    AppLog.append("img", "local image failed: cannot open scheme="
                            + uri.getScheme() + " name=" + uri.getLastPathSegment());
                    callback.onFailure(new IOException("Cannot open URI: " + url));
                    return;
                }
                try (InputStream is = in; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        bos.write(buf, 0, n);
                    }
                    byte[] bytes = bos.toByteArray();
                    if (bytes.length == 0) {
                        AppLog.append("img", "local image failed: empty scheme="
                                + uri.getScheme() + " name=" + uri.getLastPathSegment());
                        callback.onFailure(new IOException("Empty local image: " + url));
                    } else {
                        callback.onSuccess(bytes);
                    }
                }
            } catch (Throwable t) {
                AppLog.append("img", "local image failed url=" + AppLog.safeUrl(url)
                        + " " + t.getClass().getSimpleName() + ": " + t.getMessage());
                callback.onFailure(t);
            }
        });
    }
}
