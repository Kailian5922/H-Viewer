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
import androidx.documentfile.provider.DocumentFile;
import android.text.TextUtils;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.facebook.common.memory.PooledByteBuffer;
import com.facebook.common.references.CloseableReference;
import com.facebook.datasource.BaseDataSubscriber;
import com.facebook.datasource.DataSource;
import com.lzy.okgo.OkGo;
import com.lzy.okgo.request.GetRequest;
import com.lzy.okserver.download.DownloadInfo;
import com.lzy.okserver.listener.DownloadListener;
import com.umeng.analytics.MobclickAgent;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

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
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.FileType;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import okhttp3.MediaType;
import okhttp3.Response;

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

    private DownloadBinder binder;

    private DownloadTaskHolder holder = new DownloadTaskHolder(mContext);

    private volatile DownloadTask currTask;
    //    private BaseDownloadTask videoTask;
    private DownloadInfo currInfo;
    private com.lzy.okserver.download.DownloadManager downloadManager = com.lzy.okserver.download.DownloadService.getDownloadManager();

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

    public void start(final DownloadTask task) {
        pauseNoBrocast();
        synchronized (taskLock) {
            currTask = task;
            embedCancelled = false;
            embedVideoPhaseStarted = false;
            picSessionBytes = 0;
            picSessionCount = 0;
            picSessionStartTime = System.currentTimeMillis();
            pictureInQueue.clear();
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
            for (Video video : task.collection.videos) {
                video.vlink = null;
                video.percent = 0;
                DownloadInfo downloadInfo = downloadManager.getDownloadInfo(video.content);
                if (downloadInfo != null) {
                    downloadManager.pauseTask(downloadInfo.getTaskKey());
                    downloadManager.removeTask(downloadInfo.getTaskKey());
                    Logger.d("DownloadService", "removeTask");
                }
            }
        }
        start(task);
    }

    public void pause() {
        embedCancelled = true;
        mainHandler.removeCallbacksAndMessages(null);
        destroyAllQueuedWebViews();
        DownloadTask pausedTask;
        synchronized (taskLock) {
            pausedTask = currTask;
            if (pausedTask != null && pausedTask.status != STATUS_COMPLETED) {
                pausedTask.status = STATUS_PAUSED;
                if (currInfo != null) {
                    downloadManager.pauseTask(currInfo.getTaskKey());
                    currInfo = null;
                }
                if (pausedTask.collection != null && pausedTask.collection.videos != null) {
                    for (Video video : pausedTask.collection.videos)
                        video.status = STATUS_WAITING;
                }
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
        mainHandler.removeCallbacksAndMessages(null);
        destroyAllQueuedWebViews();
        DownloadTask pausedTask;
        synchronized (taskLock) {
            pausedTask = currTask;
            if (pausedTask != null && pausedTask.status != STATUS_COMPLETED) {
                pausedTask.status = STATUS_PAUSED;
                if (currInfo != null) {
                    downloadManager.pauseTask(currInfo.getTaskKey());
                    currInfo = null;
                }
                if (pausedTask.collection != null && pausedTask.collection.videos != null) {
                    for (Video video : pausedTask.collection.videos)
                        video.status = STATUS_WAITING;
                }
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
        pauseNoBrocast();
        currTask = null;
        if (currInfo != null) {
            downloadManager.pauseTask(currInfo.getTaskKey());
            downloadManager.removeTask(currInfo.getTaskKey());
            currInfo = null;
        }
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

    private void getVideoUrl(final Video video, final DownloadTask task) {
        Logger.d("DownloadService", "getVideoUrl: video.content = " + video.content);
        if (task == null || task.collection == null || task.collection.site == null) {
            if (task != null) {
                task.status = STATUS_PAUSED;
                updateTaskInDb(task);
            }
            sendFailureBroadcast("视频地址获取失败，请检查网络连接");
            return;
        }
        new Thread(() -> {
            Response response = HViewerHttpClient.getResponseHeader(video.content, task.collection.site.getHeaders());
            if (response == null) {
                task.status = STATUS_PAUSED;
                updateTaskInDb(task);
                sendFailureBroadcast("视频地址获取失败，请检查网络连接");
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
            if (contentType != null && "video".equals(contentType.type())) {
                video.vlink = finalUrl;
                Logger.d("DownloadService", "realUrl=" + video.vlink);
                video.retries = 0;
                loadVideo(video, task);
            } else {
                HViewerHttpClient.get(video.content, task.collection.site.getHeaders(), new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        if (result == null || "".equals(result) || !(result instanceof String)) {
                            onFailure(null);
                        } else {
                            String html = (String) result;
                            List<String> videoUrls = RuleParser.getVideoUrl(html, video.content);
                            if (videoUrls.size() <= 0) {
                                onFailure(null);
                            } else {
                                new Thread(() -> {
                                    String realUrl = null;
                                    if (videoUrls.size() == 1) {
                                        realUrl = videoUrls.get(0);
                                        Logger.d("DownloadService", "videoUrl=" + videoUrls.get(0));
                                    } else {
                                        long maxSize = 0;
                                        for (String videoUrl : videoUrls) {
                                            Logger.d("DownloadService", "videoUrl=" + videoUrl);
                                            long size = HViewerHttpClient.getContentLength(videoUrl, task.collection.site.getHeaders());
                                            if (size == 0)
                                                continue;
                                            if (size > maxSize) {
                                                maxSize = size;
                                                realUrl = videoUrl;
                                            }
                                            Logger.d("DownloadService", "size=" + size);
                                        }
                                    }
                                    if (realUrl == null) {
                                        onFailure(null);
                                        return;
                                    }
                                    video.vlink = realUrl;
                                    Logger.d("DownloadService", "realUrl=" + realUrl);
                                    video.retries = 0;
                                    loadVideo(video, task);
                                }).start();
                            }
                        }
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        task.status = STATUS_PAUSED;
                        updateTaskInDb(task);
                        Logger.d("DownloadService", "video.content : " + video.content);
                        sendFailureBroadcast("视频地址获取失败，请检查网络连接");
                    }
                });
            }
        }).start();
    }

    private void loadVideo(final Video video, final DownloadTask task) {
        Logger.d("DownloadService", "loadVideo: video.vlink=" + video.vlink);
        if (task != currTask || task.status == STATUS_PAUSED || task.status == STATUS_COMPLETED) {
            return;
        }
        downloadManager.pauseAllTask();
        DownloadInfo downloadInfo = downloadManager.getDownloadInfo(video.content);
        if (downloadInfo != null) {
            Logger.d("DownloadService", "loadVideo: startExisted : ");
            downloadManager.addTask(downloadInfo.getTaskKey(), downloadInfo.getRequest(), downloadInfo.getListener());
            currInfo = downloadInfo;
        } else {
            Logger.d("DownloadService", "loadVideo: addNew");
            String dirName = DownloadManager.generateDirName(task.collection, 0);
            int i = 2;
            while (FileHelper.isFileExist(dirName, cachePath)) {
                dirName = DownloadManager.generateDirName(task.collection, i++);
            }
            downloadManager.setTargetFolder(cachePath + "/" + dirName);
            GetRequest request = OkGo.get(video.vlink);
            downloadManager.addTask(video.content, request, new DownloadListener() {
                @Override
                public void onProgress(DownloadInfo downloadInfo) {
                    long currentSize = downloadInfo.getDownloadLength();
                    float progress = downloadInfo.getProgress();
                    video.percent = Math.round(progress * 100);
                    long now = System.currentTimeMillis();
                    if (lastVideoProgressTime > 0 && now > lastVideoProgressTime
                            && currentSize >= lastVideoProgressBytes) {
                        long speed = (currentSize - lastVideoProgressBytes) * 1000
                                / (now - lastVideoProgressTime);
                        task.progressSpeedBps = task.progressSpeedBps > 0
                                ? (task.progressSpeedBps + speed) / 2 : speed;
                    }
                    lastVideoProgressTime = now;
                    lastVideoProgressBytes = currentSize;
                    task.progressLabel = "视频";
                    task.progressDownloadedBytes = currentSize;
                    task.progressTotalBytes = progress > 0
                            ? (long) (currentSize / progress) : 0;
                    sendProgressBroadcast(false);
                }

                @Override
                public void onFinish(DownloadInfo downloadInfo) {
                    new Thread(() -> {
                        long currentSize = downloadInfo.getDownloadLength();
                        Logger.d("DownloadService", "onFinish: currentSize=" + currentSize);
                        Logger.d("DownloadService", "onFinish: targetPath=" + downloadInfo.getTargetPath());
                        saveVideo(video, task, Uri.parse(downloadInfo.getTargetPath()));
                        sendProgressBroadcast(true);
                        if (task == currTask && task.status != STATUS_PAUSED && task.status != STATUS_COMPLETED) {
                            downloadNewVideo(task);
                        }
                    }).start();
                }

                @Override
                public void onError(DownloadInfo downloadInfo, String errorMsg, Exception e) {
                    if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                        return;
                    }
                    if (video.retries < 15) {
                        int delay = 1000 * video.retries;
                        video.retries++;
                        video.status = STATUS_DOWNLOADING;
                        mainHandler.postDelayed(() -> {
                            if (task == currTask && task.status == DownloadTask.STATUS_GETTING) {
                                loadVideo(video, task);
                            }
                        }, delay);
                    } else {
                        video.retries = 0;
                        task.status = STATUS_PAUSED;
                        video.status = STATUS_WAITING;
                        updateTaskInDb(task);
                        Logger.d("DownloadService", "video.content : " + video.content);
                        sendFailureBroadcast(errorMsg);
                    }
                }
            });
            currInfo = downloadManager.getDownloadInfo(video.content);
        }
    }

    private void saveVideo(Video video, DownloadTask task, Uri uri) {
        try {
            DocumentFile documentFile;
            File file = new File(uri.getPath());
            String fileName = getFileName(video.vid, task.collection.videos.size());
            String postfix = "mp4";
            fileName += "." + postfix;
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
        new Thread(() -> {
            EmbedVideoDownloader downloader = new EmbedVideoDownloader();
            for (Video video : task.collection.videos) {
                if (embedCancelled || currTask != task)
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
                                    video.percent = percent;
                                    task.progressLabel = "视频";
                                    task.progressDownloadedBytes = downloadedBytes;
                                    task.progressTotalBytes = totalBytes;
                                    task.progressSpeedBps = speedBps;
                                    sendProgressBroadcast(false);
                                }

                                @Override
                                public boolean isCancelled() {
                                    return embedCancelled || currTask != task;
                                }
                            });
                } catch (EmbedVideoDownloader.EmbedDownloadException e) {
                    video.status = STATUS_WAITING;
                    if ("cancelled".equals(e.getMessage())) {
                        updateTaskInDb(task);
                        return;
                    }
                    task.status = STATUS_PAUSED;
                    updateTaskInDb(task);
                    sendFailureBroadcast(e.getMessage());
                    return;
                } catch (Exception e) {
                    video.status = STATUS_WAITING;
                    task.status = STATUS_PAUSED;
                    updateTaskInDb(task);
                    sendFailureBroadcast("视频下载失败，请检查网络连接");
                    return;
                }
                if (!saveEmbedVideo(video, task, tempFile))
                    return;
                tempFile.delete();
            }
            boolean shouldComplete = false;
            synchronized (taskLock) {
                if (!embedCancelled && currTask == task && task.status != STATUS_COMPLETED) {
                    task.status = STATUS_COMPLETED;
                    shouldComplete = true;
                }
            }
            if (shouldComplete) {
                completeTask(task);
            }
        }).start();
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
                    WebSettings mWebSettings = webView.getSettings();
                    mWebSettings.setJavaScriptEnabled(true);
                    mWebSettings.setBlockNetworkImage(true);
                    mWebSettings.setDomStorageEnabled(true);
                    mWebSettings.setUserAgentString(getResources().getString(R.string.UA));
                    mWebSettings.setCacheMode(LOAD_CACHE_ELSE_NETWORK);
                    webView.addJavascriptInterface(this, "HtmlParser");

                    webView.setWebViewClient(new WebViewClient() {
                        @Override
                        public void onPageFinished(WebView view, String url) {
                            if (task != currTask || task.status != DownloadTask.STATUS_GETTING) {
                                destroyQueuedWebView(picture.pid);
                                return;
                            }
                            pictureInQueue.put(picture.pid, picture);
                            boolean extra = !selector.equals(task.collection.site.picUrlSelector);
                            view.loadUrl("javascript:window.HtmlParser.onResultGot(document.documentElement.outerHTML, " + picture.pid + ", " + extra + ");");
                            Logger.d("DownloadService", "onPageFinished");
                        }
                    });
                    webView.loadUrl(picture.url);
                    mainHandler.postDelayed(() -> {
                        pictureInQueue.remove(picture.pid);
                        destroyQueuedWebView(picture.pid);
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
                        if (result == null || "".equals(result)) {
                            onFailure(null);
                        } else if (contentType != null && contentType.contains("image")) {
                            picture.pic = picture.url;
                            if (result instanceof Bitmap)
                                savePicture(picture, task, result);
                            else
                                loadPicture(picture, task, false);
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
                        task.status = STATUS_PAUSED;
                        picture.status = STATUS_WAITING;
                        updateTaskInDb(task);
                        Logger.d("DownloadService", "picture.url : " + picture.url);
                        sendFailureBroadcast("图片地址获取失败，请检查网络连接");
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
        Selector selector = (extra && site.extraRule != null) ? site.extraRule.pictureUrl : site.picUrlSelector;
        Selector highResSelector = (extra && site.extraRule != null) ? site.extraRule.pictureHighRes : null;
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
            activeTask.status = STATUS_PAUSED;
            picture.status = STATUS_WAITING;
            updateTaskInDb(activeTask);
            Logger.d("DownloadService", "apiUrl : " + picture.url);
            sendFailureBroadcast("图片地址获取失败，请检查网络连接");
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
        ImageLoader.loadResourceFromUrl(getApplicationContext(), url, cookie, picture.referer,
                new BaseDataSubscriber<CloseableReference<PooledByteBuffer>>() {
                    private final DownloadTask myTask = task;

                    @Override
                    protected void onNewResultImpl(DataSource<CloseableReference<PooledByteBuffer>> dataSource) {
                        if (!dataSource.isFinished()) {
                            return;
                        }
                        CloseableReference<PooledByteBuffer> ref = dataSource.getResult();
                        if (ref != null) {
                            try {
                                PooledByteBuffer imageBuffer = ref.get();
                                savePicture(picture, myTask, imageBuffer);
                            } finally {
                                CloseableReference.closeSafely(ref);
                            }
                        } else {
                            onPictureDownloadFailure(picture, myTask, highRes,
                                    "图片下载失败，也许您需要代理");
                        }
                    }

                    @Override
                    protected void onFailureImpl(DataSource<CloseableReference<PooledByteBuffer>> dataSource) {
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
            } else if (pic instanceof PooledByteBuffer) {
                PooledByteBuffer buffer = (PooledByteBuffer) pic;
                byte[] bytes = new byte[buffer.size()];
                buffer.read(0, bytes, 0, buffer.size());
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
            long savedBytes = (pic instanceof PooledByteBuffer)
                    ? ((PooledByteBuffer) pic).size()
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
            e.printStackTrace();
            task.status = STATUS_PAUSED;
            picture.status = STATUS_WAITING;
            updateTaskInDb(task);
            sendFailureBroadcast("保存失败，请重新设置下载目录");
        } catch (OutOfMemoryError error) {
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
