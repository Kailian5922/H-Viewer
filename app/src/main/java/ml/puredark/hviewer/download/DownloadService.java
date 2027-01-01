package ml.puredark.hviewer.download;

import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import androidx.core.util.Pair;
import androidx.documentfile.provider.DocumentFile;
import android.text.TextUtils;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.umeng.analytics.MobclickAgent;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Selector;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.WebViewHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.FileType;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import okhttp3.Call;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK;
import static ml.puredark.hviewer.HViewerApplication.mContext;
import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_DOWNLOADED;
import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_DOWNLOADING;
import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_WAITING;
import static ml.puredark.hviewer.beans.DownloadTask.STATUS_COMPLETED;
import static ml.puredark.hviewer.beans.DownloadTask.STATUS_PAUSED;

/**
 * Created by PureDark on 2016/8/16.
 */

public class DownloadService extends Service {
    public static final String ACTION = "ml.puredark.hviewer.download.DownloadService";
    public static final String ON_START = ".services.DownloadService.onStart";
    public static final String ON_PAUSE = ".services.DownloadService.onPause";
    public static final String ON_PROGRESS = ".services.DownloadService.onProgress";
    public static final String ON_COMPLETE = ".services.DownloadService.onComplete";
    public static final String ON_FAILURE = ".services.DownloadService.onFailure";

    private static final long PROGRESS_BROADCAST_INTERVAL_MS = 250L;
    private static final OkHttpClient DIRECT_VIDEO_CLIENT = HViewerHttpClient.newSharedClientBuilder()
            .addInterceptor(ml.puredark.hviewer.helpers.AppLog.httpInterceptor("video"))
            .retryOnConnectionFailure(true)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build();

    private DownloadBinder binder;

    private DownloadTaskHolder holder = new DownloadTaskHolder(mContext);

    private volatile DownloadTask currTask;
    private Call activeVideoCall;
    private File activeVideoTempFile;
    private volatile HlsVideoDownloader activeHlsDownloader;
    private volatile EmbedVideoDownloader activeEmbedDownloader;
    private final AtomicLong videoRunId = new AtomicLong(0L);
    private volatile boolean directVideoCancelled = false;

    private String cachePath = mContext.getCacheDir().getAbsolutePath();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Object taskLock = new Object();
    private final Map<Integer, Picture> pictureInQueue = new ConcurrentHashMap<>();
    private final Map<Integer, WebView> webViewsInQueue = new ConcurrentHashMap<>();
    private volatile long lastProgressBroadcastAt = 0L;

    // embed 视频真下载：取消标记 + 防止三条图片链重复进入视频阶段
    private volatile boolean embedCancelled = false;
    private boolean embedVideoPhaseStarted = false;
    // 图片具体进度：本会话已保存字节/张数，用于估算总量与速度
    private long picSessionBytes = 0;
    private int picSessionCount = 0;
    private long picSessionStartTime = 0;
    private long lastVideoProgressTime = 0;
    private long lastVideoProgressBytes = 0;

    private void sendAppBroadcast(Intent intent) {
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }

    private void sendProgressBroadcast(boolean force) {
        long now = SystemClock.elapsedRealtime();
        if (!force && now - lastProgressBroadcastAt < PROGRESS_BROADCAST_INTERVAL_MS) {
            return;
        }
        lastProgressBroadcastAt = now;
        sendAppBroadcast(new Intent(ON_PROGRESS));
    }

    private void sendFailureBroadcast(String message) {
        DownloadTask task = currTask;
        String context = "";
        if (task != null && task.collection != null) {
            int pics = task.collection.pictures != null ? task.collection.pictures.size() : 0;
            int vids = task.collection.videos != null ? task.collection.videos.size() : 0;
            context = " status=" + task.status + " pictures=" + pics + " videos=" + vids
                    + " site=" + (task.collection.site != null ? task.collection.site.title : null);
        }
        AppLog.append("download", "final failure: " + message + context);
        Intent failure = new Intent(ON_FAILURE);
        failure.putExtra("message", message);
        sendAppBroadcast(failure);
    }

    private void updateTaskInDb(DownloadTask task) {
        if (holder != null && task != null) {
            holder.updateDownloadTasks(task);
        }
    }

    private static String[] splitTaskPath(String path) throws IOException {
        if (TextUtils.isEmpty(path)) {
            throw new IOException("empty download path");
        }
        int lastSlash = path.lastIndexOf("/");
        if (lastSlash <= 0 || lastSlash >= path.length() - 1) {
            throw new IOException("invalid download path: " + path);
        }
        return new String[]{path.substring(0, lastSlash), path.substring(lastSlash + 1)};
    }

    private void destroyQueuedWebView(int pid) {
        WebView wv = webViewsInQueue.remove(pid);
        if (wv != null) {
            Runnable cleanup = () -> {
                try {
                    wv.stopLoading();
                    wv.loadUrl("about:blank");
                    wv.removeAllViews();
                    wv.destroy();
                } catch (Throwable ignored) {
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                cleanup.run();
            } else {
                mainHandler.post(cleanup);
            }
        }
    }

    private void destroyAllQueuedWebViews() {
        for (Integer pid : new ArrayList<>(webViewsInQueue.keySet())) {
            destroyQueuedWebView(pid);
        }
    }

    public boolean downloadHighRes() {
        return (boolean) SharedPreferencesUtil.getData(mContext,
                SettingFragment.KEY_PREF_DOWNLOAD_HIGH_RES, true);
    }

    // embedVideo 站点的视频是 cossora embed 页，真下载走 EmbedVideoDownloader（解密 m3u8 拼分片）
    private boolean isEmbedVideo(DownloadTask task) {
        return task != null && task.collection != null && task.collection.site != null
                && task.collection.site.hasFlag(Site.FLAG_EMBED_VIDEO);
    }

    private File getVideoTempFile(DownloadTask task, Video video) {
        String key = (task != null && task.path != null ? task.path : "")
                + "|" + (video.content != null ? video.content : video.vlink);
        String name = "video_" + Math.abs(key.hashCode()) + "_" + video.vid + ".mp4.part";
        return new File(cachePath, name);
    }

    private void cancelActiveVideoCall(boolean deleteTempFile) {
        Call callToCancel;
        HlsVideoDownloader hlsToCancel;
        EmbedVideoDownloader embedToCancel;
        File tempToDelete = null;
        synchronized (taskLock) {
            directVideoCancelled = true;
            videoRunId.incrementAndGet();
            callToCancel = activeVideoCall;
            activeVideoCall = null;
            hlsToCancel = activeHlsDownloader;
            activeHlsDownloader = null;
            embedToCancel = activeEmbedDownloader;
            activeEmbedDownloader = null;
            if (deleteTempFile) {
                tempToDelete = activeVideoTempFile;
                activeVideoTempFile = null;
            }
        }
        if (callToCancel != null) {
            try {
                callToCancel.cancel();
            } catch (Throwable ignored) {
            }
        }
        if (hlsToCancel != null) {
            hlsToCancel.cancelActiveCall();
        }
        if (embedToCancel != null) {
            embedToCancel.cancelActiveCall();
        }
        if (tempToDelete != null && tempToDelete.exists()) {
            //noinspection ResultOfMethodCallIgnored
            tempToDelete.delete();
        }
    }

    private static void resetInFlightItems(DownloadTask task) {
        if (task == null || task.collection == null) return;
        if (task.collection.pictures != null) {
            for (Picture picture : task.collection.pictures) {
                if (picture.status == STATUS_DOWNLOADING) {
                    picture.status = STATUS_WAITING;
                }
            }
        }
        if (task.collection.videos != null) {
            for (Video video : task.collection.videos) {
                if (video.status == STATUS_DOWNLOADING) {
                    video.status = STATUS_WAITING;
                }
            }
        }
    }

    public void start(final DownloadTask task) {
        pauseNoBrocast();
        synchronized (taskLock) {
            currTask = task;
            videoRunId.incrementAndGet();
            embedCancelled = false;
            directVideoCancelled = false;
            embedVideoPhaseStarted = false;
            picSessionBytes = 0;
            picSessionCount = 0;
            picSessionStartTime = System.currentTimeMillis();
            pictureInQueue.clear();
            resetInFlightItems(task);
            task.progressDownloadedBytes = 0;
            task.progressTotalBytes = 0;
            task.progressSpeedBps = 0;
            task.progressLabel = null;
            currTask.status = DownloadTask.STATUS_GETTING;
        }
        boolean hasPictures = task.collection != null && task.collection.pictures != null
                && task.collection.pictures.size() > 0;
        boolean hasVideos = task.collection != null && task.collection.videos != null
                && task.collection.videos.size() > 0;
        if (isEmbedVideo(task)) {
            if (task.wantsPictures() && hasPictures) {
                //图片下载（下完后在 downloadNewPage 里按模式决定是否下视频）
                downloadNewPage(currTask);
                downloadNewPage(currTask);
                downloadNewPage(currTask);
            } else if (task.wantsVideos() && hasPendingEmbedVideos(task)) {
                // 只下视频 / 纯视频图册：直接下视频
                downloadEmbedVideos(currTask);
            } else if (task.wantsVideos() && hasVideos) {
                // 视频已全部下完
                completeTask(currTask);
            } else if (!task.wantsPictures() && !hasVideos) {
                failStart(currTask, "图册中不含有任何视频");
            } else {
                failStart(currTask, "图册中不含有任何图片");
            }
        } else if (hasVideos && task.wantsVideos()) {
            //视频下载（非 embed 站点原逻辑）
            downloadNewVideo(currTask);
        } else if (hasPictures && task.wantsPictures()) {
            //图片下载
            downloadNewPage(currTask);
            downloadNewPage(currTask);
            downloadNewPage(currTask);
        } else if (!task.wantsPictures()) {
            failStart(currTask, "图册中不含有任何视频");
        } else {
            failStart(currTask, "图册中不含有任何图片");
        }
        sendAppBroadcast(new Intent(ON_START));
    }

    private void failStart(final DownloadTask task, String message) {
        task.status = STATUS_PAUSED;
        updateTaskInDb(task);
        sendFailureBroadcast(message);
    }

    public void restart(final DownloadTask task) {
        if (isEmbedVideo(task) && task.collection.videos != null) {
            for (Video video : task.collection.videos) {
                if (video.vlink != null && (video.vlink.startsWith("file://")
                        || video.vlink.startsWith("content://"))) {
                    video.status = STATUS_DOWNLOADED;
                    video.percent = 100;
                } else {
                    video.status = STATUS_WAITING;
                }
            }
        }
        if (task.collection != null && task.collection.videos != null && task.collection.videos.size() > 0
                && !isEmbedVideo(task) && task.wantsVideos()) {
            cancelActiveVideoCall(true);
            for (Video video : task.collection.videos) {
                File temp = getVideoTempFile(task, video);
                if (temp.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    temp.delete();
                }
                video.vlink = null;
                video.percent = 0;
                video.status = STATUS_WAITING;
            }
        }
        start(task);
    }

    public void pause() {
        embedCancelled = true;
        cancelActiveVideoCall(false);
        mainHandler.removeCallbacksAndMessages(null);
        destroyAllQueuedWebViews();
        DownloadTask pausedTask;
        synchronized (taskLock) {
            pausedTask = currTask;
            if (pausedTask != null && pausedTask.status != STATUS_COMPLETED) {
                pausedTask.status = STATUS_PAUSED;
                resetInFlightItems(pausedTask);
                currTask = null;
            } else {
                pausedTask = null;
            }
            pictureInQueue.clear();
        }
        if (pausedTask != null) {
            updateTaskInDb(pausedTask);
            sendAppBroadcast(new Intent(ON_PAUSE));
        }
    }

    private void pauseNoBrocast() {
        embedCancelled = true;
        cancelActiveVideoCall(false);
        mainHandler.removeCallbacksAndMessages(null);
        destroyAllQueuedWebViews();
        DownloadTask pausedTask;
        synchronized (taskLock) {
            pausedTask = currTask;
            if (pausedTask != null && pausedTask.status != STATUS_COMPLETED) {
                pausedTask.status = STATUS_PAUSED;
                resetInFlightItems(pausedTask);
                currTask = null;
            } else {
                pausedTask = null;
            }
            pictureInQueue.clear();
        }
        if (pausedTask != null) {
            updateTaskInDb(pausedTask);
        }
    }

    public void stop() {
        embedCancelled = true;
        cancelActiveVideoCall(true);
        pauseNoBrocast();
        currTask = null;
    }

    public DownloadTask getCurrTask() {
        return currTask;
    }

    private void downloadNewVideo(final DownloadTask task) {
        boolean isCompleted = true;
        Video currVideo = null;
        for (Video video : task.collection.videos) {
            if (video.vlink != null && (video.vlink.startsWith("file://") || video.vlink.startsWith("content://"))) {
                video.status = STATUS_DOWNLOADED;
            }
            if (video.status == STATUS_WAITING) {
                video.status = STATUS_DOWNLOADING;
                currVideo = video;
                isCompleted = false;
                break;
            } else if (video.status == STATUS_DOWNLOADING) {
                isCompleted = false;
            }
        }
        Logger.d("DownloadService", "downloadNewVideo: isCompleted = " + isCompleted);

        if (currVideo == null) {
            if (isCompleted) {
                completeTask(task);
            }
            return;
        }
        Logger.d("DownloadService", "downloadNewVideo: isCompleted2 = " + isCompleted);
        if (!TextUtils.isEmpty(currVideo.vlink)) {
            currVideo.retries = 0;
            loadVideo(currVideo, task);
        } else {
            getVideoUrl(currVideo, task);
        }
    }

    private static boolean isSniffableVideoUrl(String url) {
        if (TextUtils.isEmpty(url)) return false;
        try {
            Uri uri = Uri.parse(url);
            String path = uri.getPath();
            if (path == null) return false;
            String p = path.toLowerCase(Locale.ROOT);
            return p.matches(".*\\.(?:m3u8|mp4|webm|flv|mov|mkv)$")
                    || p.matches(".*/video/(?:mp4|webm|m3u8)(?:/.*)?$")
                    || url.toLowerCase(Locale.ROOT).contains(".m3u8?");
        } catch (Exception e) {
            return false;
        }
    }

    private void getVideoUrl(final Video video, final DownloadTask task) {
        Logger.d("DownloadService", "getVideoUrl: video.content = " + video.content);
        if (task == null || task.collection == null || task.collection.site == null) {
            if (task != null) {
                task.status = STATUS_PAUSED;
                if (video != null && video.status == STATUS_DOWNLOADING) {
                    video.status = STATUS_WAITING;
                }
                updateTaskInDb(task);
            }
            sendFailureBroadcast("视频地址获取失败，请检查网络连接");
            return;
        }
        if (HlsVideoDownloader.isHlsUrl(video.content)) {
            video.vlink = video.content;
            video.retries = 0;
            loadHlsVideo(video, task, task.collection.referer);
            return;
        }
        final long myRunId = videoRunId.get();
        new Thread(() -> {
            Response response = HViewerHttpClient.getResponseHeader(video.content, task.collection.site.getHeaders());
            if (directVideoCancelled || videoRunId.get() != myRunId
                    || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                return;
            }
            if (response == null) {
                failVideoResolve(task, video);
                return;
            }
            MediaType contentType = null;
            String ctHeader = response.header("Content-Type");
            if (ctHeader != null) {
                contentType = MediaType.parse(ctHeader);
            } else if (response.body() != null) {
                contentType = response.body().contentType();
            }
            String finalUrl = (response.request() != null && response.request().url() != null)
                    ? response.request().url().toString()
                    : video.content;
            Logger.d("DownloadService", "contentType = " + (contentType != null ? contentType.toString() : "null"));
            Logger.d("DownloadService", "finalUrl = " + finalUrl);
            if (HlsVideoDownloader.isHlsUrl(finalUrl) || HlsVideoDownloader.isHlsContentType(ctHeader)) {
                video.vlink = finalUrl;
                video.retries = 0;
                loadHlsVideo(video, task, task.collection.referer);
            } else if (contentType != null && "video".equals(contentType.type())) {
                video.vlink = finalUrl;
                Logger.d("DownloadService", "realUrl=" + video.vlink);
                video.retries = 0;
                loadVideo(video, task);
            } else {
                HViewerHttpClient.get(video.content, task.collection.site.getHeaders(), new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        if (directVideoCancelled || videoRunId.get() != myRunId
                                || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                            return;
                        }
                        if (result == null || "".equals(result) || !(result instanceof String)) {
                            sniffVideoUrlInWebView(video, task);
                            return;
                        }
                        String html = (String) result;
                        List<String> videoUrls = RuleParser.getVideoUrl(html, video.content);
                        if (videoUrls.isEmpty()) {
                            // Static HTML had no direct media URL: fall back to generic WebView stream sniffing.
                            sniffVideoUrlInWebView(video, task);
                            return;
                        }
                        new Thread(() -> {
                            if (directVideoCancelled || videoRunId.get() != myRunId
                                    || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                                return;
                            }
                            // Prefer HLS stream directly if present; otherwise pick largest direct video.
                            for (String candidate : videoUrls) {
                                if (HlsVideoDownloader.isHlsUrl(candidate)) {
                                    video.vlink = candidate;
                                    video.retries = 0;
                                    loadHlsVideo(video, task, video.content);
                                    return;
                                }
                            }
                            String realUrl = null;
                            if (videoUrls.size() == 1) {
                                realUrl = videoUrls.get(0);
                            } else {
                                long maxSize = 0;
                                for (String videoUrl : videoUrls) {
                                    if (directVideoCancelled || videoRunId.get() != myRunId) return;
                                    long size = HViewerHttpClient.getContentLength(videoUrl, task.collection.site.getHeaders());
                                    if (size > maxSize) {
                                        maxSize = size;
                                        realUrl = videoUrl;
                                    }
                                }
                                if (realUrl == null) {
                                    realUrl = videoUrls.get(0);
                                }
                            }
                            if (directVideoCancelled || videoRunId.get() != myRunId
                                    || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                                return;
                            }
                            video.vlink = realUrl;
                            video.retries = 0;
                            loadVideo(video, task);
                        }, "resolve-video-url").start();
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        if (directVideoCancelled || videoRunId.get() != myRunId
                                || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                            return;
                        }
                        sniffVideoUrlInWebView(video, task);
                    }
                });
            }
        }, "probe-video-url").start();
    }

    /**
     * Generic headless WebView video stream sniffer for JS-obfuscated video pages:
     * loads video.content with site headers/cookies and intercepts the first
     * .m3u8/.mp4/.webm request, forwarding URL + Referer to HlsVideoDownloader or loadVideo.
     */
    private void sniffVideoUrlInWebView(final Video video, final DownloadTask task) {
        if (directVideoCancelled || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
            return;
        }
        final int wvKey = -10000 - Math.abs(video.vid);
        mainHandler.post(() -> {
            if (directVideoCancelled || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                return;
            }
            final WebView sniffer;
            try {
                sniffer = new WebView(mContext);
            } catch (Throwable t) {
                failVideoResolve(task, video);
                return;
            }
            webViewsInQueue.put(wvKey, sniffer);
            WebSettings settings = sniffer.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setMediaPlaybackRequiresUserGesture(false);
            settings.setUserAgentString(
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
            try {
                android.webkit.CookieManager.getInstance().setAcceptCookie(true);
                android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(sniffer, true);
            } catch (Throwable ignored) {}

            final boolean[] resolved = {false};
            final Runnable timeout = () -> {
                if (resolved[0]) return;
                AppLog.append("webview", "download video sniff timeout 20s vid=" + video.vid
                        + " url=" + AppLog.safeUrl(video.content));
                resolved[0] = true;
                destroyQueuedWebView(wvKey);
                if (task == currTask && task.status == DownloadTask.STATUS_GETTING && !directVideoCancelled) {
                    failVideoResolve(task, video);
                }
            };
            mainHandler.postDelayed(timeout, 20000L);

            sniffer.setWebViewClient(new WebViewClient() {
                @Override
                public void onReceivedError(WebView view, WebResourceRequest request,
                                            WebResourceError error) {
                    if (request != null && !request.isForMainFrame()) return;
                    AppLog.append("webview", "download video sniff onReceivedError vid=" + video.vid
                            + " code=" + (error != null ? error.getErrorCode() : -1)
                            + " desc=" + (error != null ? error.getDescription() : null)
                            + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                    ? request.getUrl().toString() : video.content));
                }

                @Override
                public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                WebResourceResponse errorResponse) {
                    int status = errorResponse != null ? errorResponse.getStatusCode() : -1;
                    boolean mainFrame = request == null || request.isForMainFrame();
                    if (!mainFrame && status != 403 && status != 429 && status < 500) return;
                    AppLog.append("webview", "download video sniff onReceivedHttpError vid=" + video.vid
                            + " status=" + status + " mainFrame=" + mainFrame
                            + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                    ? request.getUrl().toString() : video.content));
                }

                @Override
                public android.webkit.WebResourceResponse shouldInterceptRequest(
                        WebView view, android.webkit.WebResourceRequest request) {
                    if (resolved[0] || request == null || request.getUrl() == null) {
                        return super.shouldInterceptRequest(view, request);
                    }
                    String reqUrl = request.getUrl().toString();
                    if (isSniffableVideoUrl(reqUrl)) {
                        resolved[0] = true;
                        final Map<String, String> reqHeaders = request.getRequestHeaders();
                        final String sniffedReferer = (reqHeaders != null && reqHeaders.get("Referer") != null)
                                ? reqHeaders.get("Referer")
                                : video.content;
                        mainHandler.post(() -> {
                            mainHandler.removeCallbacks(timeout);
                            destroyQueuedWebView(wvKey);
                            if (directVideoCancelled || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                                return;
                            }
                            video.vlink = reqUrl;
                            video.retries = 0;
                            if (HlsVideoDownloader.isHlsUrl(reqUrl)) {
                                loadHlsVideo(video, task, sniffedReferer);
                            } else {
                                loadVideo(video, task);
                            }
                        });
                        return new android.webkit.WebResourceResponse(null, null, null);
                    }
                    return super.shouldInterceptRequest(view, request);
                }
            });

            java.util.Map<String, String> headers = new java.util.HashMap<>();
            if (!TextUtils.isEmpty(task.collection.referer)) {
                headers.put("Referer", task.collection.referer);
            }
            if (task.collection.site != null) {
                List<Pair<String, String>> siteHeaders = task.collection.site.getHeaders();
                if (siteHeaders != null) {
                    for (Pair<String, String> h : siteHeaders) {
                        if (h == null || h.first == null || h.second == null) continue;
                        String name = h.first.trim();
                        String value = h.second.trim();
                        if (name.isEmpty()) continue;
                        if ("cookie".equalsIgnoreCase(name)) {
                            try {
                                android.webkit.CookieManager.getInstance().setCookie(video.content, value);
                            } catch (Throwable ignored) {}
                        } else {
                            headers.put(name, value);
                        }
                    }
                }
            }
            if (!headers.isEmpty()) {
                sniffer.loadUrl(video.content, headers);
            } else {
                sniffer.loadUrl(video.content);
            }
        });
    }

    private void failVideoResolve(DownloadTask task, Video video) {
        if (directVideoCancelled || task == null || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
            return;
        }
        task.status = STATUS_PAUSED;
        if (video != null && video.status == STATUS_DOWNLOADING) {
            video.status = STATUS_WAITING;
        }
        updateTaskInDb(task);
        sendFailureBroadcast("视频地址获取失败，请检查网络连接");
    }

    private void loadHlsVideo(final Video video, final DownloadTask task, final String referer) {
        Logger.d("DownloadService", "loadHlsVideo: vlink=" + video.vlink);
        if (task != currTask || task.status == STATUS_PAUSED || task.status == STATUS_COMPLETED) {
            return;
        }
        if (TextUtils.isEmpty(video.vlink)) {
            onDirectVideoError(video, task, "HLS 视频地址为空", true, referer, videoRunId.get());
            return;
        }
        cancelActiveVideoCall(false);
        final long myRunId;
        synchronized (taskLock) {
            if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                return;
            }
            directVideoCancelled = false;
            myRunId = videoRunId.incrementAndGet();
        }
        new Thread(() -> {
            File tempFile = getVideoTempFile(task, video);
            File parentDir = tempFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parentDir.mkdirs();
            }
            List<Pair<String, String>> siteHeaders =
                    (task.collection != null && task.collection.site != null)
                            ? task.collection.site.getHeaders() : null;
            String effectiveReferer = !TextUtils.isEmpty(referer)
                    ? referer
                    : (task.collection != null ? task.collection.referer : null);
            HlsVideoDownloader downloader = new HlsVideoDownloader();
            synchronized (taskLock) {
                if (directVideoCancelled || videoRunId.get() != myRunId
                        || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                    return;
                }
                activeHlsDownloader = downloader;
            }
            try {
                downloader.download(video.vlink, effectiveReferer, siteHeaders, tempFile,
                        new HlsVideoDownloader.Listener() {
                            @Override
                            public void onProgress(int percent, long downloadedBytes, long totalBytes, long speedBps) {
                                if (videoRunId.get() != myRunId) return;
                                video.percent = percent;
                                task.progressLabel = "视频(HLS)";
                                task.progressDownloadedBytes = downloadedBytes;
                                task.progressTotalBytes = totalBytes;
                                task.progressSpeedBps = speedBps;
                                sendProgressBroadcast(false);
                            }

                            @Override
                            public boolean isCancelled() {
                                return directVideoCancelled || videoRunId.get() != myRunId
                                        || task != currTask
                                        || task.status != DownloadTask.STATUS_GETTING;
                            }
                        });
                if (directVideoCancelled || videoRunId.get() != myRunId
                        || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                    return;
                }
                video.percent = 100;
                saveVideoWithExt(video, task, Uri.fromFile(tempFile), "ts");
                if (video.status == STATUS_DOWNLOADED && tempFile.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                }
                sendProgressBroadcast(true);
                if (videoRunId.get() == myRunId && task == currTask
                        && task.status != STATUS_PAUSED && task.status != STATUS_COMPLETED) {
                    downloadNewVideo(task);
                }
            } catch (HlsVideoDownloader.HlsDownloadException e) {
                if ("cancelled".equals(e.getMessage()) || directVideoCancelled
                        || videoRunId.get() != myRunId || task != currTask) {
                    return;
                }
                AppLog.append("hls", "download final failure vid=" + video.vid
                        + " url=" + AppLog.safeUrl(video.vlink) + " " + e.getMessage());
                task.status = STATUS_PAUSED;
                video.status = STATUS_WAITING;
                updateTaskInDb(task);
                sendFailureBroadcast(e.getMessage());
            } catch (IOException e) {
                if (directVideoCancelled || videoRunId.get() != myRunId
                        || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                    return;
                }
                AppLog.append("hls", "download io failure vid=" + video.vid
                        + " retries=" + video.retries
                        + " url=" + AppLog.safeUrl(video.vlink) + " "
                        + e.getClass().getSimpleName() + ": " + e.getMessage());
                onDirectVideoError(video, task, e.getMessage(), true, effectiveReferer, myRunId);
            } finally {
                synchronized (taskLock) {
                    if (activeHlsDownloader == downloader) {
                        activeHlsDownloader = null;
                    }
                }
            }
        }, "hls-video-download").start();
    }

    private static long parseTotalFromContentRange(String contentRange) {
        if (TextUtils.isEmpty(contentRange)) return -1L;
        int slash = contentRange.lastIndexOf('/');
        if (slash < 0 || slash + 1 >= contentRange.length()) return -1L;
        String totalStr = contentRange.substring(slash + 1).trim();
        if ("*".equals(totalStr)) return -1L;
        try {
            return Long.parseLong(totalStr);
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    private void onDirectVideoError(final Video video, final DownloadTask task, final String errorMsg,
                                    final boolean isHls, final String hlsReferer, final long myRunId) {
        if (directVideoCancelled || videoRunId.get() != myRunId
                || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
            return;
        }
        if (video.retries < 15) {
            int delay = 1000 * video.retries;
            video.retries++;
            video.status = STATUS_DOWNLOADING;
            mainHandler.postDelayed(() -> {
                if (!directVideoCancelled && videoRunId.get() == myRunId
                        && task == currTask && task.status == DownloadTask.STATUS_GETTING) {
                    if (isHls) {
                        loadHlsVideo(video, task, hlsReferer);
                    } else {
                        loadVideo(video, task);
                    }
                }
            }, delay);
        } else {
            AppLog.append("download", "video final failure vid=" + video.vid
                    + " retriesExhausted content=" + AppLog.safeUrl(video.content)
                    + " vlink=" + AppLog.safeUrl(video.vlink) + " error=" + errorMsg);
            video.retries = 0;
            task.status = STATUS_PAUSED;
            video.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast(!TextUtils.isEmpty(errorMsg) ? errorMsg : "视频下载失败，请检查网络连接");
        }
    }

    private void loadVideo(final Video video, final DownloadTask task) {
        Logger.d("DownloadService", "loadVideo: video.vlink=" + video.vlink);
        if (task != currTask || task.status == STATUS_PAUSED || task.status == STATUS_COMPLETED) {
            return;
        }
        if (TextUtils.isEmpty(video.vlink)) {
            onDirectVideoError(video, task, "视频地址为空", false, null, videoRunId.get());
            return;
        }
        if (HlsVideoDownloader.isHlsUrl(video.vlink)) {
            loadHlsVideo(video, task, video.content);
            return;
        }
        cancelActiveVideoCall(false);
        final long myRunId;
        synchronized (taskLock) {
            if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                return;
            }
            directVideoCancelled = false;
            myRunId = videoRunId.incrementAndGet();
        }
        new Thread(() -> {
            File tempFile = getVideoTempFile(task, video);
            File parentDir = tempFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parentDir.mkdirs();
            }
            Call call = null;
            try {
                boolean retriedRange = false;
                while (true) {
                    if (directVideoCancelled || videoRunId.get() != myRunId
                            || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                        return;
                    }
                    long existingBytes = tempFile.exists() ? tempFile.length() : 0L;
                    Request.Builder reqBuilder = new Request.Builder().url(video.vlink).get();
                    String mergedCookie = null;
                    boolean hasReferer = false;
                    if (task.collection != null && task.collection.site != null) {
                        List<Pair<String, String>> headers = task.collection.site.getHeaders();
                        if (headers != null) {
                            for (Pair<String, String> h : headers) {
                                if (h == null || h.first == null || h.second == null) continue;
                                String name = h.first.trim();
                                String value = h.second.trim();
                                if (name.isEmpty()) continue;
                                if ("cookie".equalsIgnoreCase(name)) {
                                    mergedCookie = HViewerHttpClient.mergeCookies(mergedCookie, value);
                                } else {
                                    if ("referer".equalsIgnoreCase(name)) hasReferer = true;
                                    reqBuilder.header(name, value);
                                }
                            }
                        }
                    }
                    String webCookies = HViewerHttpClient.webViewCookies(video.vlink);
                    if (!TextUtils.isEmpty(webCookies)) {
                        mergedCookie = HViewerHttpClient.mergeCookies(mergedCookie, webCookies);
                    }
                    if (!TextUtils.isEmpty(mergedCookie)) {
                        reqBuilder.header("Cookie", mergedCookie);
                    }
                    if ((mergedCookie != null && mergedCookie.contains("cf_clearance="))
                            || HViewerHttpClient.isChallengedOrigin(video.vlink)) {
                        String browserUa = WebViewHelper.browserUserAgent(mContext);
                        if (!TextUtils.isEmpty(browserUa)) {
                            reqBuilder.header("User-Agent", browserUa);
                        }
                    }
                    if (!hasReferer) {
                        String fallbackRef = (task.collection != null && !TextUtils.isEmpty(task.collection.referer))
                                ? task.collection.referer
                                : video.content;
                        if (!TextUtils.isEmpty(fallbackRef) && fallbackRef.startsWith("http")) {
                            reqBuilder.header("Referer", fallbackRef);
                        }
                    }
                    if (existingBytes > 0L) {
                        reqBuilder.header("Range", "bytes=" + existingBytes + "-");
                    }
                    Call newCall = DIRECT_VIDEO_CLIENT.newCall(reqBuilder.build());
                    synchronized (taskLock) {
                        if (directVideoCancelled || videoRunId.get() != myRunId
                                || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                            return;
                        }
                        activeVideoCall = newCall;
                        activeVideoTempFile = tempFile;
                    }
                    call = newCall;

                    try (Response response = newCall.execute()) {
                        if (response.code() == 416 && existingBytes > 0L && !retriedRange) {
                            retriedRange = true;
                            //noinspection ResultOfMethodCallIgnored
                            tempFile.delete();
                            continue;
                        }
                        if (!response.isSuccessful()) {
                            throw new IOException("HTTP " + response.code());
                        }
                        ResponseBody body = response.body();
                        if (body == null) {
                            throw new IOException("Empty video response body");
                        }
                        boolean append = existingBytes > 0L && response.code() == 206;
                        if (!append) {
                            existingBytes = 0L;
                        }
                        long contentLength = body.contentLength();
                        long totalBytes;
                        if (append) {
                            long rangeTotal = parseTotalFromContentRange(response.header("Content-Range"));
                            totalBytes = rangeTotal > 0L
                                    ? rangeTotal
                                    : (contentLength >= 0L ? existingBytes + contentLength : 0L);
                        } else {
                            totalBytes = contentLength >= 0L ? contentLength : 0L;
                        }

                        long downloaded = existingBytes;
                        lastVideoProgressTime = System.currentTimeMillis();
                        lastVideoProgressBytes = downloaded;
                        task.progressLabel = "视频";
                        task.progressDownloadedBytes = downloaded;
                        task.progressTotalBytes = totalBytes;

                        try (InputStream in = body.byteStream();
                             FileOutputStream fos = new FileOutputStream(tempFile, append)) {
                            byte[] buf = new byte[16 * 1024];
                            int read;
                            while ((read = in.read(buf)) != -1) {
                                if (directVideoCancelled || videoRunId.get() != myRunId
                                        || newCall.isCanceled()
                                        || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                                    return;
                                }
                                fos.write(buf, 0, read);
                                downloaded += read;
                                if (totalBytes > 0L) {
                                    video.percent = (int) Math.min(100L, downloaded * 100L / totalBytes);
                                }
                                long now = System.currentTimeMillis();
                                if (now - lastVideoProgressTime >= 200L && downloaded >= lastVideoProgressBytes) {
                                    long speed = (downloaded - lastVideoProgressBytes) * 1000L
                                            / (now - lastVideoProgressTime);
                                    task.progressSpeedBps = task.progressSpeedBps > 0
                                            ? (task.progressSpeedBps + speed) / 2 : speed;
                                    lastVideoProgressTime = now;
                                    lastVideoProgressBytes = downloaded;
                                }
                                task.progressLabel = "视频";
                                task.progressDownloadedBytes = downloaded;
                                task.progressTotalBytes = totalBytes;
                                sendProgressBroadcast(false);
                            }
                            fos.flush();
                        }

                        if (directVideoCancelled || videoRunId.get() != myRunId
                                || newCall.isCanceled()
                                || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                            return;
                        }
                        video.percent = 100;
                        task.progressDownloadedBytes = downloaded;
                        if (totalBytes <= 0L) {
                            task.progressTotalBytes = downloaded;
                        }
                        Logger.d("DownloadService", "onFinish: currentSize=" + downloaded);
                        Logger.d("DownloadService", "onFinish: targetPath=" + tempFile.getAbsolutePath());
                        saveVideo(video, task, Uri.fromFile(tempFile));
                        if (video.status == STATUS_DOWNLOADED && tempFile.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            tempFile.delete();
                        }
                        sendProgressBroadcast(true);
                        if (videoRunId.get() == myRunId && task == currTask
                                && task.status != STATUS_PAUSED && task.status != STATUS_COMPLETED) {
                            downloadNewVideo(task);
                        }
                        return;
                    }
                }
            } catch (IOException | IllegalArgumentException e) {
                if (directVideoCancelled || videoRunId.get() != myRunId
                        || (call != null && call.isCanceled())
                        || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                    return;
                }
                onDirectVideoError(video, task, e.getMessage(), false, null, myRunId);
            } finally {
                synchronized (taskLock) {
                    if (activeVideoCall == call) {
                        activeVideoCall = null;
                        activeVideoTempFile = null;
                    }
                }
            }
        }, "direct-video-download").start();
    }

    private void saveVideo(Video video, DownloadTask task, Uri uri) {
        saveVideoWithExt(video, task, uri, "mp4");
    }

    private void saveVideoWithExt(Video video, DownloadTask task, Uri uri, String postfix) {
        try {
            DocumentFile documentFile;
            File file = new File(uri.getPath());
            String fileName = getFileName(video.vid, task.collection.videos.size());
            fileName += "." + (TextUtils.isEmpty(postfix) ? "mp4" : postfix);
            String[] pathParts = splitTaskPath(task.path);
            documentFile = FileHelper.createFileIfNotExist(fileName, pathParts[0], pathParts[1]);
            Logger.d("DownloadService", "saveVideo : documentFile : " + documentFile);
            if (documentFile == null || !FileHelper.writeFromFile(file, documentFile)) {
                throw new IOException("saveVideo failed");
            }
            Logger.d("DownloadService", "saveVideo : done : " + documentFile.getUri().toString());
            video.vlink = documentFile.getUri().toString();
            video.status = STATUS_DOWNLOADED;
            updateTaskInDb(task);
        } catch (IOException e) {
            task.status = STATUS_PAUSED;
            video.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast("保存失败，请重新设置下载目录");
        }
    }

    private void completeTask(final DownloadTask task) {
        task.status = STATUS_COMPLETED;
        Calendar calendar = Calendar.getInstance();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
        task.collection.datetime = dateFormat.format(calendar.getTime());
        task.collection.gid = 0;
        updateTaskInDb(task);
        sendAppBroadcast(new Intent(ON_COMPLETE));
        MobclickAgent.onEvent(mContext, "DownloadTaskCompleted");
        try {
            String[] pathParts = splitTaskPath(task.path);
            FileHelper.createFileIfNotExist("detail.txt", pathParts[0], pathParts[1]);
            FileHelper.writeString(HViewerApplication.getGson().toJson(task), "detail.txt", pathParts[0], pathParts[1]);
        } catch (IOException ignored) {
        }
    }

    private boolean hasPendingEmbedVideos(DownloadTask task) {
        if (task.collection == null || task.collection.videos == null)
            return false;
        for (Video video : task.collection.videos) {
            if (video.vlink != null && (video.vlink.startsWith("file://")
                    || video.vlink.startsWith("content://"))) {
                video.status = STATUS_DOWNLOADED;
            } else if (!TextUtils.isEmpty(video.content)) {
                return true;
            }
        }
        return false;
    }

    private String galleryUrl(DownloadTask task) {
        try {
            return task.collection.site.getGalleryUrl(
                    task.collection.idCode, 0, task.collection.pictures);
        } catch (Exception e) {
            return task.collection.referer;
        }
    }

    // embed 视频真下载：顺序下每个视频（分片拼接），失败明确报错并暂停，
    // 图片已下完不受影响；重新开始任务可断点续传视频分片。
    private void downloadEmbedVideos(final DownloadTask task) {
        final long myRunId;
        synchronized (taskLock) {
            if (embedCancelled || currTask != task || task.status != DownloadTask.STATUS_GETTING) {
                return;
            }
            myRunId = videoRunId.incrementAndGet();
        }
        new Thread(() -> {
            EmbedVideoDownloader downloader = new EmbedVideoDownloader();
            synchronized (taskLock) {
                if (embedCancelled || videoRunId.get() != myRunId
                        || currTask != task || task.status != DownloadTask.STATUS_GETTING) {
                    return;
                }
                activeEmbedDownloader = downloader;
            }
            try {
                for (Video video : task.collection.videos) {
                    if (embedCancelled || videoRunId.get() != myRunId || currTask != task)
                        return;
                    if (video.vlink != null && (video.vlink.startsWith("file://")
                            || video.vlink.startsWith("content://"))) {
                        video.status = STATUS_DOWNLOADED;
                        video.percent = 100;
                        continue;
                    }
                    if (TextUtils.isEmpty(video.content))
                        continue;
                    video.status = STATUS_DOWNLOADING;
                    updateTaskInDb(task);
                    sendProgressBroadcast(true);
                    File tempFile = new File(cachePath,
                            "embed_" + Math.abs((task.path + video.content).hashCode())
                                    + "_" + video.vid + ".ts");
                    try {
                        downloader.download(video.content, galleryUrl(task), tempFile,
                                new EmbedVideoDownloader.Listener() {
                                    @Override
                                    public void onProgress(int percent, long downloadedBytes,
                                                           long totalBytes, long speedBps) {
                                        if (videoRunId.get() != myRunId) return;
                                        video.percent = percent;
                                        task.progressLabel = "视频";
                                        task.progressDownloadedBytes = downloadedBytes;
                                        task.progressTotalBytes = totalBytes;
                                        task.progressSpeedBps = speedBps;
                                        sendProgressBroadcast(false);
                                    }

                                    @Override
                                    public boolean isCancelled() {
                                        return embedCancelled || videoRunId.get() != myRunId || currTask != task;
                                    }
                                });
                    } catch (EmbedVideoDownloader.EmbedDownloadException e) {
                        if (videoRunId.get() != myRunId || currTask != task) return;
                        video.status = STATUS_WAITING;
                        if ("cancelled".equals(e.getMessage()) || embedCancelled) {
                            updateTaskInDb(task);
                            return;
                        }
                        AppLog.append("embed", "download final failure vid=" + video.vid
                                + " url=" + AppLog.safeUrl(video.content) + " " + e.getMessage());
                        task.status = STATUS_PAUSED;
                        updateTaskInDb(task);
                        sendFailureBroadcast(e.getMessage());
                        return;
                    } catch (Exception e) {
                        if (embedCancelled || videoRunId.get() != myRunId || currTask != task) return;
                        AppLog.append("embed", "download final failure vid=" + video.vid
                                + " url=" + AppLog.safeUrl(video.content) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        video.status = STATUS_WAITING;
                        task.status = STATUS_PAUSED;
                        updateTaskInDb(task);
                        sendFailureBroadcast("视频下载失败，请检查网络连接");
                        return;
                    }
                    if (embedCancelled || videoRunId.get() != myRunId || currTask != task)
                        return;
                    if (!saveEmbedVideo(video, task, tempFile))
                        return;
                    tempFile.delete();
                }
                boolean shouldComplete = false;
                synchronized (taskLock) {
                    if (!embedCancelled && videoRunId.get() == myRunId
                            && currTask == task && task.status != STATUS_COMPLETED) {
                        task.status = STATUS_COMPLETED;
                        shouldComplete = true;
                    }
                }
                if (shouldComplete) {
                    completeTask(task);
                }
            } finally {
                synchronized (taskLock) {
                    if (activeEmbedDownloader == downloader) {
                        activeEmbedDownloader = null;
                    }
                }
            }
        }, "embed-video-download").start();
    }

    private boolean saveEmbedVideo(Video video, DownloadTask task, File tempFile) {
        try {
            String fileName = "video" + video.vid + ".ts";
            String[] pathParts = splitTaskPath(task.path);
            DocumentFile documentFile = FileHelper.createFileIfNotExist(fileName, pathParts[0], pathParts[1]);
            if (documentFile == null || !FileHelper.writeFromFile(tempFile, documentFile)) {
                throw new IOException("saveEmbedVideo failed");
            }
            video.vlink = documentFile.getUri().toString();
            video.status = STATUS_DOWNLOADED;
            video.percent = 100;
            updateTaskInDb(task);
            sendProgressBroadcast(true);
            return true;
        } catch (IOException e) {
            task.status = STATUS_PAUSED;
            video.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast("视频保存失败，请重新设置下载目录");
            return false;
        }
    }

    private void downloadNewPage(final DownloadTask task) {
        if (task == null || task.collection == null) {
            return;
        }
        if (task.collection.pictures == null || task.collection.pictures.size() == 0) {
            task.status = STATUS_PAUSED;
            updateTaskInDb(task);
            sendFailureBroadcast(isEmbedVideo(task)
                    ? "该图册只有内嵌视频，无法下载"
                    : "图册中不含有任何图片");
            return;
        }
        Picture currPic = null;
        boolean isCompleted = true;
        boolean startEmbed = false;
        boolean shouldComplete = false;
        synchronized (taskLock) {
            if (task != currTask || task.status == STATUS_PAUSED || task.status == STATUS_COMPLETED) {
                return;
            }
            for (Picture picture : task.collection.pictures) {
                if (picture.status == STATUS_WAITING) {
                    currPic = picture;
                    currPic.status = STATUS_DOWNLOADING;
                    isCompleted = false;
                    break;
                } else if (picture.status == STATUS_DOWNLOADING) {
                    isCompleted = false;
                }
            }
            if (currPic == null && isCompleted) {
                if (task.wantsVideos() && isEmbedVideo(task) && hasPendingEmbedVideos(task)) {
                    // 图片下完再下视频，视频失败不拖垮图片
                    if (!embedVideoPhaseStarted) {
                        embedVideoPhaseStarted = true;
                        startEmbed = true;
                    }
                } else if (task.status != STATUS_COMPLETED) {
                    task.status = STATUS_COMPLETED;
                    shouldComplete = true;
                }
            }
        }

        if (currPic == null) {
            if (startEmbed) {
                downloadEmbedVideos(task);
            } else if (shouldComplete) {
                completeTask(task);
            }
            return;
        }
        final Picture picture = currPic;
        final Site site = task.collection.site;
        if (site == null) {
            picture.status = STATUS_WAITING;
            task.status = STATUS_PAUSED;
            updateTaskInDb(task);
            sendFailureBroadcast("站点信息缺失，无法下载");
            return;
        }

        boolean highRes = downloadHighRes();
        if (!TextUtils.isEmpty(picture.highRes) && highRes) {
            picture.retries = 0;
            loadPicture(picture, task, true);
        } else if (!TextUtils.isEmpty(picture.pic) && !highRes) {
            picture.retries = 0;
            loadPicture(picture, task, false);
        } else if (site.hasFlag(Site.FLAG_SINGLE_PAGE_BIG_PICTURE)
                && site.extraRule != null) {
            if (site.extraRule.pictureRule != null && site.extraRule.pictureRule.url != null)
                getPictureUrl(picture, task, site.extraRule.pictureRule.url, site.extraRule.pictureRule.highRes);
            else if (site.extraRule.pictureUrl != null)
                getPictureUrl(picture, task, site.extraRule.pictureUrl, site.extraRule.pictureHighRes);
        } else if (site.picUrlSelector != null) {
            getPictureUrl(picture, task, site.picUrlSelector, null);
        } else {
            picture.pic = picture.url;
            picture.retries = 0;
            loadPicture(picture, task, false);
        }
    }

    private void failPictureUrlResolve(Picture picture, DownloadTask task) {
        if (task == null || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
            return;
        }
        task.status = STATUS_PAUSED;
        if (picture != null && picture.status == STATUS_DOWNLOADING) {
            picture.status = STATUS_WAITING;
        }
        updateTaskInDb(task);
        sendFailureBroadcast("图片地址获取失败，请检查网络连接");
    }

    private void getPictureUrl(final Picture picture, final DownloadTask task, final Selector selector, final Selector highResSelector) {
        Logger.d("DownloadService", picture.url);
        if (Picture.hasPicPosfix(picture.url)) {
            picture.pic = picture.url;
            loadPicture(picture, task, false);
        } else
            //如果需要执行JS才能获取完整数据，则不得不使用webView来载入页面
            if (task.collection.site.hasFlag(Site.FLAG_JS_NEEDED_ALL)) {
                mainHandler.post(() -> {
                    if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                        return;
                    }
                    destroyQueuedWebView(picture.pid);
                    WebView webView = new WebView(mContext);
                    webViewsInQueue.put(picture.pid, webView);
                    pictureInQueue.put(picture.pid, picture);
                    WebSettings mWebSettings = webView.getSettings();
                    mWebSettings.setJavaScriptEnabled(true);
                    mWebSettings.setBlockNetworkImage(true);
                    mWebSettings.setDomStorageEnabled(true);
                    mWebSettings.setUserAgentString(getResources().getString(R.string.UA));
                    mWebSettings.setCacheMode(LOAD_CACHE_ELSE_NETWORK);
                    webView.addJavascriptInterface(this, "HtmlParser");

                    webView.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onReceivedError(WebView view, WebResourceRequest request,
                                                    WebResourceError error) {
                            if (request != null && !request.isForMainFrame()) return;
                            AppLog.append("webview", "download picture url onReceivedError pid="
                                    + picture.pid
                                    + " code=" + (error != null ? error.getErrorCode() : -1)
                                    + " desc=" + (error != null ? error.getDescription() : null)
                                    + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                            ? request.getUrl().toString() : picture.url));
                            if (pictureInQueue.remove(picture.pid) != null) {
                                destroyQueuedWebView(picture.pid);
                                failPictureUrlResolve(picture, task);
                            }
                        }

                        @Override
                        public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                        WebResourceResponse errorResponse) {
                            int status = errorResponse != null ? errorResponse.getStatusCode() : -1;
                            boolean mainFrame = request == null || request.isForMainFrame();
                            if (!mainFrame && status != 403 && status != 429 && status < 500) return;
                            AppLog.append("webview", "download picture url onReceivedHttpError pid="
                                    + picture.pid + " status=" + status
                                    + " mainFrame=" + mainFrame
                                    + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                            ? request.getUrl().toString() : picture.url));
                        }

                        @Override
                        public void onPageFinished(WebView view, String url) {
                            if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                                pictureInQueue.remove(picture.pid);
                                destroyQueuedWebView(picture.pid);
                                return;
                            }
                            if (!pictureInQueue.containsKey(picture.pid)) {
                                return;
                            }
                            boolean extra = selector != null && !selector.equals(task.collection.site.picUrlSelector);
                            view.loadUrl("javascript:window.HtmlParser.onResultGot(document.documentElement.outerHTML, " + picture.pid + ", " + extra + ");");
                            Logger.d("DownloadService", "onPageFinished");
                        }
                    });
                    webView.loadUrl(picture.url);
                    mainHandler.postDelayed(() -> {
                        if (pictureInQueue.remove(picture.pid) != null) {
                            AppLog.append("webview", "download picture url JS timeout 30s pid="
                                    + picture.pid + " url=" + AppLog.safeUrl(picture.url));
                            destroyQueuedWebView(picture.pid);
                            failPictureUrlResolve(picture, task);
                        } else {
                            destroyQueuedWebView(picture.pid);
                        }
                    }, 30000);
                });
                Logger.d("DownloadService", "WebView");
            } else
                HViewerHttpClient.get(picture.url, task.collection.site.getHeaders(), new HViewerHttpClient.OnResponseListener() {

                    @Override
                    public void onSuccess(String contentType, Object result) {
                        if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                            return;
                        }
                        if (contentType != null && contentType.contains("image")) {
                            picture.pic = picture.url;
                            if (result instanceof Bitmap)
                                savePicture(picture, task, result);
                            else
                                loadPicture(picture, task, false);
                        } else if (result == null || "".equals(result)) {
                            onFailure(null);
                        } else {
                            picture.pic = RuleParser.getPictureUrl((String) result, selector, picture.url);
                            picture.highRes = RuleParser.getPictureUrl((String) result, highResSelector, picture.url);
                            if (!TextUtils.isEmpty(picture.highRes) && downloadHighRes()) {
                                picture.retries = 0;
                                picture.referer = picture.url;
                                loadPicture(picture, task, true);
                            } else if (!TextUtils.isEmpty(picture.pic)) {
                                picture.retries = 0;
                                picture.referer = picture.url;
                                loadPicture(picture, task, false);
                            } else {
                                onFailure(null);
                            }
                        }
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                            return;
                        }
                        Logger.d("DownloadService", "picture.url : " + picture.url);
                        failPictureUrlResolve(picture, task);
                    }
                });
    }

    @JavascriptInterface
    public void onResultGot(String html, int pid, boolean extra) {
        Picture picture = pictureInQueue.remove(pid);
        destroyQueuedWebView(pid);
        DownloadTask activeTask = currTask;
        if (picture == null || activeTask == null || activeTask.status != DownloadTask.STATUS_GETTING
                || activeTask.collection == null || activeTask.collection.site == null)
            return;
        Site site = activeTask.collection.site;
        Selector selector = site.picUrlSelector;
        Selector highResSelector = null;
        if (extra && site.extraRule != null) {
            if (site.extraRule.pictureRule != null && site.extraRule.pictureRule.url != null) {
                selector = site.extraRule.pictureRule.url;
                highResSelector = site.extraRule.pictureRule.highRes;
            } else {
                selector = site.extraRule.pictureUrl;
                highResSelector = site.extraRule.pictureHighRes;
            }
        }
        picture.pic = RuleParser.getPictureUrl(html, selector, picture.url);
        picture.highRes = RuleParser.getPictureUrl(html, highResSelector, picture.url);
        if (!TextUtils.isEmpty(picture.highRes) && downloadHighRes()) {
            picture.retries = 0;
            picture.referer = picture.url;
            loadPicture(picture, activeTask, true);
        } else if (!TextUtils.isEmpty(picture.pic)) {
            picture.retries = 0;
            picture.referer = picture.url;
            loadPicture(picture, activeTask, false);
        } else {
            Logger.d("DownloadService", "apiUrl : " + picture.url);
            failPictureUrlResolve(picture, activeTask);
        }
    }

    // 图片下载失败统一处理：重试几次后明确报错暂停，不假死在 0%
    private void onPictureDownloadFailure(final Picture picture, final DownloadTask task,
                                          final boolean highRes, String message) {
        if (task == null || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
            return;
        }
        if (picture.retries < 5) {
            int delay = 1000 * picture.retries;
            picture.retries++;
            picture.status = STATUS_DOWNLOADING;
            mainHandler.postDelayed(() -> {
                if (task == currTask && task.status == DownloadTask.STATUS_GETTING) {
                    loadPicture(picture, task, highRes);
                }
            }, delay);
        } else {
            AppLog.append("download", "picture final failure pid=" + picture.pid
                    + " highRes=" + highRes + " retriesExhausted url="
                    + AppLog.safeUrl(highRes ? picture.highRes : picture.pic)
                    + " page=" + AppLog.safeUrl(picture.url) + " error=" + message);
            picture.retries = 0;
            task.status = STATUS_PAUSED;
            picture.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast(message);
        }
    }

    private void loadPicture(final Picture picture, final DownloadTask task, final boolean highRes) {
        if (task == null || task != currTask || task.status != DownloadTask.STATUS_GETTING) {
            return;
        }
        String url = (highRes) ? picture.highRes : picture.pic;
        Logger.d("DownloadService", "loadPicture pic : " + picture.pic);
        Logger.d("DownloadService", "loadPicture highRes : " + picture.highRes);
        Logger.d("DownloadService", "loadPicture apiUrl : " + url);
        if (TextUtils.isEmpty(url)) {
            // 原逻辑 ImageLoader 对空 URL 直接 return 无回调，任务会假死
            picture.retries = 5;
            onPictureDownloadFailure(picture, task, highRes, "图片地址为空，无法下载");
            return;
        }
        String cookie = (task.collection != null && task.collection.site != null)
                ? task.collection.site.cookie : null;
        ImageLoader.fetchImageBytes(getApplicationContext(), url, cookie, picture.referer,
                new ImageLoader.ImageBytesCallback() {
                    private final DownloadTask myTask = task;

                    @Override
                    public void onSuccess(byte[] bytes) {
                        if (bytes != null && bytes.length > 0) {
                            savePicture(picture, myTask, bytes);
                        } else {
                            onPictureDownloadFailure(picture, myTask, highRes,
                                    "图片下载失败，也许您需要代理");
                        }
                    }

                    @Override
                    public void onFailure(Throwable error) {
                        onPictureDownloadFailure(picture, myTask, highRes,
                                "图片下载失败，也许您需要代理");
                    }
                });
    }

    private void savePicture(Picture picture, DownloadTask task, Object pic) {
        try {
            if (task == null || task.collection == null || task.collection.pictures == null) {
                return;
            }
            DocumentFile documentFile;
            String[] pathParts = splitTaskPath(task.path);
            if (pic instanceof Bitmap) {
                String fileName = getFileName(picture.pid, task.collection.pictures.size());
                fileName += ".jpg";
                documentFile = FileHelper.createFileIfNotExist(fileName, pathParts[0], pathParts[1]);
                if (documentFile == null)
                    throw new IOException("cannot create file");
                FileHelper.saveBitmapToFile((Bitmap) pic, documentFile);
            } else if (pic instanceof byte[]) {
                byte[] bytes = (byte[]) pic;
                String fileName = getFileName(picture.pid, task.collection.pictures.size());
                String postfix = FileType.getFileType(bytes, FileType.TYPE_IMAGE);
                fileName += "." + postfix;
                documentFile = FileHelper.createFileIfNotExist(fileName, pathParts[0], pathParts[1]);
                if (!FileHelper.writeBytes(bytes, documentFile)) {
                    throw new IOException();
                }
            } else
                throw new IOException("unknown picture type");
            if (documentFile == null)
                throw new IOException("cannot create file");
            if (picture.pid == 1) {
                task.collection.cover = documentFile.getUri().toString();
            }
            // 图片具体进度：按本会话平均大小估算已下/总量，速度为本会话平均
            long savedBytes = (pic instanceof byte[])
                    ? ((byte[]) pic).length
                    : (pic instanceof Bitmap) ? ((Bitmap) pic).getByteCount() : 0;
            boolean forceProgress = false;
            synchronized (taskLock) {
                picture.thumbnail = documentFile.getUri().toString();
                picture.pic = documentFile.getUri().toString();
                picture.retries = 0;
                picture.status = STATUS_DOWNLOADED;
                if (savedBytes > 0 && task == currTask) {
                    picSessionBytes += savedBytes;
                    picSessionCount++;
                    long avg = picSessionBytes / picSessionCount;
                    int doneCount = task.getDownloadedPictureCount();
                    int totalCount = task.collection.pictures.size();
                    long elapsed = Math.max(1, System.currentTimeMillis() - picSessionStartTime);
                    task.progressLabel = "图片";
                    task.progressDownloadedBytes = avg * doneCount;
                    task.progressTotalBytes = avg * totalCount;
                    task.progressSpeedBps = picSessionBytes * 1000 / elapsed;
                    forceProgress = doneCount >= totalCount;
                }
            }
            sendProgressBroadcast(forceProgress);
            if (task == currTask && task.status != STATUS_PAUSED && task.status != STATUS_COMPLETED) {
                downloadNewPage(task);
            }

            //Log.d("DownloadManager", "picture.pid = " + picture.pid);
        } catch (IOException e) {
            AppLog.append("download", "picture save failed pid=" + picture.pid + " "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            task.status = STATUS_PAUSED;
            picture.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast("保存失败，请重新设置下载目录");
        } catch (OutOfMemoryError error) {
            AppLog.append("download", "picture save failed pid=" + picture.pid + " OutOfMemoryError");
            task.status = STATUS_PAUSED;
            picture.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast("保存失败（内存不足），请重试");
        }
    }

    private String getFileName(int id, int size) {
        String fileName;
        if (size >= 1000) {
            fileName = String.format("%04d", id);
        } else if (size >= 100) {
            fileName = String.format("%03d", id);
        } else if (size >= 10) {
            fileName = String.format("%02d", id);
        } else {
            fileName = id + "";
        }
        return fileName;
    }

    @Override
    public IBinder onBind(Intent intent) {
        if (binder == null)
            binder = new DownloadBinder();
        return binder;
    }

    @Override
    public void onCreate() {
        super.onCreate();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        pause();
        mainHandler.removeCallbacksAndMessages(null);
        destroyAllQueuedWebViews();
        if (holder != null) {
            holder.onDestroy();
            holder = null;
        }
    }

    public class DownloadBinder extends Binder {

        public void start(DownloadTask task) {
            DownloadService.this.start(task);
        }

        public void restart(DownloadTask task) {
            DownloadService.this.restart(task);
        }

        public void pause() {
            DownloadService.this.pause();
        }

        public void stop() {
            DownloadService.this.stop();
        }

        public DownloadTask getCurrTask() {
            return DownloadService.this.getCurrTask();
        }
    }

}
