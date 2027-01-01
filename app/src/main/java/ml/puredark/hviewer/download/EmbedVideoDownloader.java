package ml.puredark.hviewer.download;

import android.util.Base64;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * cossora embed 视频真下载。
 *
 * 播放链路（2026-12-27 实测逆向）：
 * embed 页（须带 cosplaytele 详情页 Referer，否则 404）明文含
 *   const videoURL = '<base64 密文>';
 *   decryptLink(videoURL, '<32 位 hex 字符串密钥>')
 * 解密：AES-256-CBC/PKCS5，密钥 = 该字符串的 UTF-8 字节，IV = 密文前 16 字节。
 * 明文是带 token 的 index.m3u8（master 清单，单画质变体），变体清单里的
 * .ts 分片在 hls-cdn 域名、无加密（无 EXT-X-KEY）、无 token、无 Referer 校验，
 * 顺序拼接即完整 MPEG-TS，ijkplayer 可直接播。
 */
public class EmbedVideoDownloader {

    public interface Listener {
        /** totalBytes 为按平均分片大小估算的总大小，0=尚无法估算；speedBps 为本会话平均速度。 */
        void onProgress(int percent, long downloadedBytes, long totalBytes, long speedBps);

        boolean isCancelled();
    }

    public static class EmbedDownloadException extends Exception {
        public EmbedDownloadException(String message) {
            super(message);
        }
    }

    private static final String UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";

    private static final Pattern P_VIDEO_URL =
            Pattern.compile("videoURL\\s*=\\s*'([^']+)'");
    private static final Pattern P_KEY =
            Pattern.compile("decryptLink\\(\\s*videoURL\\s*,\\s*'([^']+)'");
    private static final Pattern P_BANDWIDTH =
            Pattern.compile("BANDWIDTH=(\\d+)");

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
            .addInterceptor(failureLogInterceptor("embed"))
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

    private String httpGetString(String url, String referer) throws IOException {
        Request.Builder builder = new Request.Builder().url(url).header("User-Agent", UA);
        if (referer != null)
            builder.header("Referer", referer);
        Call call = SHARED_CLIENT.newCall(builder.build());
        activeCall = call;
        try (Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null)
                throw new IOException("HTTP " + response.code());
            return response.body().string();
        } finally {
            if (activeCall == call) {
                activeCall = null;
            }
        }
    }

    /** 解析 embed 页，返回媒体清单（分片列表）URL。 */
    private List<String> resolveSegments(String embedUrl, String galleryUrl)
            throws IOException, EmbedDownloadException {
        String html = httpGetString(embedUrl, galleryUrl);
        Matcher mUrl = P_VIDEO_URL.matcher(html);
        Matcher mKey = P_KEY.matcher(html);
        if (!mUrl.find() || !mKey.find()) {
            ml.puredark.hviewer.helpers.AppLog.append("embed",
                    "resolve failed: embed page pattern miss htmlLen=" + html.length()
                            + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
            throw new EmbedDownloadException("视频地址解析失败（embed 页结构变化）");
        }
        String m3u8Url;
        try {
            byte[] data = Base64.decode(mUrl.group(1), Base64.DEFAULT);
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE,
                    new SecretKeySpec(mKey.group(1).getBytes("UTF-8"), "AES"),
                    new IvParameterSpec(data, 0, 16));
            m3u8Url = new String(cipher.doFinal(data, 16, data.length - 16), "UTF-8").trim();
        } catch (Exception e) {
            ml.puredark.hviewer.helpers.AppLog.append("embed",
                    "resolve failed: decrypt " + e.getClass().getSimpleName()
                            + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
            throw new EmbedDownloadException("视频地址解密失败");
        }
        if (!m3u8Url.startsWith("http")) {
            ml.puredark.hviewer.helpers.AppLog.append("embed",
                    "resolve failed: decrypted url not http url="
                            + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
            throw new EmbedDownloadException("视频地址解密结果异常");
        }

        String playlist = httpGetString(m3u8Url, embedUrl);
        // master 清单：选 BANDWIDTH 最高的变体
        if (playlist.contains("#EXT-X-STREAM-INF")) {
            String bestUrl = null;
            long bestBandwidth = -1;
            long pendingBandwidth = 0;
            for (String line : playlist.split("\n")) {
                line = line.trim();
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    Matcher m = P_BANDWIDTH.matcher(line);
                    pendingBandwidth = m.find() ? Long.parseLong(m.group(1)) : 0;
                } else if (!line.isEmpty() && !line.startsWith("#")) {
                    if (pendingBandwidth > bestBandwidth) {
                        bestBandwidth = pendingBandwidth;
                        bestUrl = resolveUrl(m3u8Url, line);
                    }
                    pendingBandwidth = 0;
                }
            }
            if (bestUrl == null) {
                ml.puredark.hviewer.helpers.AppLog.append("embed",
                        "resolve failed: master playlist no variant playlistLen="
                                + playlist.length() + " url="
                                + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
                throw new EmbedDownloadException("视频清单无可用画质");
            }
            m3u8Url = bestUrl;
            playlist = httpGetString(m3u8Url, embedUrl);
        }
        if (playlist.contains("#EXT-X-KEY")) {
            ml.puredark.hviewer.helpers.AppLog.append("embed",
                    "resolve failed: encrypted segments url="
                            + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
            throw new EmbedDownloadException("视频分片已加密，无法下载");
        }
        List<String> segments = new ArrayList<>();
        for (String line : playlist.split("\n")) {
            line = line.trim();
            if (!line.isEmpty() && !line.startsWith("#"))
                segments.add(resolveUrl(m3u8Url, line));
        }
        if (segments.isEmpty()) {
            ml.puredark.hviewer.helpers.AppLog.append("embed",
                    "resolve failed: playlist empty playlistLen=" + playlist.length()
                            + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
            throw new EmbedDownloadException("视频清单为空");
        }
        Logger.d("EmbedVideoDownloader", "segments=" + segments.size());
        return segments;
    }

    private String resolveUrl(String base, String relative) throws IOException {
        return new URL(new URL(base), relative).toString();
    }

    /**
     * 下载全部，分片顺序拼接写入 tempFile。支持断点续传：
     * tempFile + ".idx" 记录已完成分片数与分片总数，清单一致时接着下。
     * 取消时保留临时文件，抛 EmbedDownloadException("cancelled")。
     */
    public void download(String embedUrl, String galleryUrl, File tempFile, Listener listener)
            throws IOException, EmbedDownloadException {
        List<String> segments = resolveSegments(embedUrl, galleryUrl);
        File idxFile = new File(tempFile.getAbsolutePath() + ".idx");
        int startIndex = 0;
        if (tempFile.exists() && tempFile.length() > 0 && idxFile.exists()) {
            try {
                String[] parts = readText(idxFile).trim().split("/");
                int done = Integer.parseInt(parts[0]);
                int total = Integer.parseInt(parts[1]);
                if (total == segments.size() && done > 0 && done <= total) {
                    // 取消/失败可能留下半截分片，截回最后完整分片的长度；若文件比记录短则从头重下
                    if (parts.length >= 3) {
                        long length = Long.parseLong(parts[2]);
                        if (tempFile.length() < length) {
                            startIndex = 0;
                        } else {
                            if (tempFile.length() > length) {
                                try (java.io.RandomAccessFile raf =
                                             new java.io.RandomAccessFile(tempFile, "rw")) {
                                    raf.setLength(length);
                                }
                            }
                            startIndex = done;
                        }
                    } else {
                        startIndex = done;
                    }
                    if (startIndex > 0) {
                        Logger.d("EmbedVideoDownloader", "resume from segment " + done + "/" + total);
                    }
                }
            } catch (Exception e) {
                startIndex = 0;
            }
        }
        if (startIndex == 0) {
            if (tempFile.exists())
                tempFile.delete();
            writeText(idxFile, "0/" + segments.size() + "/0");
        }
        // 字节进度：已下字节含断点续传部分，总大小按平均分片估算
        final long resumedBytes = tempFile.exists() ? tempFile.length() : 0;
        final long sessionStartTime = System.currentTimeMillis();
        final long[] sessionBytes = {0};
        final long[] lastReportTime = {0};
        final byte[] sharedBuffer = new byte[64 * 1024];
        int completedSegments = startIndex;
        int lastCheckpointedDone = startIndex;
        long committedLength = resumedBytes;
        reportProgress(listener, startIndex, segments.size(), resumedBytes, 0, 0);

        int reresolve = 0;
        OutputStream out = new BufferedOutputStream(new FileOutputStream(tempFile, true), 64 * 1024);
        try {
            for (int i = startIndex; i < segments.size(); i++) {
                final int segIndex = i;
                final int totalSegments = segments.size();
                if (listener.isCancelled())
                    throw new EmbedDownloadException("cancelled");
                boolean ok = false;
                Exception lastError = null;
                long segmentWritten = 0L;
                for (int attempt = 0; attempt < 3 && !ok; attempt++) {
                    try {
                        segmentWritten = downloadSegment(segments.get(i), out, sharedBuffer, listener, new SegmentProgress() {
                            @Override
                            public void onBytes(long segmentBytes, long segmentTotal) {
                                long now = System.currentTimeMillis();
                                if (now - lastReportTime[0] < 500)
                                    return;
                                lastReportTime[0] = now;
                                long downloaded = resumedBytes + sessionBytes[0] + segmentBytes;
                                long total = estimateTotal(downloaded, segIndex, totalSegments,
                                        segmentBytes, segmentTotal);
                                long elapsed = Math.max(1, now - sessionStartTime);
                                long speed = (sessionBytes[0] + segmentBytes) * 1000 / elapsed;
                                int percent = totalSegments > 0
                                        ? (int) Math.min(99, downloaded * 100 / Math.max(1, total))
                                        : 0;
                                if (total <= 0)
                                    percent = segIndex * 100 / totalSegments;
                                listener.onProgress(percent, downloaded, total, speed);
                            }
                        });
                        ok = true;
                    } catch (EmbedDownloadException e) {
                        throw e; // cancelled
                    } catch (Exception e) {
                        lastError = e;
                        // 分片写了一半失败会污染拼接文件：截断回该分片开始前长度
                        out.close();
                        truncateToLength(tempFile, committedLength);
                        out = new BufferedOutputStream(new FileOutputStream(tempFile, true), 64 * 1024);
                        if (listener.isCancelled())
                            throw new EmbedDownloadException("cancelled");
                        try {
                            Thread.sleep(1000L * (attempt + 1));
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new EmbedDownloadException("cancelled");
                        }
                        if (listener.isCancelled())
                            throw new EmbedDownloadException("cancelled");
                    }
                }
                if (!ok) {
                    // token/清单可能过期，重新解析一次再从当前分片继续
                    if (reresolve < 2) {
                        reresolve++;
                        List<String> fresh = resolveSegments(embedUrl, galleryUrl);
                        if (fresh.size() == segments.size()) {
                            segments = fresh;
                            i--;
                            continue;
                        }
                    }
                    ml.puredark.hviewer.helpers.AppLog.append("embed",
                            "segment final failure " + (i + 1) + "/" + segments.size()
                                    + " reresolve=" + reresolve + " url="
                                    + ml.puredark.hviewer.helpers.AppLog.safeUrl(segments.get(i))
                                    + " " + (lastError != null
                                            ? lastError.getClass().getSimpleName() + ": "
                                                    + lastError.getMessage() : "unknown"));
                    throw new EmbedDownloadException("视频分片下载失败（"
                            + (i + 1) + "/" + segments.size() + "）："
                            + (lastError != null ? lastError.getMessage() : "未知错误"));
                }
                committedLength += segmentWritten;
                completedSegments = i + 1;
                sessionBytes[0] = committedLength - resumedBytes;
                if (completedSegments % 5 == 0 || completedSegments == segments.size()) {
                    out.flush();
                    writeText(idxFile, completedSegments + "/" + segments.size() + "/" + committedLength);
                    lastCheckpointedDone = completedSegments;
                }
                long elapsed = Math.max(1, System.currentTimeMillis() - sessionStartTime);
                reportProgress(listener, completedSegments, segments.size(), committedLength,
                        estimateTotal(committedLength, completedSegments, segments.size(), 0, 0),
                        sessionBytes[0] * 1000 / elapsed);
            }
        } finally {
            try {
                out.flush();
            } catch (IOException ignored) {
            }
            try {
                out.close();
            } catch (IOException ignored) {
            }
            if (completedSegments > lastCheckpointedDone && completedSegments < segments.size()) {
                try {
                    truncateToLength(tempFile, committedLength);
                } catch (IOException ignored) {
                }
                writeText(idxFile, completedSegments + "/" + segments.size() + "/" + committedLength);
            }
        }
        if (tempFile.length() == 0) {
            ml.puredark.hviewer.helpers.AppLog.append("embed",
                    "download final failure: empty result segments=" + segments.size()
                            + " url=" + ml.puredark.hviewer.helpers.AppLog.safeUrl(embedUrl));
            throw new EmbedDownloadException("视频下载结果为空");
        }
        idxFile.delete();
    }

    /** 分片下载中途失败后尾部是半截分片，截回最后完整分片长度。 */
    private void truncateToLength(File tempFile, long length) throws IOException {
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(tempFile, "rw")) {
            raf.setLength(Math.max(0L, length));
        }
    }

    private interface SegmentProgress {
        void onBytes(long segmentBytes, long segmentTotal);
    }

    private void reportProgress(Listener listener, int doneSegments, int totalSegments,
                                long downloadedBytes, long totalBytes, long speedBps) {
        int percent = totalSegments > 0 ? doneSegments * 100 / totalSegments : 0;
        listener.onProgress(percent, downloadedBytes, totalBytes, speedBps);
    }

    /** 总大小估算：已完成分片平均大小 × 总分片数；当前分片大小已知时计入。 */
    private long estimateTotal(long downloadedBytes, int doneSegments, int totalSegments,
                               long currentSegmentBytes, long currentSegmentTotal) {
        if (totalSegments <= 0)
            return 0;
        long completedBytes = downloadedBytes - currentSegmentBytes;
        if (doneSegments > 0 && completedBytes > 0) {
            long avg = completedBytes / doneSegments;
            long remaining = totalSegments - doneSegments;
            long total = completedBytes + avg * remaining;
            if (currentSegmentTotal > avg)
                total += currentSegmentTotal - avg;
            return Math.max(total, downloadedBytes);
        }
        if (currentSegmentTotal > 0)
            return currentSegmentTotal * totalSegments;
        return 0;
    }

    private long downloadSegment(String url, OutputStream out, byte[] buffer, Listener listener,
                                 SegmentProgress progress)
            throws IOException, EmbedDownloadException {
        Request request = new Request.Builder().url(url).header("User-Agent", UA).build();
        Call call = SHARED_CLIENT.newCall(request);
        activeCall = call;
        try (Response response = call.execute()) {
            if (!response.isSuccessful() || response.body() == null)
                throw new IOException("HTTP " + response.code());
            long segmentTotal = response.body().contentLength();
            InputStream in = response.body().byteStream();
            int read;
            long segmentBytes = 0;
            while ((read = in.read(buffer)) != -1) {
                if (listener.isCancelled())
                    throw new EmbedDownloadException("cancelled");
                out.write(buffer, 0, read);
                segmentBytes += read;
                if (progress != null)
                    progress.onBytes(segmentBytes, segmentTotal);
            }
            return segmentBytes;
        } finally {
            if (activeCall == call) {
                activeCall = null;
            }
        }
    }

    private String readText(File file) throws IOException {
        InputStream in = new FileInputStream(file);
        try {
            byte[] bytes = new byte[(int) file.length()];
            int offset = 0;
            int read;
            while (offset < bytes.length
                    && (read = in.read(bytes, offset, bytes.length - offset)) != -1)
                offset += read;
            return new String(bytes, 0, offset, "UTF-8");
        } finally {
            in.close();
        }
    }

    private void writeText(File file, String text) {
        try {
            OutputStream out = new FileOutputStream(file, false);
            try {
                out.write(text.getBytes("UTF-8"));
            } finally {
                out.close();
            }
        } catch (IOException ignored) {
        }
    }
}
