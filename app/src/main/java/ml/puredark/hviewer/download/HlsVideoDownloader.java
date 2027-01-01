package ml.puredark.hviewer.download;

import android.text.TextUtils;
import android.webkit.CookieManager;

import androidx.core.util.Pair;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.WebViewHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Generic HLS (.m3u8) video downloader supporting:
 * - Master playlists (auto-selects highest BANDWIDTH variant)
 * - Standard AES-128 segment decryption (#EXT-X-KEY:METHOD=AES-128,URI=...,IV=...)
 * - fMP4 init segments (#EXT-X-MAP:URI=...)
 * - Segment-level resume via .idx checkpoint + bounded retries
 * - Shared OkHttp pool/proxy (WARP/VLESS) + Referer + site headers + WebView cookies
 */
public class HlsVideoDownloader {

    public interface Listener {
        void onProgress(int percent, long downloadedBytes, long totalBytes, long speedBps);
        boolean isCancelled();
    }

    public static class HlsDownloadException extends Exception {
        public HlsDownloadException(String message) {
            super(message);
        }
    }

    private static final class Segment {
        final String url;
        final String keyUri; // null if unencrypted
        final byte[] iv;     // 16 bytes when keyUri != null
        final boolean isInitMap;

        Segment(String url, String keyUri, byte[] iv, boolean isInitMap) {
            this.url = url;
            this.keyUri = keyUri;
            this.iv = iv;
            this.isInitMap = isInitMap;
        }
    }

    private static final Pattern P_BANDWIDTH = Pattern.compile("BANDWIDTH=(\\d+)");
    private static final Pattern P_METHOD = Pattern.compile("METHOD=([^,\\s]+)");
    private static final Pattern P_URI = Pattern.compile("URI=\"([^\"]+)\"");
    private static final Pattern P_IV = Pattern.compile("IV=0[xX]([0-9a-fA-F]+)");

    // Failure-only request logging: segment successes would flood the log.
    private static okhttp3.Interceptor failureLogInterceptor(final String tag) {
        return chain -> {
            okhttp3.Request req = chain.request();
            long t0 = System.currentTimeMillis();
            try {
                okhttp3.Response resp = chain.proceed(req);
                if (resp.code() >= 400) {
                    ml.puredark.hviewer.helpers.AppLog.append(tag,
                            req.method() + " " + ml.puredark.hviewer.helpers.AppLog.safeUrl(req.url().toString())
                                    + " -> " + resp.code() + " "
                                    + (System.currentTimeMillis() - t0) + "ms");
                }
                return resp;
            } catch (IOException e) {
                ml.puredark.hviewer.helpers.AppLog.append(tag,
                        req.method() + " " + ml.puredark.hviewer.helpers.AppLog.safeUrl(req.url().toString())
                                + " -> FAIL " + (System.currentTimeMillis() - t0) + "ms "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                throw e;
            }
        };
    }

    private static final OkHttpClient SHARED_CLIENT = HViewerHttpClient.newSharedClientBuilder()
            .addInterceptor(failureLogInterceptor("hls"))
            .retryOnConnectionFailure(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build();

    private volatile Call activeCall;

    public void cancelActiveCall() {
        Call call = activeCall;
        if (call != null) {
            try {
                call.cancel();
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean isHlsUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        String lower = url.toLowerCase(Locale.ROOT);
        int q = lower.indexOf('?');
        String path = q >= 0 ? lower.substring(0, q) : lower;
        int hash = path.indexOf('#');
        if (hash >= 0) path = path.substring(0, hash);
        return path.endsWith(".m3u8") || lower.contains(".m3u8?");
    }

    public static boolean isHlsContentType(String contentType) {
        if (TextUtils.isEmpty(contentType)) return false;
        String lower = contentType.toLowerCase(Locale.ROOT);
        return lower.contains("mpegurl") || lower.contains("m3u8");
    }

    private static Request buildRequest(String url, String referer, List<Pair<String, String>> siteHeaders) {
        Request.Builder builder = new Request.Builder().url(url).get();
        String mergedCookie = null;
        boolean hasReferer = false;
        boolean hasUa = false;
        if (siteHeaders != null) {
            for (Pair<String, String> h : siteHeaders) {
                if (h == null || h.first == null || h.second == null) continue;
                String name = h.first.trim();
                String value = h.second.trim();
                if (name.isEmpty()) continue;
                if ("cookie".equalsIgnoreCase(name)) {
                    mergedCookie = HViewerHttpClient.mergeCookies(mergedCookie, value);
                } else {
                    if ("referer".equalsIgnoreCase(name)) hasReferer = true;
                    if ("user-agent".equalsIgnoreCase(name)) hasUa = true;
                    builder.header(name, value);
                }
            }
        }
        if (!hasReferer && !TextUtils.isEmpty(referer)) {
            builder.header("Referer", referer);
        }
        try {
            String webCookie = CookieManager.getInstance().getCookie(url);
            if (!TextUtils.isEmpty(webCookie)) {
                mergedCookie = HViewerHttpClient.mergeCookies(mergedCookie, webCookie);
            }
        } catch (Throwable ignored) {}
        if (!TextUtils.isEmpty(mergedCookie)) {
            builder.header("Cookie", mergedCookie);
        }
        if ((mergedCookie != null && mergedCookie.contains("cf_clearance="))
                || HViewerHttpClient.isChallengedOrigin(url)) {
            String browserUa = WebViewHelper.browserUserAgent(HViewerApplication.mContext);
            if (!TextUtils.isEmpty(browserUa)) {
                builder.header("User-Agent", browserUa);
                hasUa = true;
            }
        }
        if (!hasUa) {
            builder.header("User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
        }
        return builder.build();
    }

    private byte[] httpGetBytes(String url, String referer, List<Pair<String, String>> siteHeaders)
            throws IOException {
        Call call = SHARED_CLIENT.newCall(buildRequest(url, referer, siteHeaders));
        activeCall = call;
        try (Response resp = call.execute()) {
            if (!resp.isSuccessful()) {
                throw new IOException("HTTP " + resp.code());
            }
            ResponseBody body = resp.body();
            if (body == null) {
                throw new IOException("Empty response body");
            }
            return body.bytes();
        } finally {
            if (activeCall == call) {
                activeCall = null;
            }
        }
    }

    private String httpGetString(String url, String referer, List<Pair<String, String>> siteHeaders)
            throws IOException {
        return new String(httpGetBytes(url, referer, siteHeaders), StandardCharsets.UTF_8);
    }

    private static String resolveUrl(String base, String relative) throws IOException {
        return new URL(new URL(base), relative).toString();
    }

    private static byte[] parseHexIv(String hex) {
        byte[] out = new byte[16];
        if (hex == null) return out;
        String clean = hex.trim();
        if (clean.length() > 32) clean = clean.substring(clean.length() - 32);
        while (clean.length() < 32) clean = "0" + clean;
        for (int i = 0; i < 16; i++) {
            out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static byte[] sequenceIv(long seq) {
        ByteBuffer bb = ByteBuffer.allocate(16);
        bb.putLong(0L);
        bb.putLong(seq);
        return bb.array();
    }

    private List<Segment> parsePlaylist(String m3u8Url, String referer, List<Pair<String, String>> siteHeaders)
            throws IOException, HlsDownloadException {
        String currentUrl = m3u8Url;
        String playlist = httpGetString(currentUrl, referer, siteHeaders);
        if (!playlist.contains("#EXTM3U")) {
            ml.puredark.hviewer.helpers.AppLog.append("hls",
                    "playlist parse failed: not m3u8 len=" + playlist.length()
                            + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(currentUrl));
            throw new HlsDownloadException("不是有效的 M3U8 清单");
        }

        // Resolve master playlist -> highest BANDWIDTH variant (up to 2 levels)
        for (int depth = 0; depth < 2 && playlist.contains("#EXT-X-STREAM-INF"); depth++) {
            String bestUrl = null;
            long bestBw = -1;
            long pendingBw = 0;
            for (String rawLine : playlist.split("\n")) {
                String line = rawLine.trim();
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    Matcher m = P_BANDWIDTH.matcher(line);
                    pendingBw = m.find() ? Long.parseLong(m.group(1)) : 0L;
                } else if (!line.isEmpty() && !line.startsWith("#")) {
                    if (pendingBw > bestBw || bestUrl == null) {
                        bestBw = pendingBw;
                        bestUrl = resolveUrl(currentUrl, line);
                    }
                    pendingBw = 0;
                }
            }
            if (bestUrl == null) {
                ml.puredark.hviewer.helpers.AppLog.append("hls",
                        "playlist parse failed: master no variant len=" + playlist.length()
                                + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(currentUrl));
                throw new HlsDownloadException("M3U8 主清单无可用画质流");
            }
            currentUrl = bestUrl;
            playlist = httpGetString(currentUrl, referer, siteHeaders);
        }

        List<Segment> segments = new ArrayList<>();
        long mediaSeq = 0L;
        long segCounter = 0L;
        String activeKeyUri = null;
        byte[] explicitIv = null;
        String mapUri = null;

        for (String rawLine : playlist.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                try {
                    mediaSeq = Long.parseLong(line.substring("#EXT-X-MEDIA-SEQUENCE:".length()).trim());
                } catch (NumberFormatException ignored) {}
            } else if (line.startsWith("#EXT-X-KEY:")) {
                Matcher mm = P_METHOD.matcher(line);
                String method = mm.find() ? mm.group(1).trim().toUpperCase(Locale.ROOT) : "NONE";
                if ("NONE".equals(method)) {
                    activeKeyUri = null;
                    explicitIv = null;
                } else if ("AES-128".equals(method)) {
                    Matcher mu = P_URI.matcher(line);
                    if (!mu.find()) {
                        ml.puredark.hviewer.helpers.AppLog.append("hls",
                                "playlist parse failed: missing AES-128 key uri url="
                                        + ml.puredark.hviewer.helpers.AppLog.safeUrl(currentUrl));
                        throw new HlsDownloadException("M3U8 缺少 AES-128 密钥地址");
                    }
                    activeKeyUri = resolveUrl(currentUrl, mu.group(1));
                    Matcher miv = P_IV.matcher(line);
                    explicitIv = miv.find() ? parseHexIv(miv.group(1)) : null;
                } else {
                    ml.puredark.hviewer.helpers.AppLog.append("hls",
                            "playlist parse failed: unsupported encryption method=" + method
                                    + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(currentUrl));
                    throw new HlsDownloadException("不支持的 HLS 加密方式：" + method);
                }
            } else if (line.startsWith("#EXT-X-MAP:")) {
                Matcher mu = P_URI.matcher(line);
                if (mu.find() && mapUri == null) {
                    mapUri = resolveUrl(currentUrl, mu.group(1));
                    segments.add(new Segment(mapUri, activeKeyUri,
                            activeKeyUri != null ? (explicitIv != null ? explicitIv : sequenceIv(mediaSeq)) : null,
                            true));
                }
            } else if (!line.startsWith("#")) {
                String segUrl = resolveUrl(currentUrl, line);
                byte[] iv = null;
                if (activeKeyUri != null) {
                    iv = explicitIv != null ? explicitIv : sequenceIv(mediaSeq + segCounter);
                }
                segments.add(new Segment(segUrl, activeKeyUri, iv, false));
                segCounter++;
            }
        }
        if (segments.isEmpty()) {
            ml.puredark.hviewer.helpers.AppLog.append("hls",
                    "playlist parse failed: no segments len=" + playlist.length()
                            + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(currentUrl));
            throw new HlsDownloadException("M3U8 视频分片为空");
        }
        Logger.d("HlsVideoDownloader", "parsed segments=" + segments.size()
                + " encrypted=" + (activeKeyUri != null));
        return segments;
    }

    public void download(String m3u8Url, String referer, List<Pair<String, String>> siteHeaders,
                         File tempFile, Listener listener) throws IOException, HlsDownloadException {
        List<Segment> segments = parsePlaylist(m3u8Url, referer, siteHeaders);
        File idxFile = new File(tempFile.getAbsolutePath() + ".idx");
        int startIndex = 0;
        if (tempFile.exists() && tempFile.length() > 0 && idxFile.exists()) {
            try {
                String[] parts = readText(idxFile).trim().split("/");
                int done = Integer.parseInt(parts[0]);
                int total = Integer.parseInt(parts[1]);
                if (total == segments.size() && done > 0 && done <= total) {
                    if (parts.length >= 3) {
                        long length = Long.parseLong(parts[2]);
                        if (tempFile.length() < length) {
                            startIndex = 0;
                        } else {
                            if (tempFile.length() > length) {
                                try (RandomAccessFile raf = new RandomAccessFile(tempFile, "rw")) {
                                    raf.setLength(length);
                                }
                            }
                            startIndex = done;
                        }
                    } else {
                        startIndex = done;
                    }
                }
            } catch (Exception ignored) {
                startIndex = 0;
            }
        }
        if (startIndex == 0) {
            if (tempFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            writeText(idxFile, "0/" + segments.size() + "/0");
        }

        final long resumedBytes = tempFile.exists() ? tempFile.length() : 0L;
        final long sessionStart = System.currentTimeMillis();
        long sessionBytes = 0L;
        long lastReport = 0L;
        int lastCheckpointedDone = startIndex;
        int completedSegments = startIndex;
        Map<String, byte[]> keyCache = new HashMap<>();

        reportProgress(listener, startIndex, segments.size(), resumedBytes, 0L, 0L);

        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(tempFile, true), 64 * 1024)) {
            try {
                for (int i = startIndex; i < segments.size(); i++) {
                    if (listener != null && listener.isCancelled()) {
                        throw new HlsDownloadException("cancelled");
                    }
                    Segment seg = segments.get(i);
                    byte[] data = null;
                    IOException lastErr = null;
                    for (int attempt = 0; attempt < 3; attempt++) {
                        if (listener != null && listener.isCancelled()) {
                            throw new HlsDownloadException("cancelled");
                        }
                        try {
                            byte[] raw = httpGetBytes(seg.url, referer, siteHeaders);
                            if (seg.keyUri != null) {
                                byte[] key = keyCache.get(seg.keyUri);
                                if (key == null) {
                                    key = httpGetBytes(seg.keyUri, referer, siteHeaders);
                                    if (key.length != 16) {
                                        throw new HlsDownloadException("AES-128 密钥长度异常：" + key.length);
                                    }
                                    keyCache.put(seg.keyUri, key);
                                }
                                data = decryptAes128(raw, key, seg.iv);
                            } else {
                                data = raw;
                            }
                            break;
                        } catch (IOException e) {
                            lastErr = e;
                            if (listener != null && listener.isCancelled()) {
                                throw new HlsDownloadException("cancelled");
                            }
                            try { Thread.sleep(500L * (attempt + 1)); } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                                throw new HlsDownloadException("cancelled");
                            }
                        }
                    }
                    if (data == null) {
                        ml.puredark.hviewer.helpers.AppLog.append("hls",
                                "segment final failure " + (i + 1) + "/" + segments.size()
                                        + " initMap=" + seg.isInitMap
                                        + " encrypted=" + (seg.keyUri != null)
                                        + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(seg.url)
                                        + " " + (lastErr != null
                                                ? lastErr.getClass().getSimpleName() + ": "
                                                        + lastErr.getMessage() : "unknown"));
                        throw lastErr != null ? lastErr : new IOException("Segment download failed");
                    }
                    out.write(data);
                    sessionBytes += data.length;
                    completedSegments = i + 1;
                    long totalWritten = resumedBytes + sessionBytes;
                    if (completedSegments % 5 == 0 || completedSegments == segments.size()) {
                        out.flush();
                        writeText(idxFile, completedSegments + "/" + segments.size() + "/" + totalWritten);
                        lastCheckpointedDone = completedSegments;
                    }

                    long now = System.currentTimeMillis();
                    if (now - lastReport >= 250L || completedSegments == segments.size()) {
                        lastReport = now;
                        long elapsed = Math.max(1L, now - sessionStart);
                        long speedBps = sessionBytes * 1000L / elapsed;
                        long estimatedTotal = (completedSegments > 0)
                                ? (totalWritten * segments.size() / completedSegments) : 0L;
                        reportProgress(listener, completedSegments, segments.size(),
                                totalWritten, estimatedTotal, speedBps);
                    }
                }
            } finally {
                if (completedSegments > lastCheckpointedDone && completedSegments < segments.size()) {
                    try {
                        out.flush();
                        writeText(idxFile, completedSegments + "/" + segments.size()
                                + "/" + (resumedBytes + sessionBytes));
                    } catch (IOException ignored) {
                    }
                }
            }
        }
        //noinspection ResultOfMethodCallIgnored
        idxFile.delete();
    }

    private static byte[] decryptAes128(byte[] encrypted, byte[] key, byte[] iv) throws HlsDownloadException {
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(key, "AES"),
                    new IvParameterSpec(iv != null && iv.length == 16 ? iv : new byte[16]));
            return cipher.doFinal(encrypted);
        } catch (Exception e) {
            ml.puredark.hviewer.helpers.AppLog.append("hls",
                    "segment decrypt failed len=" + (encrypted != null ? encrypted.length : 0)
                            + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
            throw new HlsDownloadException("HLS 分片 AES-128 解密失败：" + e.getMessage());
        }
    }

    private static void reportProgress(Listener listener, int done, int total,
                                       long downloaded, long estimatedTotal, long speedBps) {
        if (listener == null || total <= 0) return;
        int pct = (int) Math.min(100L, done * 100L / total);
        listener.onProgress(pct, downloaded, estimatedTotal, speedBps);
    }

    private static String readText(File f) throws IOException {
        byte[] buf = new byte[(int) Math.min(f.length(), 4096)];
        int off = 0;
        try (FileInputStream fis = new FileInputStream(f)) {
            while (off < buf.length) {
                int n = fis.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
        }
        return new String(buf, 0, off, StandardCharsets.UTF_8);
    }

    private static void writeText(File f, String content) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }
}
