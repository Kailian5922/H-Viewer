package ml.puredark.hviewer.ui.activities;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import com.umeng.analytics.MobclickAgent;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.CollectionComposeHost;

/**
 * 已下载画册详情页（纯原生 Jetpack Compose）。
 */
public class DownloadTaskActivity extends BaseActivity {

    private DownloadTask task;
    private FavouriteHolder favouriteHolder;
    private CollectionComposeHost.Controller composeController;
    private int startPage;
    private boolean reparsingVideos = false;
    private int pendingVideoIndex = -1;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean activityDestroyed = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (HViewerApplication.temp instanceof DownloadTask)
            task = (DownloadTask) HViewerApplication.temp;

        if (task == null || task.collection == null) {
            finish();
            return;
        }

        if (task.collection.site != null) {
            parseUrl(task.collection.site.galleryUrl);
        }
        if (task.collection.pictures == null) task.collection.pictures = new ArrayList<>();
        if (task.collection.videos == null) task.collection.videos = new ArrayList<>();

        composeController = new CollectionComposeHost.Controller(this, false, false);
        composeController.updateCollection(task.collection,
                task.collection.site != null ? task.collection.site.title : "");
        composeController.updatePictures(task.collection.pictures);
        composeController.updateVideos(task.collection.videos);
        composeController.getShowVideoTab().setValue(isEmbedVideoSite() && !task.collection.videos.isEmpty());

        final LocalCollection initialCollection = task.collection;
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            favouriteHolder = new FavouriteHolder(getApplicationContext());
            final boolean isFav = favouriteHolder.isFavourite(initialCollection);
            mainHandler.post(() -> {
                if (!activityDestroyed && !isFinishing() && !isDestroyed() && composeController != null) {
                    composeController.getFavored().setValue(isFav);
                }
            });
        });

        composeController.attach(new CollectionComposeHost.Callbacks() {
            @Override
            public void onBack() {
                onBackPressed();
            }

            @Override
            public void onRefresh() {
                if (isEmbedVideoSite()) reparseVideos();
            }

            @Override
            public void onPictureClick(int index) {
                openPictureViewerActivity(index);
            }

            @Override
            public void onVideoClick(int index) {
                openVideoViewerByIndex(index);
            }

            @Override
            public void onTagClick(Tag tag) {
                Intent intent = new Intent(DownloadTaskActivity.this, MainActivity.class);
                intent.setAction("search");
                intent.putExtra("tag", tag);
                startActivity(intent);
                finish();
            }

            @Override
            public void onOpenBrowser() {
                openInBrowser();
            }

            @Override
            public void onFavor() {
                favor();
            }

            @Override
            public void onDownload() {
            }

            @Override
            public void onCopyText(String text) {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null && !TextUtils.isEmpty(text)) {
                    cm.setPrimaryClip(ClipData.newPlainText("text", text));
                    showSnackBar("已复制到剪贴板");
                }
            }
        });

        if (isEmbedVideoSite() && needsVideoReparse()) {
            reparseVideos();
        }
    }

    private void parseUrl(String url) {
        String pageStr = RuleParser.parseUrl(url).get("page");
        try {
            if (pageStr == null) {
                startPage = 0;
            } else {
                String[] pageStrs = pageStr.split(":");
                startPage = Integer.parseInt(pageStrs.length > 1 ? pageStrs[0] : pageStr);
            }
        } catch (NumberFormatException e) {
            startPage = 0;
        }
    }

    private void openPictureViewerActivity(int position) {
        HViewerApplication.temp = this;
        HViewerApplication.temp2 = task.collection.site;
        HViewerApplication.temp3 = task.collection;
        HViewerApplication.temp4 = task.collection.pictures;
        Intent intent = new Intent(this, PictureViewerActivity.class);
        intent.putExtra("position", position);
        startActivity(intent);
    }

    private boolean isEmbedVideoSite() {
        return task.collection.site != null
                && task.collection.site.hasFlag(Site.FLAG_EMBED_VIDEO);
    }

    private boolean needsVideoReparse() {
        if (task.collection.videos == null || task.collection.videos.isEmpty()) return true;
        for (Video video : task.collection.videos) {
            if (video == null || TextUtils.isEmpty(video.content) || !video.content.startsWith("http"))
                return true;
        }
        return false;
    }

    private String galleryUrl() {
        Site site = task.collection.site;
        try {
            return site.getGalleryUrl(task.collection.idCode, startPage, task.collection.pictures);
        } catch (Exception e) {
            return site != null ? site.indexUrl : "";
        }
    }

    private void reparseVideos() {
        if (reparsingVideos || !isEmbedVideoSite() || task.collection.site.galleryRule == null) return;
        reparsingVideos = true;
        composeController.getLoading().setValue(true);
        final Site site = task.collection.site;
        final String url = galleryUrl();
        final int cid = task.collection.cid;
        final String idCode = task.collection.idCode;
        final String title = task.collection.title;
        HViewerHttpClient.get(url, site.getHeaders(),
                site.hasFlag(Site.FLAG_POST_GALLERY), new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        if (activityDestroyed || isFinishing() || isDestroyed()) {
                            reparsingVideos = false;
                            return;
                        }
                        if (!(result instanceof String)) {
                            reparsingVideos = false;
                            composeController.getLoading().setValue(false);
                            onReparseFailed();
                            return;
                        }
                        final String html = (String) result;
                        bgExecutor.execute(() -> {
                            if (activityDestroyed) return;
                            Collection temp = new Collection(cid);
                            temp.idCode = idCode;
                            temp.title = title;
                            RuleParser.getCollectionDetail(temp, html, site.galleryRule, url);
                            final List<Video> parsedVideos = temp.videos;
                            mainHandler.post(() -> {
                                reparsingVideos = false;
                                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                                composeController.getLoading().setValue(false);
                                if (parsedVideos == null || parsedVideos.isEmpty()) {
                                    onReparseFailed();
                                    return;
                                }
                                task.collection.videos.clear();
                                task.collection.videos.addAll(parsedVideos);
                                composeController.updateVideos(task.collection.videos);
                                composeController.getShowVideoTab().setValue(true);
                                persistTaskAsync();
                                if (pendingVideoIndex >= 0) {
                                    int idx = pendingVideoIndex;
                                    pendingVideoIndex = -1;
                                    openVideoViewerByIndex(idx);
                                }
                            });
                        });
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        reparsingVideos = false;
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        composeController.getLoading().setValue(false);
                        onReparseFailed();
                    }
                });
    }

    private void onReparseFailed() {
        if (pendingVideoIndex >= 0) {
            pendingVideoIndex = -1;
            mainHandler.post(() -> {
                if (!activityDestroyed && !isFinishing() && !isDestroyed()) {
                    showSnackBar("视频地址解析失败，请稍后重试");
                }
            });
        }
    }

    private void persistTaskAsync() {
        final DownloadTask snapshot = task;
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            DownloadTaskHolder holder = null;
            try {
                holder = new DownloadTaskHolder(getApplicationContext());
                holder.updateDownloadTasks(snapshot);
            } catch (Exception ignored) {
            } finally {
                if (holder != null) holder.onDestroy();
            }
        });
    }

    private void openVideoViewerByIndex(int videoIndex) {
        if (videoIndex < 0 || videoIndex >= task.collection.videos.size()) return;
        Video video = task.collection.videos.get(videoIndex);
        if (video == null || TextUtils.isEmpty(video.content) || !video.content.startsWith("http")) {
            if (isEmbedVideoSite()) {
                pendingVideoIndex = videoIndex;
                showSnackBar("正在重新解析视频地址...");
                reparseVideos();
                return;
            }
        }
        HViewerApplication.temp = video;
        Intent intent = new Intent(this, VideoViewerActivity.class);
        intent.putExtra("embedVideo", isEmbedVideoSite());
        intent.putExtra("siteFlags", task.collection.site != null && task.collection.site.flag != null
                ? task.collection.site.flag : "");
        if (video != null && !TextUtils.isEmpty(video.vlink) && video.vlink.startsWith("file:")) {
            intent.putExtra("localVideo", video.vlink);
        }
        intent.putExtra("embedReferer", galleryUrl());
        startActivity(intent);
    }

    private void openInBrowser() {
        final String url = galleryUrl();
        Intent intent = new Intent(Intent.ACTION_VIEW);
        Uri contentUrl = Uri.parse(url);
        if (contentUrl != null && !TextUtils.isEmpty(url)) {
            intent.setData(contentUrl);
            try {
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", url));
                showSnackBar("没有可调用的浏览器，网址已复制到剪贴板");
            }
            MobclickAgent.onEvent(HViewerApplication.mContext, "SwitchToBrowser");
        } else {
            showSnackBar("网址为空！");
        }
    }

    private void favor() {
        final LocalCollection target = task != null ? task.collection : null;
        if (target == null) return;
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            if (favouriteHolder == null) {
                favouriteHolder = new FavouriteHolder(getApplicationContext());
            }
            if (favouriteHolder.isFavourite(target)) {
                favouriteHolder.removeFavourite(target);
                mainHandler.post(() -> {
                    if (activityDestroyed || isFinishing() || isDestroyed()) return;
                    showSnackBar("已取消收藏");
                    if (composeController != null) composeController.getFavored().setValue(false);
                });
            } else {
                final int cid = favouriteHolder.addFavourite(new LocalCollection(target, target.site));
                mainHandler.post(() -> {
                    if (activityDestroyed || isFinishing() || isDestroyed()) return;
                    if (cid >= 0) {
                        target.cid = cid;
                        showSnackBar("收藏成功！");
                    }
                    if (composeController != null) composeController.getFavored().setValue(true);
                });
            }
        });
        MobclickAgent.onEvent(HViewerApplication.mContext, "FavorCollection");
    }

    @Override
    public void onDestroy() {
        activityDestroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        dbExecutor.execute(() -> {
            if (favouriteHolder != null) favouriteHolder.onDestroy();
        });
        dbExecutor.shutdown();
        super.onDestroy();
    }
}
