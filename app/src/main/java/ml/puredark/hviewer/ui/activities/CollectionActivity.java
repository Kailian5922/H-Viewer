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
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AlertDialog;

import com.umeng.analytics.MobclickAgent;

import java.util.ArrayList;
import java.util.List;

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
import ml.puredark.hviewer.utils.SimpleFileUtil;

import static android.webkit.WebSettings.LOAD_CACHE_ELSE_NETWORK;

/**
 * 画册详情页（纯原生 Jetpack Compose）。
 */
public class CollectionActivity extends BaseActivity {

    /** Opened by tapping a cover in the main list: fade in/out smoothly. */
    public static final String EXTRA_SMOOTH_FADE = "extra_smooth_fade";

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

    private WebView mWebView;
    private DownloadManager manager;
    private HistoryHolder historyHolder;
    private FavouriteHolder favouriteHolder;
    private SiteTagHolder siteTagHolder;
    private String currGalleryUrl;

    @Override
    public void finish() {
        super.finish();
        if (getIntent() != null && getIntent().getBooleanExtra(EXTRA_SMOOTH_FADE, false)) {
            overridePendingTransition(R.anim.detail_fade_hold, R.anim.detail_fade_pop_exit);
        }
    }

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

        getCollectionDetail(startPage);

        historyHolder = new HistoryHolder(this);
        favouriteHolder = new FavouriteHolder(this);
        composeController.getFavored().setValue(favouriteHolder.isFavourite(myCollection));
        siteTagHolder = new SiteTagHolder(this);
        historyHolder.addHistory(myCollection);

        if (onePic && site.hasFlag(Site.FLAG_ONE_PIC_GALLERY)) {
            openPictureViewerActivity(0);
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
        if (site.galleryRule == null || (onePage && page > startPage) || (onePage && collection.pictures != null && !collection.pictures.isEmpty() && page > startPage)) {
            isIndexComplete = true;
            refreshing = false;
            composeController.getLoading().setValue(false);
            return;
        }
        final String url = site.getGalleryUrl(currGalleryUrl, myCollection.idCode, page, myCollection.pictures);
        Logger.d("CollectionActivity", "site.getGalleryUrl:" + url);
        if (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_GALLERY)) {
            mWebView.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String loadedUrl) {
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
                    if (!TextUtils.isEmpty(site.galleryRule.js)) {
                        mWebView.loadUrl("javascript:" + site.galleryRule.js);
                        new Handler(Looper.getMainLooper()).postDelayed(() ->
                                mWebView.loadUrl("javascript:window.HtmlParser.onResultGot(document.documentElement.outerHTML, '" + loadedUrl + "', " + page + ");"), 1000);
                    } else {
                        mWebView.loadUrl("javascript:window.HtmlParser.onResultGot(document.documentElement.outerHTML, '" + loadedUrl + "', " + page + ");");
                    }
                }
            });
            mWebView.loadUrl(url);
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (mWebView != null) mWebView.stopLoading();
            }, 30000);
        } else {
            HViewerHttpClient.get(url, site.getHeaders(), site.hasFlag(Site.FLAG_POST_GALLERY),
                    new HViewerHttpClient.OnResponseListener() {
                        @Override
                        public void onSuccess(String contentType, final Object result) {
                            if (result == null) {
                                onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                                return;
                            }
                            onResultGot((String) result, url, page);
                            if (flagSetNull)
                                new Handler(Looper.getMainLooper()).postDelayed(() -> pictureViewerActivity = null, 500);
                        }

                        @Override
                        public void onFailure(HViewerHttpClient.HttpError error) {
                            refreshing = false;
                            composeController.getLoading().setValue(false);
                            showSnackBar(error.getErrorString());
                            if (flagSetNull)
                                new Handler(Looper.getMainLooper()).postDelayed(() -> pictureViewerActivity = null, 500);
                        }
                    });
        }
    }

    @JavascriptInterface
    public void onResultGot(String html, String url, int page) {
        new Handler(Looper.getMainLooper()).post(() -> {
            boolean flagNextPage = false, emptyPicture = false, emptyVideo = false;
            if (HViewerApplication.DEBUG)
                SimpleFileUtil.writeString("/sdcard/html.txt", html, "utf-8");
            Rule applyRule = (currGalleryUrl != null && currGalleryUrl.equals(site.galleryUrl)) ? site.galleryRule : site.extraRule;
            myCollection = new LocalCollection(RuleParser.getCollectionDetail(myCollection, html, applyRule, url), site);

            if (myCollection.tags != null) {
                for (Tag tag : myCollection.tags) {
                    HViewerApplication.searchSuggestionHolder.addSearchSuggestion(tag.title);
                    siteTagHolder.addTag(site.sid, tag);
                }
            }

            if (myCollection.pictures != null && !myCollection.pictures.isEmpty()) {
                final Picture firstPic = myCollection.pictures.get(0);
                if (site.isFirstLoadSecondLevelGallery(myCollection.pictures)) {
                    currGalleryUrl = firstPic.url;
                    parseUrl(currGalleryUrl);
                    getCollectionDetail(currPage);
                    return;
                } else if (page == startPage) {
                    pictureList.clear();
                    pictureList.addAll(myCollection.pictures);
                    currPage = page;
                    refreshing = true;
                    flagNextPage = true;
                } else if (!pictureList.contains(firstPic)) {
                    int currPid = pictureList.size() + videoList.size() + 1;
                    for (int i = 0; i < myCollection.pictures.size(); i++) {
                        if (myCollection.pictures.get(i).pid < currPid + i)
                            myCollection.pictures.get(i).pid = currPid + i;
                    }
                    pictureList.addAll(myCollection.pictures);
                    currPage = page;
                    refreshing = true;
                    flagNextPage = true;
                } else {
                    emptyPicture = true;
                }
            } else {
                emptyPicture = true;
            }

            if (myCollection.videos != null && !myCollection.videos.isEmpty()) {
                final Video firstVideo = myCollection.videos.get(0);
                if (page == startPage) {
                    videoList.clear();
                    videoList.addAll(myCollection.videos);
                    currPage = page;
                    refreshing = true;
                    flagNextPage = true;
                } else if (!videoList.contains(firstVideo)) {
                    videoList.addAll(myCollection.videos);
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

            if (myCollection.comments != null && !myCollection.comments.isEmpty()) {
                final Comment firstComment = myCollection.comments.get(0);
                if (!commentList.contains(firstComment)) {
                    commentList.addAll(myCollection.comments);
                }
            }

            if (emptyPicture && emptyVideo) {
                isIndexComplete = true;
                refreshing = false;
                myCollection.pictures = new ArrayList<>(pictureList);
                myCollection.videos = new ArrayList<>(videoList);
                myCollection.comments = new ArrayList<>(commentList);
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
        });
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
        if (favouriteHolder.isFavourite(myCollection)) {
            favouriteHolder.removeFavourite(myCollection);
            showSnackBar("已取消收藏");
            if (composeController != null) composeController.getFavored().setValue(false);
        } else {
            int cid = favouriteHolder.addFavourite(new LocalCollection(collection, site));
            if (cid >= 0) {
                collection.cid = cid;
                myCollection.cid = cid;
                showSnackBar("收藏成功！");
            }
            if (composeController != null) composeController.getFavored().setValue(true);
        }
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
        super.onDestroy();
        if (manager != null) manager.unbindService(this);
        if (historyHolder != null) historyHolder.onDestroy();
        if (favouriteHolder != null) favouriteHolder.onDestroy();
        if (siteTagHolder != null) siteTagHolder.onDestroy();
        pictureViewerActivity = null;
    }
}
