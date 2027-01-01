package ml.puredark.hviewer.http;

import android.graphics.drawable.BitmapDrawable;
import android.webkit.CookieManager;
import android.os.Handler;
import android.os.Looper;
import androidx.core.util.Pair;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.File;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.WebViewHelper;
import ml.puredark.hviewer.warp.WarpAwaitInterceptor;
import ml.puredark.hviewer.warp.WarpProxySelector;
import ml.puredark.hviewer.helpers.AppLog;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.ConnectionPool;
import okhttp3.Dispatcher;
import okhttp3.Dns;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class HViewerHttpClient {
    public static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    public static final MediaType STEAM = MediaType.parse("application/octet-stream");
    private static final Pattern CHARSET_PATTERN =
            Pattern.compile("charset\\s*=\\s*['\"]?([\\w-]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_CHARSET_PATTERN =
            Pattern.compile("<meta[^>]*?charset\\s*=\\s*['\"]?([\\w-]+)", Pattern.CASE_INSENSITIVE);
    private static final Handler mHandler = new Handler(Looper.getMainLooper());
    private static final Dispatcher SHARED_DISPATCHER = createSharedDispatcher();
    private static final ConnectionPool SHARED_CONNECTION_POOL =
            new ConnectionPool(16, 5, TimeUnit.MINUTES);
    private static final Dns SHARED_DNS = Dns.SYSTEM;
    private static DownloadUtil downloadUtil;
    private static final SslParams sslParams = createSslParams();
    private static OkHttpClient mClient = buildHttpClient();

    private static final class SslParams {
        final SSLSocketFactory sslSocketFactory;
        final X509TrustManager trustManager;

        SslParams(SSLSocketFactory sslSocketFactory, X509TrustManager trustManager) {
            this.sslSocketFactory = sslSocketFactory;
            this.trustManager = trustManager;
        }
    }

    private static SslParams createSslParams() {
        X509TrustManager trustManager = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) {
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        };
        try {
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{trustManager}, new SecureRandom());
            return new SslParams(sslContext.getSocketFactory(), trustManager);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to initialize TLS context", e);
        }
    }

    private static Dispatcher createSharedDispatcher() {
        Dispatcher dispatcher = new Dispatcher();
        dispatcher.setMaxRequests(64);
        dispatcher.setMaxRequestsPerHost(16);
        return dispatcher;
    }

    /**
     * Base builder sharing the app-wide Dispatcher, ConnectionPool, Dns,
     * WarpProxySelector, and WarpAwaitInterceptor across HViewerHttpClient,
     * Coil, DownloadService, and EmbedVideoDownloader.
     */
    public static OkHttpClient.Builder newSharedClientBuilder() {
        return new OkHttpClient.Builder()
                .dispatcher(SHARED_DISPATCHER)
                .connectionPool(SHARED_CONNECTION_POOL)
                .proxySelector(WarpProxySelector.INSTANCE)
                .dns(SHARED_DNS)
                .addInterceptor(WarpAwaitInterceptor.INSTANCE);
    }

    /**
     * Evict idle connections in the shared pool off the calling thread when the
     * active WARP/VLESS route changes, so subsequent requests immediately use
     * the new SOCKS5 port (or direct route) instead of stale pooled sockets.
     */
    public static void evictConnections() {
        try {
            SHARED_DISPATCHER.executorService().execute(() -> {
                try {
                    SHARED_CONNECTION_POOL.evictAll();
                } catch (Throwable ignored) {}
            });
        } catch (Throwable ignored) {}
    }

    private static OkHttpClient buildHttpClient() {
        OkHttpClient.Builder builder = newSharedClientBuilder()
                .addInterceptor(ml.puredark.hviewer.helpers.AppLog.httpInterceptor("http"))
                .addNetworkInterceptor(cookieSyncInterceptor())
                .retryOnConnectionFailure(true)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .hostnameVerifier((hostname, session) -> true)
                .sslSocketFactory(sslParams.sslSocketFactory, sslParams.trustManager);
        return builder.build();
    }


    /**
     * Merge two Cookie header values by name; {@code override} wins.
     * Login happens in a WebView, so its CookieManager holds the freshest
     * session, while Site.cookie may still hold the pre-login anonymous
     * session captured on the first page load. Sending that stale cookie
     * makes login-only pages (Pixiv discovery / follow / bookmarks) come
     * back empty even though the user is logged in, while public pages
     * (rankings) still work. WebView cookies therefore win per name.
     */
    public static String mergeCookies(String base, String override) {
        java.util.LinkedHashMap<String, String> map = new java.util.LinkedHashMap<>();
        for (String src : new String[]{base, override}) {
            if (src == null) continue;
            for (String part : src.split(";")) {
                String kv = part.trim();
                int eq = kv.indexOf('=');
                if (eq > 0) map.put(kv.substring(0, eq).trim(), kv.substring(eq + 1).trim());
            }
        }
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    /** Hosts whose WebView cookies may hold a Cloudflare clearance. */
    private static final java.util.Set<String> challengeOrigins =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /**
     * Origins that have served a browser-check / challenge page. Verification
     * happens in a WebView under the engine-matched mobile UA, and the
     * resulting cookie is often only honoured under that same UA: replaying
     * it under the desktop rule UA gets treated as a crawler again (observed
     * as a 503 text/plain "Crawlers are not permitted" after a generic JS
     * check had already passed in the WebView). Requests to these origins
     * therefore use the WebView UA, like cf_clearance hosts already did.
     * Persisted so the alignment survives process restarts.
     */
    private static final String PREF_CHALLENGED_ORIGINS = "challenged_origins";
    private static volatile java.util.Set<String> challengedOrigins;

    private static java.util.Set<String> challengedOrigins() {
        java.util.Set<String> set = challengedOrigins;
        if (set == null) {
            synchronized (HViewerHttpClient.class) {
                set = challengedOrigins;
                if (set == null) {
                    set = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
                    try {
                        if (HViewerApplication.mContext != null) {
                            java.util.Set<String> saved = HViewerApplication.mContext
                                    .getSharedPreferences("hviewer_http", android.content.Context.MODE_PRIVATE)
                                    .getStringSet(PREF_CHALLENGED_ORIGINS, null);
                            if (saved != null) set.addAll(saved);
                        }
                    } catch (Throwable ignored) {
                    }
                    challengedOrigins = set;
                }
            }
        }
        return set;
    }

    // Anti-loop: if verification "passes" in WebView but replay still gets
    // challenged, relaunching forever traps the user (Hanime loop). Cap
    // challenge launches per host: 2 within 5 minutes, then cool down.
    private static final java.util.Map<String, java.util.List<Long>> challengeLaunches =
            new java.util.HashMap<>();
    public static synchronized boolean tryAcquireChallengeLaunch(String url) {
        String host = null;
        try { host = android.net.Uri.parse(url).getHost(); } catch (Throwable ignored) {}
        if (host == null) host = String.valueOf(url);
        long now = System.currentTimeMillis();
        java.util.List<Long> list = challengeLaunches.get(host);
        if (list == null) { list = new java.util.ArrayList<>(); challengeLaunches.put(host, list); }
        list.removeIf(t -> now - t > 5 * 60 * 1000L);
        if (list.size() >= 2) return false;
        list.add(now);
        return true;
    }
    public static synchronized void clearChallengeLaunches(String url) {
        try {
            String host = android.net.Uri.parse(url).getHost();
            if (host != null) challengeLaunches.remove(host);
        } catch (Throwable ignored) {}
    }

    /** Record that this URL's origin challenged us / was verified in WebView. */
    public static void markChallengedOrigin(String url) {
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            if (uri.getScheme() == null || uri.getHost() == null) return;
            String origin = uri.getScheme() + "://" + uri.getHost();
            java.util.Set<String> set = challengedOrigins();
            java.util.Set<String> snapshot = null;
            synchronized (set) {
                if (set.add(origin)) {
                    snapshot = new java.util.HashSet<>(set);
                }
            }
            if (snapshot != null && HViewerApplication.mContext != null) {
                HViewerApplication.mContext
                        .getSharedPreferences("hviewer_http", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putStringSet(PREF_CHALLENGED_ORIGINS, snapshot)
                        .apply();
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isChallengedOrigin(String url) {
        try {
            android.net.Uri uri = android.net.Uri.parse(url);
            if (uri.getScheme() == null || uri.getHost() == null) return false;
            return challengedOrigins().contains(uri.getScheme() + "://" + uri.getHost());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String registrableDomain(String host) {
        if (host == null) return "";
        String[] parts = host.toLowerCase().split("\\.");
        if (parts.length <= 2) return host.toLowerCase();
        return parts[parts.length - 2] + "." + parts[parts.length - 1];
    }

    private static boolean isCloudflareCookie(String name) {
        return "cf_clearance".equals(name) || name.startsWith("__cf");
    }

    /** Keep only Cloudflare clearance cookies from a Cookie header. */
    private static String cloudflareCookiesOnly(String cookies) {
        if (cookies == null || cookies.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        for (String part : cookies.split(";")) {
            String kv = part.trim();
            int eq = kv.indexOf('=');
            if (eq <= 0) continue;
            String name = kv.substring(0, eq).trim();
            if (!isCloudflareCookie(name)) continue;
            if (out.length() > 0) out.append("; ");
            out.append(kv);
        }
        return out.toString();
    }

    /**
     * Cloudflare clearance earned on any sibling host (e.g. the site itself)
     * can be replayed to the image CDN in the same registrable domain. Only
     * Cloudflare cookies are copied, never session cookies.
     */
    public static String cloudflareCookiesForHost(String host) {
        String domain = registrableDomain(host);
        if (domain.isEmpty()) return "";
        String merged = "";
        try {
            CookieManager cm = CookieManager.getInstance();
            java.util.List<String> origins;
            synchronized (challengeOrigins) {
                origins = new java.util.ArrayList<>(challengeOrigins);
            }
            for (String origin : origins) {
                android.net.Uri uri = android.net.Uri.parse(origin);
                if (!domain.equals(registrableDomain(uri.getHost()))) continue;
                String cookies = cloudflareCookiesOnly(cm.getCookie(origin + "/"));
                if (!cookies.isEmpty()) merged = mergeCookies(merged, cookies);
            }
        } catch (Throwable ignored) {
        }
        return merged;
    }

    /** Freshest cookies the login WebView holds for any of these URLs. */
    public static String webViewCookies(String... urls) {
        String merged = "";
        try {
            CookieManager cm = CookieManager.getInstance();
            for (String url : urls) {
                if (url == null || !url.startsWith("http")) continue;
                String clean = url.replaceAll("\\{[^}]*\\}", "1");
                merged = mergeCookies(merged, cm.getCookie(clean));
                android.net.Uri uri = android.net.Uri.parse(clean);
                if (uri.getScheme() != null && uri.getHost() != null) {
                    challengeOrigins.add(uri.getScheme() + "://" + uri.getHost());
                }
            }
        } catch (Throwable ignored) {
        }
        return merged;
    }

    private static final Runnable FLUSH_COOKIES_RUNNABLE = () -> {
        try {
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) {
        }
    };

    private static void scheduleCookieFlush() {
        mHandler.removeCallbacks(FLUSH_COOKIES_RUNNABLE);
        mHandler.postDelayed(FLUSH_COOKIES_RUNNABLE, 1500L);
    }

    private static okhttp3.Interceptor cookieSyncInterceptor() {
        return chain -> {
            Request request = chain.request();
            String web = webViewCookies(request.url().toString());
            boolean challenged = isChallengedOrigin(request.url().toString());
            if (!web.isEmpty() || challenged) {
                String merged = mergeCookies(request.header("Cookie"), web);
                Request.Builder builder = request.newBuilder();
                if (!merged.isEmpty() && !merged.equals(request.header("Cookie"))) {
                    builder.header("Cookie", merged);
                }
                // Verification cookies are bound to the UA that solved the
                // challenge in the WebView (engine-matched mobile UA):
                // cf_clearance explicitly, generic JS-check cookies in
                // practice (replaying under the desktop rule UA is treated
                // as a crawler again). Match the WebView UA for hosts that
                // have challenged us, not only cf_clearance hosts.
                if (challenged || merged.contains("cf_clearance=")) {
                    String ua = WebViewHelper.browserUserAgent(HViewerApplication.mContext);
                    if (ua != null) builder.header("User-Agent", ua);
                }
                request = builder.build();
            }
            Response response = chain.proceed(request);
            try {
                java.util.List<String> setCookies = response.headers("Set-Cookie");
                if (!setCookies.isEmpty()) {
                    CookieManager cm = CookieManager.getInstance();
                    for (String sc : setCookies) cm.setCookie(request.url().toString(), sc);
                    scheduleCookieFlush();
                }
            } catch (Throwable ignored) {
            }
            return response;
        };
    }

    public static DownloadUtil getDownloadUtil(){
        if(downloadUtil==null){
            downloadUtil = new DownloadUtil(mClient);
        }
        return downloadUtil;
    }

    private static void applyHeaders(Request.Builder builder, List<Pair<String, String>> headers) {
        if (headers == null) return;
        String mergedCookie = null;
        for (Pair<String, String> header : headers) {
            if (header == null || header.first == null || header.second == null) continue;
            String name = header.first.trim();
            String value = header.second.trim();
            if (name.isEmpty()) continue;
            if ("cookie".equalsIgnoreCase(name)) {
                mergedCookie = mergeCookies(mergedCookie, value);
            } else {
                builder.header(name, value);
            }
        }
        if (mergedCookie != null && !mergedCookie.isEmpty()) {
            builder.header("Cookie", mergedCookie);
        }
    }

    public static MediaType getContentType(String url, List<Pair<String, String>> headers) {
        Response response = getResponseHeader(url, headers);
        if (response == null) return null;
        String ct = response.header("Content-Type");
        if (ct != null) {
            return MediaType.parse(ct);
        }
        return response.body() != null ? response.body().contentType() : null;
    }

    public static long getContentLength(String url, List<Pair<String, String>> headers) {
        Response response = getResponseHeader(url, headers);
        if (response == null) return 0;
        String cl = response.header("Content-Length");
        if (cl != null) {
            try {
                return Long.parseLong(cl.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        long len = response.body() != null ? response.body().contentLength() : -1;
        return len >= 0 ? len : 0;
    }

    public static Response getResponseHeader(String url, List<Pair<String, String>> headers) {
        if (url == null || !url.startsWith("http")) {
            return null;
        }
        HRequestBuilder builder = new HRequestBuilder();
        applyHeaders(builder, headers);
        Response response = null;
        try {
            Request request = builder
                    .url(url)
                    .head()
                    .build();
            response = mClient.newCall(request).execute();
            return response;
        } catch (IOException | IllegalArgumentException e) {
            AppLog.error("HViewerHttpClient", "getResponseHeader", e);
            return null;
        } finally {
            if (response != null) {
                response.close();
            }
        }
    }

    public static Object get(String url, List<Pair<String, String>> headers) {
        if (url == null || !url.startsWith("http")) {
            Logger.d("HViewerHttpClient", "bad url = " + AppLog.safeUrl(url));
            return null;
        }
        if (HViewerApplication.isNetworkAvailable()) {
            HRequestBuilder builder = new HRequestBuilder();
            applyHeaders(builder, headers);
            try {
                Request request = builder
                        .url(url)
                        .build();
                try (Response response = mClient.newCall(request).execute()) {
                    ResponseBody rb = response.body();
                    if (rb == null) return null;
                    String contentType = response.header("Content-Type");
                    if (contentType != null && contentType.contains("image")) {
                        return BitmapDrawable.createFromStream(rb.byteStream(), null);
                    }
                    byte[] b = rb.bytes();
                    String charset = (contentType != null && contentType.contains("charset"))
                            ? matchCharset(contentType)
                            : getCharsetFromBytes(b);
                    return decodeString(b, charset);
                }
            } catch (IOException | IllegalArgumentException e) {
                AppLog.error("HViewerHttpClient", "get", e);
            }
        }
        return null;
    }

    public static void get(String url, List<Pair<String, String>> headers, final OnResponseListener callback) {
        get(url, headers, false, null, callback);
    }

    public static void get(String url, List<Pair<String, String>> headers, boolean post, final OnResponseListener callback) {
        getCall(url, headers, post, callback);
    }

    // Same as get(), but returns the OkHttp Call so callers can cancel it
    // (multi-source search: new query / per-site timeout). Null if not started.
    public static Call getCall(String url, List<Pair<String, String>> headers, boolean post, final OnResponseListener callback) {
        if (!post)
            return get(url, headers, false, null, callback);
        else {
            String jsonParam = Site.getJsonParams(url, 0, "", null);
            String targetUrl = url;
            String params;
            if (jsonParam != null) {
                params = jsonParam;
                targetUrl = url.replaceFirst("\\{json:.*\\}", "");
            } else {
                int q = (url != null) ? url.indexOf('?') : -1;
                params = (q >= 0 && q + 1 < url.length()) ? url.substring(q + 1) : "";
            }
            return postCall(targetUrl, params, (jsonParam != null), headers, callback);
        }
    }

    public static Call get(String url, List<Pair<String, String>> headers, boolean post, RequestBody body, final OnResponseListener callback) {
        if (url == null || !url.startsWith("http")) {
            Logger.d("HViewerHttpClient", "bad url = " + AppLog.safeUrl(url));
            if (callback != null) callback.onFailure(new HttpError(HttpError.ERROR_WRONG_URL));
            return null;
        }
        if (HViewerApplication.isNetworkAvailable()) {
            try {
                HRequestBuilder builder = new HRequestBuilder();
                applyHeaders(builder, headers);
                if (post)
                    builder.post(body);
                builder.url(url);
                Request request = builder.build();
                Call call = mClient.newCall(request);
                call.enqueue(new HCallback() {
                    @Override
                    void onFailure(IOException e) {
                        if (callback != null) callback.onFailure(new HttpError(HttpError.ERROR_NETWORK));
                    }

                    @Override
                    void onHttpError(HttpError error) {
                        if (callback != null) callback.onFailure(error);
                    }

                    @Override
                    void onResponse(String contentType, Object body) {
                        if (callback != null) callback.onSuccess(contentType, body);
                    }

                    @Override
                    void onHeaders(Headers headers) {
                        if (callback != null) callback.onResponseHeaders(headers);
                    }
                });
                return call;
            } catch (IllegalArgumentException e) {
                if (callback != null) callback.onFailure(new HttpError(HttpError.ERROR_NETWORK));
                return null;
            }
        } else {
            if (callback != null) callback.onFailure(new HttpError(HttpError.ERROR_NETWORK));
            return null;
        }
    }

    public static void postFile(String url, File file){
        RequestBody body = RequestBody.create(STEAM, file);

        MultipartBody.Builder builder = new MultipartBody.Builder().setType(STEAM);
    }

    public static void post(String url, String params, boolean isPostJson, List<Pair<String, String>> headers, final OnResponseListener callback) {
        postCall(url, params, isPostJson, headers, callback);
    }

    public static Call postCall(String url, String params, boolean isPostJson, List<Pair<String, String>> headers, final OnResponseListener callback) {
        RequestBody requestBody;
        if (isPostJson) {
            requestBody = RequestBody.create(JSON, params != null ? params : "");
        } else {
            FormBody.Builder formBody = new FormBody.Builder();
            if (params != null && !params.isEmpty()) {
                String trimmed = params.startsWith("?") ? params.substring(1) : params;
                if (!trimmed.isEmpty()) {
                    for (String paramString : trimmed.split("&")) {
                        if (paramString.isEmpty()) continue;
                        int eq = paramString.indexOf('=');
                        if (eq > 0) {
                            formBody.add(paramString.substring(0, eq), paramString.substring(eq + 1));
                        }
                    }
                }
            }
            requestBody = formBody.build();
        }
        return get(url, headers, true, requestBody, callback);
    }

    private static String getCharsetFromBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "utf-8";
        int headLen = Math.min(bytes.length, 4096);
        String head = new String(bytes, 0, headLen, StandardCharsets.ISO_8859_1);
        Matcher m = META_CHARSET_PATTERN.matcher(head);
        if (m.find() && m.groupCount() > 0) {
            return m.group(1);
        }
        if (bytes.length > headLen) {
            int extLen = Math.min(bytes.length, 16384);
            String ext = new String(bytes, 0, extLen, StandardCharsets.ISO_8859_1);
            Matcher m2 = META_CHARSET_PATTERN.matcher(ext);
            if (m2.find() && m2.groupCount() > 0) {
                return m2.group(1);
            }
        }
        return "utf-8";
    }

    private static String decodeString(byte[] bytes, String charset) {
        if (bytes == null) return "";
        if (charset != null && !charset.isEmpty()) {
            try {
                return new String(bytes, charset);
            } catch (UnsupportedEncodingException ignored) {
            }
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * 获得字符集
     */
    public static String getCharset(String html) {
        if (html == null || html.isEmpty()) return "utf-8";
        String prefix = html.length() > 16384 ? html.substring(0, 16384) : html;
        Matcher m = META_CHARSET_PATTERN.matcher(prefix);
        if (m.find() && m.groupCount() > 0) {
            return m.group(1);
        }
        if (html.length() > 16384 && html.contains("<meta")) {
            Document doc = Jsoup.parse(html);
            Elements eles = doc.select("meta[http-equiv=Content-Type],meta[charset]");
            Iterator<Element> itor = eles.iterator();
            while (itor.hasNext())
                return matchCharset(itor.next().toString());
        }
        return "utf-8";
    }

    /**
     * 获得页面字符
     */
    public static String matchCharset(String content) {
        String chs = "utf-8";
        if (content == null || content.isEmpty()) return chs;
        Matcher m = CHARSET_PATTERN.matcher(content);
        if (m.find() && m.groupCount() > 0)
            return m.group(1);
        return chs;
    }

    public static boolean isCloudflareChallenge(int code, Response response, String body) {
        if (code != 403 && code != 503 && code != 429) return false;
        if (response != null) {
            String mitigated = response.header("cf-mitigated");
            if (mitigated != null && mitigated.toLowerCase(java.util.Locale.ROOT).contains("challenge")) {
                return true;
            }
        }
        if (body == null || body.isEmpty()) return false;
        return body.contains("Just a moment...")
                || body.contains("cf-turnstile")
                || body.contains("challenge-platform")
                || body.contains("__cf_chl_")
                || body.contains("Attention Required! | Cloudflare")
                // Generic JS browser-check pages (e.g. Zerochan): a tiny
                // 503 page that sets a cookie via script then refreshes.
                || body.contains("Checking browser...")
                || body.contains("checking your browser")
                || body.contains("Please enable JavaScript and cookies")
                || body.contains("Crawlers are not permitted");
    }

    public interface OnResponseListener {
        void onSuccess(String contentType, Object result);

        void onFailure(HttpError error);

        // Optional: response headers, delivered on the UI thread before
        // onSuccess. Default no-op so existing callers are unaffected.
        default void onResponseHeaders(Headers headers) {
        }
    }

    // UI Thread Handler
    public static abstract class HCallback implements Callback {
        abstract void onFailure(IOException e);

        void onHttpError(HttpError error) {
            onFailure(new IOException(error != null ? error.getErrorString() : "HTTP error"));
        }

        abstract void onResponse(String contentType, Object body);

        void onHeaders(Headers headers) {
        }

        @Override
        public void onFailure(Call call, final IOException e) {
            AppLog.error("HViewerHttpClient", "onFailure", e);
            mHandler.post(() -> onFailure(e));
        }

        @Override
        public void onResponse(Call call, Response response) {
            try (Response res = response) {
                final Headers headers = res.headers();
                mHandler.post(() -> onHeaders(headers));
                final String contentType = res.header("Content-Type");
                final Object body;
                if (contentType != null && contentType.contains("image")) {
                    body = null;
                } else {
                    ResponseBody rb = res.body();
                    if (rb == null) {
                        mHandler.post(() -> onFailure(new IOException("Empty response body")));
                        return;
                    }
                    byte[] b = rb.bytes();
                    String charset = (contentType != null && contentType.contains("charset"))
                            ? matchCharset(contentType)
                            : getCharsetFromBytes(b);
                    String text = decodeString(b, charset);
                    if (isCloudflareChallenge(res.code(), res, text)) {
                        final String challengeUrl = res.request().url().toString();
                        markChallengedOrigin(challengeUrl);
                        mHandler.post(() -> onHttpError(HttpError.cloudflare(challengeUrl)));
                        return;
                    }
                    body = text;
                }
                if (res.isSuccessful()) {
                    clearChallengeLaunches(res.request().url().toString());
                }
                mHandler.post(() -> onResponse(contentType, body));
            } catch (IOException e) {
                AppLog.error("HViewerHttpClient", "onResponse", e);
                mHandler.post(() -> onFailure(e));
            } catch (Throwable t) {
                AppLog.error("HViewerHttpClient", "onResponse", t);
                mHandler.post(() -> onFailure(new IOException(t)));
            }
        }
    }

    // Pre-define error code
    public static class HttpError {
        // Error code constants
        public static final int ERROR_UNKNOWN = 1000;  //未知错误
        public static final int ERROR_JSON = 1001;  //JSON解析错误
        public static final int ERROR_NETWORK = 1009;  //网络错误
        public static final int ERROR_WRONG_URL = 1011;  //URL格式错误
        public static final int ERROR_CLOUDFLARE = 1012; //Cloudflare 安全验证

        private int errorCode;
        private String errorString = "";
        public String challengeUrl = null;

        public static HttpError cloudflare(String url) {
            HttpError err = new HttpError(ERROR_CLOUDFLARE);
            err.challengeUrl = url;
            return err;
        }

        public HttpError(int errorCode) {
            this.errorCode = errorCode;
            switch (errorCode) {
                case ERROR_UNKNOWN:
                    errorString = "未知错误";
                    break;
                case ERROR_JSON:
                    errorString = "JSON解析错误";
                    break;
                case ERROR_NETWORK:
                    errorString = "网络错误，请重试";
                    break;
                case ERROR_WRONG_URL:
                    errorString = "URL格式错误";
                    break;
                case ERROR_CLOUDFLARE:
                    errorString = "触发站点安全验证（Cloudflare），请完成验证";
                    break;
                default:
                    errorString = "未定义的错误码";
                    break;
            }
        }

        public int getErrorCode() {
            return this.errorCode;
        }

        public String getErrorString() {
            return this.errorString;
        }

        @Override
        public String toString() {
            return errorCode + " : " + errorString;
        }
    }
}
