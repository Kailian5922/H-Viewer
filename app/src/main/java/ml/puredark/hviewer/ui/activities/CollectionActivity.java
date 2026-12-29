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
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AlertDialog;

import com.umeng.analytics.MobclickAgent;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Comment;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Rule;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.dataholders.HistoryHolder;
import ml.puredark.hviewer.dataholders.SiteTagHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.CollectionComposeHost;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK;

/**
 * 画册详情页（纯原生 Jetpack Compose）。
 */
public class CollectionActivity extends BaseActivity {

    private Site site;
    private Collection collection;
    private LocalCollection myCollection;

    private final List<Picture> pictureList = new ArrayList<>();
    private final List<Video> videoList = new ArrayList<>();
    private final List<Comment> commentList = new ArrayList<>();

    private boolean flagSetNull = false;
    private PictureViewerActivity pictureViewerActivity;
    private CollectionComposeHost.Controller composeController;

    private boolean onePic = false;
    private boolean onePage = false;
    private int startPage;
    private int currPage;

    private boolean isIndexComplete = false;
    private boolean refreshing = true;
    private boolean secondLevelEntered = false;
    private int fetchGeneration = 0;

    private WebView mWebView;
    private DownloadManager manager;
    private HistoryHolder historyHolder;
    private FavouriteHolder favouriteHolder;
    private SiteTagHolder siteTagHolder;
    private String currGalleryUrl;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean activityDestroyed = false;
    private Runnable jsFinishRunnable;
    private Runnable webTimeoutRunnable;
    private boolean favorInFlight = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (HViewerApplication.temp instanceof Site)
            site = (Site) HViewerApplication.temp;
        if (HViewerApplication.temp2 instanceof Collection)
            collection = (Collection) HViewerApplication.temp2;

        if (site == null || collection == null) {
            finish();
            return;
        }
        myCollection = new LocalCollection(collection, site);
        currGalleryUrl = site.galleryUrl;
        manager = new DownloadManager(this);

        parseUrl(site.galleryUrl);
        onePic = (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_ONE_PIC_GALLERY, false);
        onePage &= !site.hasFlag(Site.FLAG_SECOND_LEVEL_GALLERY);

        if (collection.pictures != null) pictureList.addAll(collection.pictures);
        if (collection.videos != null) videoList.addAll(collection.videos);
        if (collection.comments != null) commentList.addAll(collection.comments);

        composeController = new CollectionComposeHost.Controller(this, true, commentEnabled());
        composeController.updateCollection(myCollection, site.title);
        composeController.updatePictures(pictureList);
        composeController.updateVideos(videoList);
        composeController.getShowVideoTab().setValue(isEmbedVideoSite() && !videoList.isEmpty());
        composeController.getLoading().setValue(true);

        if (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_GALLERY)) {
            mWebView = new WebView(this);
            WebSettings mWebSettings = mWebView.getSettings();
            mWebSettings.setJavaScriptEnabled(true);
            mWebSettings.setBlockNetworkImage(true);
            mWebSettings.setDomStorageEnabled(true);
            mWebSettings.setUserAgentString(getResources().getString(R.string.UA));
            mWebSettings.setCacheMode(LOAD_CACHE_ELSE_NETWORK);
            mWebSettings.setAllowUniversalAccessFromFileURLs(true);
            mWebView.addJavascriptInterface(this, "HtmlParser");
            composeController.getHeadlessWebView().setValue(mWebView);
        }

        composeController.attach(new CollectionComposeHost.Callbacks() {
            @Override
            public void onBack() {
                onBackPressed();
            }

            @Override
            public void onRefresh() {
                fetchGeneration++;
                secondLevelEntered = false;
                currGalleryUrl = site.galleryUrl;
                parseUrl(currGalleryUrl);
                onePage &= !site.hasFlag(Site.FLAG_SECOND_LEVEL_GALLERY);
                cancelJsPending();
                currPage = startPage;
                isIndexComplete = false;
                refreshing = true;
                composeController.getLoading().setValue(true);
                getCollectionDetail(currPage);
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
                // MainActivity records this detail in its nav stack so
                // back from the tag search returns here. temp/temp2 may
                // have been cleared by the picture viewer, so reset them.
                HViewerApplication.temp = site;
                HViewerApplication.temp2 = collection;
                Intent intent = new Intent(CollectionActivity.this, MainActivity.class);
                intent.setAction("search");
                intent.putExtra("tag", tag);
                intent.putExtra("returnToCollection", true);
                startActivity(intent);
                finish();
            }

            @Override
            public void onOpenBrowser() {
                viewInBrowser();
            }

            @Override
            public void onFavor() {
                favor();
            }

            @Override
            public void onDownload() {
                download();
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

        final LocalCollection initialSnapshot = myCollection;
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            historyHolder = new HistoryHolder(getApplicationContext());
            favouriteHolder = new FavouriteHolder(getApplicationContext());
            siteTagHolder = new SiteTagHolder(getApplicationContext());
            final boolean isFav = favouriteHolder.isFavourite(initialSnapshot);
            historyHolder.addHistory(initialSnapshot);
            mainHandler.post(() -> {
                if (!activityDestroyed && !isFinishing() && !isDestroyed() && composeController != null) {
                    composeController.getFavored().setValue(isFav);
                }
            });
        });

        getCollectionDetail(startPage);

        if (onePic && site.hasFlag(Site.FLAG_ONE_PIC_GALLERY)) {
            openPictureViewerActivity(0);
        }
    }

    private void cancelJsPending() {
        if (jsFinishRunnable != null) {
            mainHandler.removeCallbacks(jsFinishRunnable);
            jsFinishRunnable = null;
        }
        if (webTimeoutRunnable != null) {
            mainHandler.removeCallbacks(webTimeoutRunnable);
            webTimeoutRunnable = null;
        }
        if (mWebView != null) {
            try {
                mWebView.stopLoading();
            } catch (Throwable ignored) {}
        }
    }

    private void destroyWebView() {
        cancelJsPending();
        if (composeController != null) {
            composeController.getHeadlessWebView().setValue(null);
        }
        if (mWebView != null) {
            try {
                mWebView.loadUrl("about:blank");
                mWebView.setWebViewClient(null);
                mWebView.removeJavascriptInterface("HtmlParser");
                android.view.ViewParent parent = mWebView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(mWebView);
                }
                mWebView.removeAllViews();
                mWebView.destroy();
            } catch (Throwable ignored) {}
            mWebView = null;
        }
    }

    private void parseUrl(String url) {
        String pageStr = RuleParser.parseUrl(url).get("page");
        try {
            if (pageStr == null) {
                onePage = true;
                startPage = 0;
            } else {
                onePage = false;
                String[] pageStrs = pageStr.split(":");
                startPage = Integer.parseInt(pageStrs.length > 1 ? pageStrs[0] : pageStr);
            }
            currPage = startPage;
        } catch (NumberFormatException e) {
            startPage = 0;
            currPage = 0;
        }
    }

    private void openPictureViewerActivity(int position) {
        HViewerApplication.temp = this;
        HViewerApplication.temp2 = site;
        HViewerApplication.temp3 = collection;
        HViewerApplication.temp4 = new ArrayList<>(pictureList);
        Intent intent = new Intent(this, PictureViewerActivity.class);
        intent.putExtra("position", position);
        startActivity(intent);
    }

    private boolean isEmbedVideoSite() {
        return site != null && site.hasFlag(Site.FLAG_EMBED_VIDEO);
    }

    private void openVideoViewerByIndex(int videoIndex) {
        if (videoIndex < 0 || videoIndex >= videoList.size()) return;
        HViewerApplication.temp = videoList.get(videoIndex);
        Intent intent = new Intent(this, VideoViewerActivity.class);
        intent.putExtra("embedVideo", isEmbedVideoSite());
        intent.putExtra("siteFlags", site != null && site.flag != null ? site.flag : "");
        if (site != null && collection != null) {
            try {
                intent.putExtra("embedReferer", site.getGalleryUrl(collection.idCode, startPage, null));
            } catch (Exception e) {
                intent.putExtra("embedReferer", site.indexUrl);
            }
        }
        startActivity(intent);
    }

    public void setPictureViewerActivity(PictureViewerActivity activity) {
        pictureViewerActivity = activity;
    }

    private boolean commentEnabled() {
        if (site.galleryRule == null) return false;
        return (site.galleryRule.commentRule != null &&
                site.galleryRule.commentRule.item != null &&
                site.galleryRule.commentRule.author != null &&
                site.galleryRule.commentRule.content != null)
                || (site.galleryRule.commentItem != null &&
                site.galleryRule.commentAuthor != null &&
                site.galleryRule.commentContent != null);
    }

    private void syncDescription() {
        collection.title = myCollection.title;
        collection.uploader = myCollection.uploader;
        collection.category = myCollection.category;
        collection.tags = myCollection.tags;
        collection.rating = myCollection.rating;
        collection.datetime = myCollection.datetime;
        collection.description = myCollection.description;
        myCollection.comments = new ArrayList<>(commentList);
        composeController.updateCollection(myCollection, site.title);
    }

    private void getCollectionDetail(final int page) {
        if (activityDestroyed || site.galleryRule == null || (onePage && page > startPage)) {
            isIndexComplete = true;
            refreshing = false;
            composeController.getLoading().setValue(false);
            return;
        }
        final int generation = fetchGeneration;
        final String url = site.getGalleryUrl(currGalleryUrl, myCollection.idCode, page, myCollection.pictures);
        Logger.d("CollectionActivity", "site.getGalleryUrl:" + url);
        if (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_GALLERY)) {
            if (mWebView == null) {
                refreshing = false;
                composeController.getLoading().setValue(false);
                return;
            }
            cancelJsPending();
            final boolean[] delivered = {false};
            webTimeoutRunnable = () -> {
                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                if (generation != fetchGeneration || delivered[0]) return;
                delivered[0] = true;
                if (mWebView != null) mWebView.stopLoading();
                refreshing = false;
                composeController.getLoading().setValue(false);
            };
            mainHandler.postDelayed(webTimeoutRunnable, 30000);
            mWebView.setWebViewClient(new WebViewClient() {
                private boolean pageFinishedDispatched = false;

                @Override
                public void onPageFinished(WebView view, String loadedUrl) {
                    if (activityDestroyed || generation != fetchGeneration || delivered[0] || pageFinishedDispatched) {
                        return;
                    }
                    pageFinishedDispatched = true;
                    if (site.hasFlag(Site.FLAG_IFRAME_GALLERY)) {
                        String js = "javascript:" +
                                "var iframes =document.querySelectorAll(\"iframe\");" +
                                "var host = window.location.protocol + \"//\" + window.location.host;" +
                                "for (i = 0; i < iframes.length; i++) {" +
                                "var iframe = iframes[i];" +
                                "if(iframe.src.startsWith(host))" +
                                "iframe.outerHTML = iframe.contentWindow.document.body.innerHTML;" +
                                "} ";
                        mWebView.loadUrl(js);
                    }
                    final String quotedUrl = JSONObject.quote(loadedUrl != null ? loadedUrl : "");
                    if (!TextUtils.isEmpty(site.galleryRule.js)) {
                        mWebView.loadUrl("javascript:" + site.galleryRule.js);
                        jsFinishRunnable = () -> {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration || delivered[0] || mWebView == null) return;
                            delivered[0] = true;
                            mWebView.loadUrl("javascript:window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                                    + quotedUrl + ", " + page + ", " + generation + ");");
                        };
                        mainHandler.postDelayed(jsFinishRunnable, 1000);
                    } else {
                        delivered[0] = true;
                        mWebView.loadUrl("javascript:window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                                + quotedUrl + ", " + page + ", " + generation + ");");
                    }
                }

                @Override
                public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                    if (activityDestroyed || generation != fetchGeneration || delivered[0]) return;
                    delivered[0] = true;
                    cancelJsPending();
                    refreshing = false;
                    composeController.getLoading().setValue(false);
                }

                @Override
                public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                    if (request != null && !request.isForMainFrame()) return;
                    if (activityDestroyed || generation != fetchGeneration || delivered[0]) return;
                    delivered[0] = true;
                    cancelJsPending();
                    refreshing = false;
                    composeController.getLoading().setValue(false);
                }
            });
            mWebView.loadUrl(url);
        } else {
            HViewerHttpClient.get(url, site.getHeaders(), site.hasFlag(Site.FLAG_POST_GALLERY),
                    new HViewerHttpClient.OnResponseListener() {
                        @Override
                        public void onSuccess(String contentType, final Object result) {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration) return;
                            if (!(result instanceof String)) {
                                onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                                return;
                            }
                            processResultOnUi((String) result, url, page, generation);
                            if (flagSetNull)
                                mainHandler.postDelayed(() -> pictureViewerActivity = null, 500);
                        }

                        @Override
                        public void onFailure(HViewerHttpClient.HttpError error) {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration) return;
                            refreshing = false;
                            composeController.getLoading().setValue(false);
                            if (error != null) showSnackBar(error.getErrorString());
                            if (flagSetNull)
                                mainHandler.postDelayed(() -> pictureViewerActivity = null, 500);
                        }
                    });
        }
    }

    @JavascriptInterface
    public void onResultGot(String html, String url, int page) {
        onResultGotForGen(html, url, page, fetchGeneration);
    }

    @JavascriptInterface
    public void onResultGotForGen(final String html, final String url, final int page, final int generation) {
        mainHandler.post(() -> {
            if (activityDestroyed || isFinishing() || isDestroyed()) return;
            if (generation != fetchGeneration) return;
            cancelJsPending();
            processResultOnUi(html, url, page, generation);
        });
    }

    private void processResultOnUi(final String html, final String url, final int page, final int generation) {
        if (activityDestroyed || isFinishing() || isDestroyed() || generation != fetchGeneration) return;
        final String galleryUrlSnapshot = currGalleryUrl;
        final Rule applyRule = (galleryUrlSnapshot != null && galleryUrlSnapshot.equals(site.galleryUrl))
                ? site.galleryRule : site.extraRule;
        final int cidSnapshot = myCollection.cid;
        final String idCodeSnapshot = myCollection.idCode;
        final String titleSnapshot = myCollection.title;
        final String coverSnapshot = myCollection.cover;

        bgExecutor.execute(() -> {
            if (activityDestroyed || generation != fetchGeneration) return;
            final Collection parsed = new Collection(cidSnapshot);
            parsed.idCode = idCodeSnapshot;
            parsed.title = titleSnapshot;
            parsed.cover = coverSnapshot;
            RuleParser.getCollectionDetail(parsed, html, applyRule, url);

            if (parsed.tags != null && !parsed.tags.isEmpty()) {
                for (Tag tag : parsed.tags) {
                    if (tag != null && HViewerApplication.searchSuggestionHolder != null) {
                        HViewerApplication.searchSuggestionHolder.addSearchSuggestion(tag.title);
                    }
                }
                final List<Tag> tagsSnapshot = new ArrayList<>(parsed.tags);
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    if (siteTagHolder == null) siteTagHolder = new SiteTagHolder(getApplicationContext());
                    siteTagHolder.addTags(site.sid, tagsSnapshot);
                });
            }

            mainHandler.post(() -> {
                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                if (generation != fetchGeneration) return;
                applyParsedResult(parsed, page);
            });
        });
    }

    private void applyParsedResult(Collection parsed, int page) {
        boolean flagNextPage = false, emptyPicture = false, emptyVideo = false;
        if (!TextUtils.isEmpty(parsed.idCode)) myCollection.idCode = parsed.idCode;
        if (!TextUtils.isEmpty(parsed.title)) myCollection.title = parsed.title;
        if (!TextUtils.isEmpty(parsed.uploader)) myCollection.uploader = parsed.uploader;
        if (!TextUtils.isEmpty(parsed.cover)) myCollection.cover = parsed.cover;
        if (!TextUtils.isEmpty(parsed.category)) myCollection.category = parsed.category;
        if (!TextUtils.isEmpty(parsed.datetime)) myCollection.datetime = parsed.datetime;
        if (!TextUtils.isEmpty(parsed.description)) myCollection.description = parsed.description;
        if (parsed.rating > 0) myCollection.rating = parsed.rating;
        if (!TextUtils.isEmpty(parsed.referer)) myCollection.referer = parsed.referer;
        if (parsed.tags != null && !parsed.tags.isEmpty()) myCollection.tags = parsed.tags;

        if (parsed.pictures != null && !parsed.pictures.isEmpty()) {
            final Picture firstPic = parsed.pictures.get(0);
            if (!secondLevelEntered && site.isFirstLoadSecondLevelGallery(parsed.pictures)) {
                secondLevelEntered = true;
                currGalleryUrl = firstPic.url;
                parseUrl(currGalleryUrl);
                getCollectionDetail(currPage);
                return;
            } else if (page == startPage) {
                pictureList.clear();
                pictureList.addAll(parsed.pictures);
                currPage = page;
                refreshing = true;
                flagNextPage = true;
            } else if (!pictureList.contains(firstPic)) {
                int currPid = pictureList.size() + videoList.size() + 1;
                for (int i = 0; i < parsed.pictures.size(); i++) {
                    if (parsed.pictures.get(i).pid < currPid + i)
                        parsed.pictures.get(i).pid = currPid + i;
                }
                pictureList.addAll(parsed.pictures);
                currPage = page;
                refreshing = true;
                flagNextPage = true;
            } else {
                emptyPicture = true;
            }
        } else {
            emptyPicture = true;
        }

        if (parsed.videos != null && !parsed.videos.isEmpty()) {
            final Video firstVideo = parsed.videos.get(0);
            if (page == startPage) {
                videoList.clear();
                videoList.addAll(parsed.videos);
                currPage = page;
                refreshing = true;
                flagNextPage = true;
            } else if (!videoList.contains(firstVideo)) {
                videoList.addAll(parsed.videos);
                currPage = page;
                refreshing = true;
                flagNextPage = true;
            } else {
                emptyVideo = true;
            }
        } else {
            emptyVideo = true;
        }

        composeController.updatePictures(pictureList);
        composeController.updateVideos(videoList);
        composeController.getShowVideoTab().setValue(isEmbedVideoSite() && !videoList.isEmpty());

        if (parsed.comments != null && !parsed.comments.isEmpty()) {
            final Comment firstComment = parsed.comments.get(0);
            if (!commentList.contains(firstComment)) {
                commentList.addAll(parsed.comments);
            }
        }

        myCollection.pictures = new ArrayList<>(pictureList);
        myCollection.videos = new ArrayList<>(videoList);
        myCollection.comments = new ArrayList<>(commentList);

        if (emptyPicture && emptyVideo) {
            isIndexComplete = true;
            refreshing = false;
        }
        composeController.getLoading().setValue(refreshing);
        syncDescription();

        if (pictureViewerActivity != null) {
            pictureViewerActivity.notifyDataSetChanged(new ArrayList<>(pictureList));
        }
        if (flagNextPage && !onePage) {
            getCollectionDetail(currPage + 1);
        } else {
            isIndexComplete = true;
            refreshing = false;
            composeController.getLoading().setValue(false);
        }
    }

    private void viewInBrowser() {
        final String url = site.getGalleryUrl(myCollection.idCode, startPage, pictureList);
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
        if (favorInFlight || myCollection == null) return;
        favorInFlight = true;
        final LocalCollection favSnapshot = new LocalCollection(collection, site);
        final LocalCollection checkTarget = myCollection;
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            if (favouriteHolder == null) {
                favouriteHolder = new FavouriteHolder(getApplicationContext());
            }
            if (favouriteHolder.isFavourite(checkTarget)) {
                favouriteHolder.removeFavourite(checkTarget);
                mainHandler.post(() -> {
                    favorInFlight = false;
                    if (activityDestroyed || isFinishing() || isDestroyed()) return;
                    showSnackBar("已取消收藏");
                    if (composeController != null) composeController.getFavored().setValue(false);
                });
            } else {
                final int cid = favouriteHolder.addFavourite(favSnapshot);
                mainHandler.post(() -> {
                    favorInFlight = false;
                    if (activityDestroyed || isFinishing() || isDestroyed()) return;
                    if (cid >= 0) {
                        collection.cid = cid;
                        myCollection.cid = cid;
                        showSnackBar("收藏成功！");
                    }
                    if (composeController != null) composeController.getFavored().setValue(true);
                });
            }
        });
        MobclickAgent.onEvent(HViewerApplication.mContext, "FavorCollection");
    }

    private void download() {
        if (!isIndexComplete) {
            showSnackBar("请等待目录加载完毕再下载！");
            return;
        }
        int picCount = myCollection.pictures != null ? myCollection.pictures.size() : 0;
        int videoCount = myCollection.videos != null ? myCollection.videos.size() : 0;
        if (picCount > 0 && videoCount > 0) {
            String[] options = {
                    "照片+视频（" + picCount + "张+" + videoCount + "个视频）",
                    "只下照片（" + picCount + "张）",
                    "只下视频（" + videoCount + "个视频）"
            };
            int[] modes = {DownloadTask.DOWNLOAD_ALL,
                    DownloadTask.DOWNLOAD_PICTURES_ONLY,
                    DownloadTask.DOWNLOAD_VIDEOS_ONLY};
            new AlertDialog.Builder(this)
                    .setTitle("下载")
                    .setItems(options, (dialog, which) -> createDownload(modes[which]))
                    .show();
        } else if (videoCount > 0) {
            createDownload(DownloadTask.DOWNLOAD_VIDEOS_ONLY);
        } else {
            createDownload(DownloadTask.DOWNLOAD_ALL);
        }
    }

    private void createDownload(int downloadMode) {
        if (!manager.createDownloadTask(myCollection, downloadMode))
            showSnackBar("下载任务创建失败，请重新选择下载目录");
        else
            showSnackBar("下载任务已添加");
    }

    @Override
    public void onResume() {
        super.onResume();
        if (pictureViewerActivity != null) {
            if (onePic && site.hasFlag(Site.FLAG_ONE_PIC_GALLERY))
                finish();
            else if (refreshing)
                flagSetNull = true;
            else
                pictureViewerActivity = null;
        }
    }

    @Override
    public void onDestroy() {
        activityDestroyed = true;
        fetchGeneration++;
        mainHandler.removeCallbacksAndMessages(null);
        destroyWebView();
        bgExecutor.shutdownNow();
        dbExecutor.execute(() -> {
            if (historyHolder != null) historyHolder.onDestroy();
            if (favouriteHolder != null) favouriteHolder.onDestroy();
            if (siteTagHolder != null) siteTagHolder.onDestroy();
        });
        dbExecutor.shutdown();
        if (manager != null) manager.unbindService(this);
        pictureViewerActivity = null;
        super.onDestroy();
    }
}
