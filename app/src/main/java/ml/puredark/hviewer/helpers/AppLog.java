package ml.puredark.hviewer.helpers;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import ml.puredark.hviewer.BuildConfig;
import ml.puredark.hviewer.HViewerApplication;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Detailed in-app diagnostic log + one-tap upload.
 *
 * Endpoint is hardcoded to the owner's Cloudflare Worker; the upload token
 * comes from BuildConfig (CI secret), never from source. Everything written
 * or uploaded here is sanitized (see sanitize/safeUrl): no Cookie or
 * Authorization values, no token/key/password in JSON, header, query or
 * path-segment form, no subscription links / node URIs / keys.
 */
public final class AppLog {
    public static final String UPLOAD_URL = "https://logs.cilin.dpdns.org/upload";
    private static final int MAX_FILE = 1024 * 1024;
    private static final int MAX_FAILURE_HOSTS = 64;
    private static final int MAX_LOG_QUEUE = 512;
    private static final long FLUSH_TIMEOUT_MS = 800L;
    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Queued log write; error lines survive queue overflow, flush always runs. */
    private static final class LogTask implements Runnable {
        final boolean error;
        final boolean flush;
        private final Runnable body;

        LogTask(boolean error, boolean flush, Runnable body) {
            this.error = error;
            this.flush = flush;
            this.body = body;
        }

        @Override public void run() { body.run(); }
    }

    private static final ThreadPoolExecutor LOG_WRITER = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(MAX_LOG_QUEUE),
            r -> {
                Thread t = new Thread(r, "app-log-writer");
                t.setDaemon(true);
                return t;
            },
            // Queue full: evict the oldest non-error line first so failures
            // (the lines worth uploading) are the last to be dropped. A
            // non-error line arriving at an all-error queue is itself dropped;
            // flush markers evict anything, they must run for crash/upload.
            (r, executor) -> {
                if (executor.isShutdown()) return;
                java.util.Queue<Runnable> queue = executor.getQueue();
                boolean incomingError = r instanceof LogTask && ((LogTask) r).error;
                boolean incomingFlush = r instanceof LogTask && ((LogTask) r).flush;
                Runnable evict = null;
                synchronized (queue) {
                    for (Runnable q : queue) {
                        if (q instanceof LogTask && !((LogTask) q).error && !((LogTask) q).flush) {
                            evict = q;
                            break;
                        }
                    }
                    if (evict == null && (incomingError || incomingFlush)) {
                        for (Runnable q : queue) {
                            if (q instanceof LogTask && !((LogTask) q).flush) {
                                evict = q;
                                break;
                            }
                        }
                    }
                    if (evict != null) {
                        queue.remove(evict);
                        queue.offer(r);
                    }
                }
                // else: drop the incoming non-error line, keep queued errors
            });
    private static Context appContext;
    private static WeakReference<Activity> currentActivityRef;
    private static long lastPromptAt = 0;
    private static final Deque<Long> failureTimes = new ArrayDeque<>();
    private static final Map<String, Integer> failureHosts = new LinkedHashMap<String, Integer>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Integer> eldest) {
            return size() > MAX_FAILURE_HOSTS;
        }
    };
    private static final java.util.concurrent.atomic.AtomicBoolean UPLOADING =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static volatile OkHttpClient uploadClient;

    private static final ThreadLocal<SimpleDateFormat> LINE_DATE_FORMAT = new ThreadLocal<SimpleDateFormat>() {
        @Override
        protected SimpleDateFormat initialValue() {
            return new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);
        }
    };

    // Sensitive key names, incl. prefixed forms (access_token, x-api-key,
    // X-Amz-Signature). Alternation is longest-first where it matters.
    private static final String SENSITIVE_KEY =
            "(?:[A-Za-z0-9]{1,24}[_-]){0,4}(?:set-cookie|cookie|proxy-authorization|authorization"
            + "|access[_-]?token|refresh[_-]?token|id[_-]?token|auth[_-]?token|csrf[_-]?token"
            + "|token|password|passwd|pwd|secret|api[_-]?key|apikey|accesskey"
            + "|private[_-]?key|preshared[_-]?key|public[_-]?key|privatekey|publickey|presharedkey"
            + "|jsessionid|sessionid|session|credential|credentials|signature|sig|auth|key)";
    private static final Pattern[] REDACT = {
            // node URIs carry uuid/password in the authority
            Pattern.compile("(?i)\\b(vless|vmess|trojan|ssr|ss|hysteria2|hysteria|tuic)://\\S+"),
            // Authorization: Bearer/Basic <value> (value is the 2nd word)
            Pattern.compile("(?i)\\b(Bearer|Basic)\\s+[A-Za-z0-9._~+/=-]{8,}"),
            // unquoted Cookie/Set-Cookie header MUST run before SENSITIVE_KEY so
            // multi-pair headers (`Cookie: a=1; cf_clearance=...`) are redacted to EOL,
            // while JSON `"cookie": "..."` (leading quote) falls through to the quoted rule.
            Pattern.compile("(?i)(?<![A-Za-z0-9_-])((?:set-)?cookie\\s*[:=]\\s*)(?!\\\\?[\"'])(?!\\*\\*\\*)[^\\r\\n]+"),
            // JSON ("cookie": "...", 'token':'...', \"key\": \"...\") and
            // plain key=value / key: value forms; quoted values consumed whole
            Pattern.compile("(?i)(?<![A-Za-z0-9_-])(\\\\?[\"']?" + SENSITIVE_KEY
                    + "\\\\?[\"']?\\s*[:=]\\s*)"
                    + "(?:\\\\?\"(?:\\\\.|[^\"\\\\])*\\\\?\"|\\\\?'(?:\\\\.|[^'\\\\])*\\\\?'"
                    + "|[^\\s,;}&\\]]+)"),
            // JWT
            Pattern.compile("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}"),
            // UUID (VLESS uuid, device/request ids)
            Pattern.compile("(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b"),
            // hidden form fields carrying long csrf/session values
            Pattern.compile("(?i)(value\\s*=\\s*\")[A-Za-z0-9._~%+/=-]{24,}(\")"),
            Pattern.compile("(?i)(value\\s*=\\s*')[A-Za-z0-9._~%+/=-]{24,}(')"),
            // userinfo in non-http(s) URLs (http(s) handled by redactUrl)
            Pattern.compile("(?i)(://)[^/@\\s:]+:[^/@\\s]+@"),
    };
    private static final String[] REDACT_REPLACEMENT = {
            "$1://***", "$1 ***", "$1***", "$1***", "***", "***",
            "$1***$2", "$1***$2", "$1***@",
    };
    private static final Pattern URL_IN_TEXT =
            Pattern.compile("(?i)https?://[^\\s\"'<>\\\\\\])}]+");
    private static final java.util.Set<String> SENSITIVE_SEGMENTS = new java.util.HashSet<>(
            Arrays.asList("token", "auth", "key", "session", "sig", "sign", "signature",
                    "sub", "subscribe", "secret", "password", "credential", "credentials",
                    "private", "reset", "verify", "invite", "download-token"));

    private AppLog() {}

    private static OkHttpClient getUploadClient() {
        OkHttpClient c = uploadClient;
        if (c == null) {
            synchronized (AppLog.class) {
                c = uploadClient;
                if (c == null) {
                    c = new OkHttpClient.Builder()
                            .connectTimeout(20, TimeUnit.SECONDS)
                            .readTimeout(30, TimeUnit.SECONDS)
                            .build();
                    uploadClient = c;
                }
            }
        }
        return c;
    }

    public static void init(Application app) {
        appContext = app.getApplicationContext();
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) { currentActivityRef = new WeakReference<>(a); }
            @Override public void onActivityPaused(Activity a) {
                if (currentActivityRef != null && currentActivityRef.get() == a) currentActivityRef.clear();
            }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {
                if (currentActivityRef != null && currentActivityRef.get() == a) currentActivityRef.clear();
            }
        });
        append("app", "start version=" + HViewerApplication.getVersionName()
                + " device=" + Build.MANUFACTURER + " " + Build.MODEL
                + " android=" + Build.VERSION.RELEASE + " sdk=" + Build.VERSION.SDK_INT
                + " network=" + networkSummary());
    }

    public static String sanitize(String s) {
        if (s == null) return "";
        String out = s;
        // URLs first: userinfo/fragment stripped, sensitive query params and
        // token-like path segments redacted, ordinary params kept for diagnosis
        java.util.regex.Matcher m = URL_IN_TEXT.matcher(out);
        StringBuffer buf = null;
        while (m.find()) {
            if (buf == null) buf = new StringBuffer(out.length());
            String token = m.group();
            int end = token.length();
            while (end > 0 && ".,;:".indexOf(token.charAt(end - 1)) >= 0) end--;
            String replacement = redactUrl(token.substring(0, end), false)
                    + token.substring(end);
            m.appendReplacement(buf, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        if (buf != null) {
            m.appendTail(buf);
            out = buf.toString();
        }
        for (int i = 0; i < REDACT.length; i++) {
            out = REDACT[i].matcher(out).replaceAll(REDACT_REPLACEMENT[i]);
        }
        return out;
    }

    /**
     * URL reduced to scheme://host/path: query and fragment dropped (may
     * carry tokens), userinfo stripped, token-like path segments redacted.
     */
    public static String safeUrl(String url) {
        if (url == null) return "";
        return sanitize(redactUrl(url.trim(), true));
    }

    private static String redactUrl(String url, boolean dropQuery) {
        int hash = url.indexOf('#');
        if (hash >= 0) url = url.substring(0, hash);
        String query = null;
        int q = url.indexOf('?');
        if (q >= 0) {
            query = url.substring(q + 1);
            url = url.substring(0, q);
        }
        int schemeEnd = url.indexOf("://");
        String prefix = "";
        String rest = url;
        if (schemeEnd >= 0) {
            prefix = url.substring(0, schemeEnd + 3);
            rest = url.substring(schemeEnd + 3);
            int slash = rest.indexOf('/');
            String authority = slash >= 0 ? rest.substring(0, slash) : rest;
            int at = authority.lastIndexOf('@');
            if (at >= 0) {
                authority = "***@" + authority.substring(at + 1);
                rest = authority + (slash >= 0 ? rest.substring(slash) : "");
            }
        }
        int pathStart = rest.indexOf('/');
        String authority = pathStart >= 0 ? rest.substring(0, pathStart) : rest;
        String path = pathStart >= 0 ? rest.substring(pathStart) : "";
        StringBuilder sb = new StringBuilder(url.length());
        sb.append(prefix).append(authority);
        String prev = "";
        String[] segments = path.split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            String segment = segments[i];
            if (i == 0 && segment.isEmpty()) continue; // leading slash re-added below
            sb.append('/');
            if (segment.isEmpty()) continue;
            if (SENSITIVE_SEGMENTS.contains(prev.toLowerCase(Locale.US))
                    || isTokenLikeSegment(segment)) {
                sb.append(redactSegmentKeepExtension(segment));
            } else {
                sb.append(segment);
            }
            prev = segment;
        }
        if (query != null && !dropQuery && !query.isEmpty()) {
            sb.append('?');
            String[] params = query.split("&", -1);
            for (int i = 0; i < params.length; i++) {
                if (i > 0) sb.append('&');
                String param = params[i];
                int eq = param.indexOf('=');
                if (eq < 0) {
                    sb.append(param);
                    continue;
                }
                String name = param.substring(0, eq);
                String value = param.substring(eq + 1);
                if (isSensitiveParam(name) || isTokenLikeValue(value)) {
                    sb.append(name).append("=***");
                } else {
                    sb.append(param);
                }
            }
        }
        return sb.toString();
    }

    private static boolean isSensitiveParam(String name) {
        String n = name.toLowerCase(Locale.US);
        return n.equals("sub") || n.equals("sign") || n.equals("expires")
                || n.contains("token") || n.contains("key") || n.contains("secret")
                || n.contains("sig") || n.contains("auth") || n.contains("session")
                || n.contains("password") || n.contains("credential")
                || n.contains("cookie");
    }

    /** Long mixed-case/digit path segment: a token or hash, not a slug. */
    private static boolean isTokenLikeSegment(String segment) {
        String stem = segment;
        int dot = stem.lastIndexOf('.');
        if (dot > 0 && stem.length() - dot <= 6) stem = stem.substring(0, dot);
        if (stem.length() < 28) return false;
        boolean digit = false, upper = false, lower = false, hex = true;
        int hyphens = 0;
        for (int i = 0; i < stem.length(); i++) {
            char c = stem.charAt(i);
            if (c >= '0' && c <= '9') digit = true;
            else if (c >= 'A' && c <= 'F') { upper = true; }
            else if (c >= 'G' && c <= 'Z') { upper = true; hex = false; }
            else if (c >= 'a' && c <= 'f') { lower = true; }
            else if (c >= 'g' && c <= 'z') { lower = true; hex = false; }
            else if (c == '-') { hyphens++; hex = false; }
            else if (c == '_' || c == '.' || c == '%' || c == '+' || c == '~') hex = false;
            else return false;
        }
        if (hex && digit && (upper || lower)) return true; // >=28 hex chars
        // base64url-ish token; lowercase hyphenated slugs stay readable
        return digit && upper && lower && hyphens <= 2;
    }

    private static String redactSegmentKeepExtension(String segment) {
        int dot = segment.lastIndexOf('.');
        if (dot > 0 && segment.length() - dot <= 6) {
            return "***" + segment.substring(dot);
        }
        return "***";
    }

    private static boolean isTokenLikeValue(String value) {
        if (value.length() < 48) return false;
        boolean digit = false, upper = false, lower = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') digit = true;
            else if (c >= 'A' && c <= 'Z') upper = true;
            else if (c >= 'a' && c <= 'z') lower = true;
            else if (c != '-' && c != '_' && c != '.' && c != '%' && c != '+' && c != '~'
                    && c != '=') return false;
        }
        return digit && upper && lower;
    }

    private static void writeLineSync(Context ctx, long timestampMs, String tag, String message) {
        if (ctx == null) return;
        try {
            SimpleDateFormat sdf = LINE_DATE_FORMAT.get();
            String ts = sdf != null ? sdf.format(new Date(timestampMs)) : "";
            String line = ts + " [" + tag + "] " + sanitize(message) + "\n";
            synchronized (LOCK) {
                File f = new File(ctx.getFilesDir(), "app.log");
                if (f.exists() && f.length() > MAX_FILE) {
                    File old = new File(ctx.getFilesDir(), "app.log.1");
                    //noinspection ResultOfMethodCallIgnored
                    old.delete();
                    //noinspection ResultOfMethodCallIgnored
                    f.renameTo(old);
                }
                try (FileOutputStream fos = new FileOutputStream(f, true)) {
                    fos.write(line.getBytes(StandardCharsets.UTF_8));
                }
            }
        } catch (Throwable ignored) {}
    }

    public static void append(String tag, String message) {
        append(tag, message, isErrorLine(tag, message));
    }

    private static void append(String tag, String message, boolean error) {
        final Context ctx = appContext;
        if (ctx == null) return;
        final long now = System.currentTimeMillis();
        try {
            LOG_WRITER.execute(new LogTask(error, false,
                    () -> writeLineSync(ctx, now, tag, message)));
        } catch (Throwable ignored) {}
    }

    /** Error lines win queue overflow; see LOG_WRITER rejection handler. */
    private static boolean isErrorLine(String tag, String message) {
        if (tag != null && (tag.equals("crash") || tag.equals("error"))) return true;
        if (message == null) return false;
        return message.contains("FAIL") || message.contains("-> 4")
                || message.contains("-> 5") || message.contains("Exception")
                || message.contains("Error") || message.contains("failed")
                || message.contains("失败");
    }

    /**
     * Replacement for printStackTrace(): message + exception + top frames
     * (and causes) into app.log, sanitized on write like every line.
     */
    public static void error(String tag, String message, Throwable e) {
        StringBuilder sb = new StringBuilder();
        if (message != null && !message.isEmpty()) sb.append(message).append(" | ");
        if (e == null) {
            sb.append("(no exception)");
        } else {
            Throwable cur = e;
            for (int depth = 0; cur != null && depth < 3; depth++) {
                if (depth > 0) sb.append("\n  caused by: ");
                sb.append(cur);
                StackTraceElement[] frames = cur.getStackTrace();
                int limit = depth == 0 ? 8 : 4;
                for (int i = 0; i < Math.min(limit, frames.length); i++) {
                    sb.append("\n  at ").append(frames[i]);
                }
                if (frames.length > limit) {
                    sb.append("\n  ... ").append(frames.length - limit).append(" more");
                }
                cur = cur.getCause() == cur ? null : cur.getCause();
            }
        }
        append(tag, sb.toString(), true);
    }

    /** Drains queued async log writes up to FLUSH_TIMEOUT_MS (for crash / log upload). */
    public static void flushSync() {
        try {
            // execute() not submit(): submit wraps in FutureTask, hiding the
            // LogTask flush flag from the rejection handler
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            LOG_WRITER.execute(new LogTask(true, true, done::countDown));
            done.await(FLUSH_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable ignored) {
        }
    }

    /** OkHttp interceptor: one line per request, failures feed the prompt. */
    public static Interceptor httpInterceptor(final String kind) {
        return chain -> {
            Request req = chain.request();
            long t0 = System.currentTimeMillis();
            try {
                Response resp = chain.proceed(req);
                long ms = System.currentTimeMillis() - t0;
                String len = resp.header("Content-Length");
                String type = resp.header("Content-Type");
                String snippet = "";
                if (resp.code() >= 400 && type != null && !type.contains("image")) {
                    try {
                        String peek = sanitize(resp.peekBody(512).string())
                                .replaceAll("\\s+", " ").trim();
                        if (!peek.isEmpty()) {
                            snippet = " body=" + peek.substring(0, Math.min(200, peek.length()));
                        }
                    } catch (Throwable ignored) {
                    }
                }
                // One line per request; fast successful images are the one
                // flood source, so only failures/slow ones are kept for img
                boolean keep = !("img".equals(kind) && resp.code() < 400 && ms < 3000);
                if (keep) {
                    append(kind, req.method() + " " + safeUrl(req.url().toString())
                            + " -> " + resp.code() + " " + ms + "ms"
                            + (len != null ? " len=" + len : "")
                            + (type != null ? " type=" + type.split(";")[0] : "")
                            + snippet);
                }
                if (resp.code() >= 400) {
                    noteFailure(kind, req.url().host(), "HTTP " + resp.code());
                }
                return resp;
            } catch (IOException e) {
                long ms = System.currentTimeMillis() - t0;
                append(kind, req.method() + " " + safeUrl(req.url().toString())
                        + " -> FAIL " + ms + "ms " + e.getClass().getSimpleName()
                        + ": " + e.getMessage());
                noteFailure(kind, req.url().host(),
                        e.getClass().getSimpleName() + ": " + e.getMessage());
                throw e;
            }
        };
    }

    // ---- failure assessment + upload prompt ----

    public static void noteFailure(String kind, String host, String detail) {
        long now = System.currentTimeMillis();
        boolean prompt;
        synchronized (failureTimes) {
            while (!failureTimes.isEmpty() && now - failureTimes.peekFirst() > 60_000) {
                failureTimes.pollFirst();
            }
            while (failureTimes.size() >= 64) {
                failureTimes.pollFirst();
            }
            failureTimes.addLast(now);
            if (host != null) failureHosts.merge(host, 1, Integer::sum);
            prompt = failureTimes.size() >= 5 && now - lastPromptAt > 10 * 60_000;
            if (prompt) lastPromptAt = now;
        }
        if (prompt) {
            MAIN.post(() -> showFailurePrompt(kind, detail));
        }
    }

    // ---- error prompt (failure / crash), with never-show opt-out ----

    public static boolean isErrorPromptMuted(Context ctx) {
        return ctx.getSharedPreferences("applog", Context.MODE_PRIVATE)
                .getBoolean("error_prompt_never", false);
    }

    public static void setErrorPromptMuted(Context ctx, boolean muted) {
        ctx.getSharedPreferences("applog", Context.MODE_PRIVATE)
                .edit().putBoolean("error_prompt_never", muted).apply();
    }

    private static void showFailurePrompt(String kind, String detail) {
        Activity a = currentActivityRef != null ? currentActivityRef.get() : null;
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (isErrorPromptMuted(a)) return;
        String assessment = assess();
        append("diag", "failure prompt kind=" + kind + " detail=" + detail + " | " + assessment);
        showErrorPrompt(a, "加载一直失败",
                assessment + "\n\n把详细日志发给开发者排查吗？日志已脱敏，不含 Cookie 和订阅链接。");
    }

    /** Crash prompt shown on next launch; respects the never-show opt-out. */
    public static void showCrashPrompt(Activity a) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        if (isErrorPromptMuted(a)) return;
        showErrorPrompt(a, "上次闪退了",
                assess() + "\n\n把详细日志（含闪退记录，已脱敏）发给开发者排查吗？");
    }

    private static void showErrorPrompt(final Activity a, final String title, String message) {
        try {
            ml.puredark.hviewer.ui.preferences.OpenUiSheet.showErrorReport(
                    a, title, message,
                    new ml.puredark.hviewer.ui.preferences.OpenUiSheet.ErrorReportCallback() {
                        @Override public void onUpload() {
                            upload(a, null);
                        }

                        @Override public void onIssue() {
                            // Upload first so the issue can carry the log code,
                            // then jump to the project's new-issue page.
                            upload(a, (ok, msg) -> openIssuePage(a, title, ok ? msg : null));
                        }

                        @Override public void onNeverShow() {
                            setErrorPromptMuted(a, true);
                            toast(a, "已关闭出错提示，可在设置→诊断里重新打开");
                        }
                    });
        } catch (Throwable ignored) {}
    }

    private static void openIssuePage(Activity a, String title, String uploadMsg) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return;
        try {
            StringBuilder body = new StringBuilder();
            body.append("## 问题描述\n\n（在这里写发生了什么）\n\n");
            body.append("## 环境\n\n- 版本：").append(HViewerApplication.getVersionName())
                    .append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
            body.append("- 设备：").append(Build.MANUFACTURER).append(" ")
                    .append(Build.MODEL).append("，Android ")
                    .append(Build.VERSION.RELEASE).append("\n");
            body.append("- ").append(assess().replace("\n", "\n- ")).append("\n");
            if (uploadMsg != null) body.append("- ").append(uploadMsg).append("\n");
            String url = "https://github.com/Kailian5922/H-Viewer/issues/new?title="
                    + android.net.Uri.encode("[反馈] " + title)
                    + "&body=" + android.net.Uri.encode(body.toString());
            a.startActivity(new android.content.Intent(
                    android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Throwable e) {
            toast(a, "打不开 GitHub，请检查浏览器");
        }
    }

    private static void closeQuietly(java.io.Closeable c) {
        if (c == null) return;
        try { c.close(); } catch (Throwable ignored) {}
    }

    /** Quick network/software assessment shown before uploading. */
    public static String assess() {
        StringBuilder sb = new StringBuilder();
        sb.append("网络：").append(networkSummary());
        try {
            ml.puredark.hviewer.warp.WarpManager warp =
                    ml.puredark.hviewer.warp.WarpManager.get(appContext);
            ml.puredark.hviewer.vless.VlessManager vless =
                    ml.puredark.hviewer.vless.VlessManager.get(appContext);
            sb.append("\n代理：WARP=").append(warp.getState())
                    .append(" VLESS=").append(vless.getState());
            if (warp.getState().name().equals("OFF") && vless.getState().name().equals("OFF")) {
                sb.append("（都没开，国外站可能直连不上）");
            }
        } catch (Throwable ignored) {}
        synchronized (failureTimes) {
            if (!failureHosts.isEmpty()) {
                List<Map.Entry<String, Integer>> top = new ArrayList<>(failureHosts.entrySet());
                top.sort((x, y) -> y.getValue() - x.getValue());
                sb.append("\n失败最多：");
                for (int i = 0; i < Math.min(3, top.size()); i++) {
                    if (i > 0) sb.append("、");
                    sb.append(top.get(i).getKey()).append(" ×").append(top.get(i).getValue());
                }
            }
        }
        return sb.toString();
    }

    public static String networkSummary() {
        try {
            if (appContext == null) return "未知";
            ConnectivityManager cm = (ConnectivityManager)
                    appContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "未知";
            Network n = cm.getActiveNetwork();
            if (n == null) return "无网络";
            NetworkCapabilities cap = cm.getNetworkCapabilities(n);
            if (cap == null) return "未知";
            String type = cap.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                    : cap.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "移动数据"
                    : cap.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ? "有线" : "其他";
            boolean validated = cap.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            return type + (validated ? "（已联网）" : "（未验证联网）");
        } catch (Throwable e) {
            return "未知";
        }
    }

    // ---- bundle + upload ----

    public interface UploadCallback { void onResult(boolean ok, String message); }

    public static String buildBundle(Context ctx) {
        flushSync();
        StringBuilder sb = new StringBuilder();
        sb.append("=== H-Viewer log bundle ===\n");
        sb.append("time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(new Date())).append("\n");
        sb.append("version=").append(HViewerApplication.getVersionName())
                .append(" (").append(BuildConfig.VERSION_CODE).append(")\n");
        sb.append("device=").append(Build.MANUFACTURER).append(" ").append(Build.MODEL)
                .append(" android=").append(Build.VERSION.RELEASE)
                .append(" sdk=").append(Build.VERSION.SDK_INT).append("\n");
        sb.append(assess()).append("\n");
        // Rotated .1 tail + current file, so the pre-rotation stretch is
        // not lost. Sizes keep the whole bundle under the upload Worker's
        // 2M-char cap (app 960K + warp 192K + crash 144K + logcat 160K).
        // Every section is sanitized in appendSection: warp.log (Go core
        // output) and crash files are written outside AppLog, so upload-time
        // sanitization is their guarantee.
        appendSection(sb, "app.log.1", new File(ctx.getFilesDir(), "app.log.1"), 320 * 1024);
        appendSection(sb, "app.log", new File(ctx.getFilesDir(), "app.log"), 640 * 1024);
        appendSection(sb, "warp.log.1", new File(ctx.getFilesDir(), "warp.log.1"), 64 * 1024);
        appendSection(sb, "warp.log", new File(ctx.getFilesDir(), "warp.log"), 128 * 1024);
        // crash logs, newest 3
        File crashDir = ctx.getExternalFilesDir("crash");
        if (crashDir != null && crashDir.isDirectory()) {
            File[] files = crashDir.listFiles((d, name) -> name.endsWith(".log"));
            if (files != null) {
                Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
                for (int i = 0; i < Math.min(3, files.length); i++) {
                    appendSection(sb, "crash/" + files[i].getName(), files[i], 48 * 1024);
                }
            }
        }
        sb.append("\n=== logcat (own process, tail) ===\n");
        sb.append(sanitize(logcatTail()));
        return sb.toString();
    }

    private static void appendSection(StringBuilder sb, String name, File f, int maxBytes) {
        sb.append("\n=== ").append(name).append(" ===\n");
        if (f == null) { sb.append("(none)\n"); return; }
        byte[] buf;
        int off = 0;
        try {
            synchronized (LOCK) {
                if (!f.exists()) { sb.append("(none)\n"); return; }
                long len = f.length();
                long skip = Math.max(0, len - maxBytes);
                buf = new byte[(int) Math.min(len, maxBytes)];
                try (FileInputStream fis = new FileInputStream(f)) {
                    //noinspection ResultOfMethodCallIgnored
                    fis.skip(skip);
                    while (off < buf.length) {
                        int n = fis.read(buf, off, buf.length - off);
                        if (n < 0) break;
                        off += n;
                    }
                }
            }
            sb.append(sanitize(new String(buf, 0, off, StandardCharsets.UTF_8)));
        } catch (Throwable e) {
            sb.append("(read failed: ").append(e.getMessage()).append(")\n");
        }
    }

    private static String logcatTail() {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(
                    new String[]{"logcat", "-d", "-t", "600", "--pid=" + android.os.Process.myPid()});
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            java.io.InputStream in = p.getInputStream();
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 160 * 1024) break;
            }
            return out.toString("UTF-8");
        } catch (Throwable e) {
            return "(logcat unavailable: " + e.getMessage() + ")";
        } finally {
            if (p != null) {
                closeQuietly(p.getInputStream());
                closeQuietly(p.getErrorStream());
                closeQuietly(p.getOutputStream());
                p.destroyForcibly();
                try { p.waitFor(); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
        }
    }

    /** One-tap upload; toast + optional callback with the log code. */
    public static void upload(Context ctx, UploadCallback cb) {
        if (ctx == null) return;
        final Context app = ctx.getApplicationContext();
        if (!UPLOADING.compareAndSet(false, true)) {
            MAIN.post(() -> toast(app, "日志正在发送中，请稍候…"));
            return;
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            toast(app, "正在发送日志…");
        } else {
            MAIN.post(() -> toast(app, "正在发送日志…"));
        }
        new Thread(() -> {
            boolean ok = false;
            String msg;
            try {
                String token = BuildConfig.LOG_UPLOAD_TOKEN;
                if (token == null || token.isEmpty()) {
                    msg = "此构建未配置日志上传";
                } else {
                    String bundle = buildBundle(app);
                    OkHttpClient client = getUploadClient();
                    Request req = new Request.Builder()
                            .url(UPLOAD_URL)
                            .header("x-log-token", token)
                            .post(RequestBody.create(bundle,
                                    MediaType.parse("text/plain; charset=utf-8")))
                            .build();
                    try (Response resp = client.newCall(req).execute()) {
                        String body = resp.body() != null ? resp.body().string() : "";
                        if (resp.isSuccessful()) {
                            String code = null;
                            try {
                                JsonElement el = JsonParser.parseString(body);
                                if (el != null && el.isJsonObject()) {
                                    JsonElement codeEl = el.getAsJsonObject().get("code");
                                    if (codeEl != null && !codeEl.isJsonNull()) {
                                        code = codeEl.getAsString();
                                    }
                                }
                            } catch (Throwable ignored) {
                            }
                            if (code == null || code.isEmpty()) code = "ok";
                            ok = true;
                            msg = "日志已发送，编号 " + code;
                            append("upload", "ok code=" + code);
                            app.getSharedPreferences("applog", Context.MODE_PRIVATE)
                                    .edit().putLong("last_upload_at", System.currentTimeMillis())
                                    .putString("last_upload_code", code).apply();
                        } else {
                            msg = "发送失败 HTTP " + resp.code();
                            append("upload", "fail http=" + resp.code());
                        }
                    }
                }
            } catch (Throwable e) {
                msg = "发送失败：" + e.getMessage();
                append("upload", "fail " + e);
            } finally {
                UPLOADING.set(false);
            }
            final boolean fok = ok;
            final String fmsg = msg;
            MAIN.post(() -> {
                toast(app, fmsg);
                if (cb != null) cb.onResult(fok, fmsg);
            });
        }, "log-upload").start();
    }

    private static void toast(Context ctx, String msg) {
        try {
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable ignored) {}
    }

    /** True if a crash log is newer than the last successful upload. */
    public static boolean hasUnuploadedCrash(Context ctx) {
        File dir = ctx.getExternalFilesDir("crash");
        if (dir == null || !dir.isDirectory()) return false;
        File[] files = dir.listFiles((d, name) -> name.endsWith(".log"));
        if (files == null || files.length == 0) return false;
        long newest = 0;
        for (File f : files) newest = Math.max(newest, f.lastModified());
        long uploaded = ctx.getSharedPreferences("applog", Context.MODE_PRIVATE)
                .getLong("last_upload_at", 0);
        long prompted = ctx.getSharedPreferences("applog", Context.MODE_PRIVATE)
                .getLong("crash_prompted_at", 0);
        return newest > uploaded && newest > prompted;
    }

    public static void markCrashPrompted(Context ctx) {
        ctx.getSharedPreferences("applog", Context.MODE_PRIVATE)
                .edit().putLong("crash_prompted_at", System.currentTimeMillis()).apply();
    }
}
