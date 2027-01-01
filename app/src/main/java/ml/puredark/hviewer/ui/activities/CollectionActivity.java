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
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.appcompat.app.AlertDialog;
import androidx.core.util.Pair;

import com.umeng.analytics.MobclickAgent;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.CollectionGroup;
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
import ml.puredark.hviewer.helpers.FavoriteSync;
import ml.puredark.hviewer.helpers.AppLog;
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

    private static final int RESULT_CF_CHALLENGE = 101;
    private static final long CF_CANCEL_COOLDOWN_MS = 30_000L;

    private boolean onePic = false;
    private boolean onePage = false;
    private int startPage;
    private int currPage;
    private String nextPageUrl;

    private boolean isIndexComplete = false;
    private boolean refreshing = true;
    private boolean secondLevelEntered = false;
    private int fetchGeneration = 0;

    private boolean cfChallengeInFlight = false;
    private long lastCfCancelAt = 0L;
    private int pendingCfPage = 0;

    private WebView mWebView;
    private DownloadManager manager;
    private HistoryHolder historyHolder;
    private FavouriteHolder favouriteHolder;
    private SiteTagHolder siteTagHolder;
    private String currGalleryUrl;

    /** Opened by tapping a cover: expand/shrink replaces the push. */
    public static final String EXTRA_FROM_COVER_EXPAND = "fromCoverExpand";
    private boolean fromCoverExpand;
    private boolean chromeExitStarted;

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
        fromCoverExpand = getIntent() != null
                && getIntent().getBooleanExtra(EXTRA_FROM_COVER_EXPAND, false);
        if (fromCoverExpand) {
            setSwipeBackEnable(false);
        }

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
        composeController.getRepeatedThumbnail().setValue(site.hasFlag(Site.FLAG_REPEATED_THUMBNAIL));
        composeController.updateCollection(myCollection, site.title);
        if (TextUtils.isEmpty(composeController.getCollectionReferer().getValue())) {
            composeController.getCollectionReferer().setValue(
                    site.getGalleryUrl(currGalleryUrl, myCollection.idCode, startPage, myCollection.pictures));
        }
        composeController.updatePictures(pictureList);
        composeController.updateVideos(videoList);
        composeController.getShowVideoTab().setValue(!videoList.isEmpty());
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
                openSearch(tag);
            }

            @Override
            public void onUploaderClick(String uploader) {
                if (TextUtils.isEmpty(uploader)) return;
                if (site == null || TextUtils.isEmpty(site.searchUrl)) {
                    showSnackBar("本站不支持搜索");
                    return;
                }
                // A tag without a URL makes MainActivity search the
                // current site's searchUrl with the author as keyword.
                openSearch(new Tag(0, uploader.trim()));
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
            public void onRequestFavorGroups() {
                requestFavorGroups();
            }

            @Override
            public void onFavorToGroup(int gid) {
                favorToGroup(gid);
            }

            @Override
            public void onCreateGroupAndFavor(String title) {
                createGroupAndFavor(title);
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

    private void openSearch(Tag tag) {
        // MainActivity records this detail in its nav stack so back
        // from the search returns here. temp/temp2 may have been
        // cleared by the picture viewer, so reset them.
        HViewerApplication.temp = site;
        HViewerApplication.temp2 = collection;
        Intent intent = new Intent(this, MainActivity.class);
        intent.setAction("search");
        intent.putExtra("tag", tag);
        intent.putExtra("returnToCollection", true);
        startActivity(intent);
        // Search is page navigation, not a cover return: keep the
        // push transition for it.
        fromCoverExpand = false;
        finish();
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

    private Rule activeGalleryRule() {
        if (site == null) return null;
        return (currGalleryUrl != null && currGalleryUrl.equals(site.galleryUrl))
                ? site.galleryRule : site.extraRule;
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
        Rule active = activeGalleryRule();
        if (active != null && active.nextPage != null) {
            onePage = false;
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
        Video video = videoList.get(videoIndex);
        if (video == null || TextUtils.isEmpty(video.content)) {
            // Stale cached entry parsed before the rule yielded a URL.
            showSnackBar("未解析到视频地址，请下拉刷新或更新站点规则");
            return;
        }
        HViewerApplication.temp = video;
        Intent intent = new Intent(this, VideoViewerActivity.class);
        intent.putExtra("embedVideo", isEmbedVideoSite());
        intent.putExtra("siteFlags", site != null && site.flag != null ? site.flag : "");
        intent.putExtra("siteHeader", site != null && site.header != null ? site.header : "");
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
        if (TextUtils.isEmpty(myCollection.referer)) {
            composeController.getCollectionReferer().setValue(
                    site.getGalleryUrl(currGalleryUrl, myCollection.idCode, startPage, myCollection.pictures));
        }
    }

    private void maybeLaunchCloudflareChallenge(String url, int page) {
        if (activityDestroyed || isFinishing() || isDestroyed() || cfChallengeInFlight || TextUtils.isEmpty(url)) {
            showSnackBar("触发站点安全验证（Cloudflare），请重试");
            return;
        }
        if ((System.currentTimeMillis() - lastCfCancelAt) < CF_CANCEL_COOLDOWN_MS) {
            showSnackBar("站点需要完成安全验证，请下拉刷新重试");
            return;
        }
        if (!HViewerHttpClient.tryAcquireChallengeLaunch(url)) {
            showSnackBar("安全验证反复未通过，已暂停自动重试，请稍后再试");
            return;
        }
        cfChallengeInFlight = true;
        pendingCfPage = page;
        Intent intent = new Intent(this, CloudflareChallengeActivity.class);
        intent.putExtra(CloudflareChallengeActivity.EXTRA_URL, url);
        intent.putExtra(CloudflareChallengeActivity.EXTRA_TITLE, site != null ? site.title : "");
        startActivityForResult(intent, RESULT_CF_CHALLENGE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == RESULT_CF_CHALLENGE) {
            cfChallengeInFlight = false;
            if (resultCode == RESULT_OK) {
                String freshCookies = data != null
                        ? data.getStringExtra(CloudflareChallengeActivity.RESULT_COOKIES) : null;
                if (site != null && !TextUtils.isEmpty(freshCookies)) {
                    site.cookie = HViewerHttpClient.mergeCookies(site.cookie, freshCookies);
                    final Site siteToSave = site;
                    dbExecutor.execute(() -> {
                        if (activityDestroyed) return;
                        ml.puredark.hviewer.dataholders.SiteHolder sh =
                                new ml.puredark.hviewer.dataholders.SiteHolder(getApplicationContext());
                        try {
                            sh.updateSite(siteToSave);
                        } finally {
                            sh.onDestroy();
                        }
                    });
                }
                refreshing = true;
                composeController.getLoading().setValue(true);
                getCollectionDetail(pendingCfPage);
            } else {
                lastCfCancelAt = System.currentTimeMillis();
            }
        }
    }

    private static java.util.Map<String, String> buildWebViewHeaders(Site site, String targetUrl) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        if (site == null) return map;
        List<androidx.core.util.Pair<String, String>> headers = site.getHeaders();
        if (headers != null) {
            for (androidx.core.util.Pair<String, String> h : headers) {
                if (h == null || h.first == null || h.second == null) continue;
                String name = h.first.trim();
                String value = h.second.trim();
                if (name.isEmpty()) continue;
                if ("cookie".equalsIgnoreCase(name)) {
                    try {
                        if (!TextUtils.isEmpty(targetUrl)) {
                            android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
                            for (String pair : value.split(";")) {
                                String p = pair.trim();
                                if (!p.isEmpty()) cm.setCookie(targetUrl, p);
                            }
                        }
                    } catch (Throwable ignored) {}
                } else {
                    map.put(name, value);
                }
            }
        }
        return map;
    }

    private void getCollectionDetail(final int page) {
        if (activityDestroyed || site.galleryRule == null || (onePage && page > startPage)) {
            isIndexComplete = true;
            refreshing = false;
            composeController.getLoading().setValue(false);
            return;
        }
        final int generation = fetchGeneration;
        final Rule activeRule = activeGalleryRule();
        final String url;
        if (page > startPage && activeRule != null && activeRule.nextPage != null) {
            if (TextUtils.isEmpty(nextPageUrl)) {
                isIndexComplete = true;
                refreshing = false;
                composeController.getLoading().setValue(false);
                return;
            }
            url = nextPageUrl;
        } else {
            if (page == startPage) nextPageUrl = null;
            url = site.getGalleryUrl(currGalleryUrl, myCollection.idCode, page, myCollection.pictures);
        }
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
                AppLog.append("webview", "collection gallery JS timeout 30s page=" + page
                        + " url=" + AppLog.safeUrl(url));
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
                        String js = "var iframes =document.querySelectorAll(\"iframe\");" +
                                "var host = window.location.protocol + \"//\" + window.location.host;" +
                                "for (var i = 0; i < iframes.length; i++) {" +
                                "var iframe = iframes[i];" +
                                "if(iframe.src && iframe.src.startsWith(host))" +
                                "iframe.outerHTML = iframe.contentWindow.document.body.innerHTML;" +
                                "}";
                        mWebView.evaluateJavascript(js, null);
                    }
                    final String quotedUrl = JSONObject.quote(loadedUrl != null ? loadedUrl : "");
                    final String ruleJs = (activeRule != null && !TextUtils.isEmpty(activeRule.js))
                            ? activeRule.js
                            : (site.galleryRule != null ? site.galleryRule.js : null);
                    if (!TextUtils.isEmpty(ruleJs)) {
                        mWebView.evaluateJavascript(ruleJs, null);
                        jsFinishRunnable = () -> {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration || delivered[0] || mWebView == null) return;
                            delivered[0] = true;
                            mWebView.evaluateJavascript(
                                    "window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                                            + quotedUrl + ", " + page + ", " + generation + ");",
                                    null);
                        };
                        mainHandler.postDelayed(jsFinishRunnable, 2500); // rule js may fetch video source async
                    } else {
                        delivered[0] = true;
                        mWebView.evaluateJavascript(
                                "window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                                        + quotedUrl + ", " + page + ", " + generation + ");",
                                null);
                    }
                }

                @Override
                public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                    AppLog.append("webview", "collection gallery onReceivedError code=" + errorCode
                            + " desc=" + description + " url=" + AppLog.safeUrl(failingUrl));
                    if (activityDestroyed || generation != fetchGeneration || delivered[0]) return;
                    delivered[0] = true;
                    cancelJsPending();
                    refreshing = false;
                    composeController.getLoading().setValue(false);
                }

                @Override
                public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                    if (request != null && !request.isForMainFrame()) return;
                    AppLog.append("webview", "collection gallery onReceivedError code="
                            + (error != null ? error.getErrorCode() : -1)
                            + " desc=" + (error != null ? error.getDescription() : null)
                            + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                    ? request.getUrl().toString() : url));
                    if (activityDestroyed || generation != fetchGeneration || delivered[0]) return;
                    delivered[0] = true;
                    cancelJsPending();
                    refreshing = false;
                    composeController.getLoading().setValue(false);
                }

                @Override
                public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                WebResourceResponse errorResponse) {
                    int status = errorResponse != null ? errorResponse.getStatusCode() : -1;
                    boolean mainFrame = request == null || request.isForMainFrame();
                    if (!mainFrame && status != 403 && status != 429 && status < 500) return;
                    AppLog.append("webview", "collection gallery onReceivedHttpError status=" + status
                            + " mainFrame=" + mainFrame
                            + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                    ? request.getUrl().toString() : url));
                }
            });
            mWebView.setWebChromeClient(new WebChromeClient() {
                @Override
                public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                    if (consoleMessage != null
                            && (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR
                                    || consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.WARNING)) {
                        String msg = consoleMessage.message();
                        if (msg != null && msg.length() > 300) msg = msg.substring(0, 300);
                        AppLog.append("webview", "collection gallery console "
                                + consoleMessage.messageLevel() + " " + msg
                                + " src=" + AppLog.safeUrl(consoleMessage.sourceId())
                                + ":" + consoleMessage.lineNumber());
                    }
                    return super.onConsoleMessage(consoleMessage);
                }
            });
            java.util.Map<String, String> webHeaders = buildWebViewHeaders(site, url);
            if (!webHeaders.isEmpty()) {
                mWebView.loadUrl(url, webHeaders);
            } else {
                mWebView.loadUrl(url);
            }
        } else {
            boolean post = site.hasFlag(Site.FLAG_POST_GALLERY) || site.hasFlag(Site.FLAG_POST_ALL);
            HViewerHttpClient.get(url, site.getHeaders(), post,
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
                        }

                        @Override
                        public void onFailure(HViewerHttpClient.HttpError error) {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration) return;
                            refreshing = false;
                            composeController.getLoading().setValue(false);
                            if (error != null && error.getErrorCode() == HViewerHttpClient.HttpError.ERROR_CLOUDFLARE) {
                                maybeLaunchCloudflareChallenge(
                                        !TextUtils.isEmpty(error.challengeUrl) ? error.challengeUrl : url, page);
                            } else if (error != null) {
                                showSnackBar(error.getErrorString());
                            }
                            if (flagSetNull) {
                                flagSetNull = false;
                                mainHandler.postDelayed(() -> pictureViewerActivity = null, 500);
                            }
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
            final String extractedNext = (applyRule != null && applyRule.nextPage != null)
                    ? RuleParser.getNextPageUrl(html, applyRule, url) : null;

            if (parsed.tags != null && !parsed.tags.isEmpty()) {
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
                if (applyRule != null && applyRule.nextPage != null) {
                    nextPageUrl = (!TextUtils.isEmpty(extractedNext) && !extractedNext.equals(url))
                            ? extractedNext : null;
                }
                applyParsedResult(parsed, page);
                if (flagSetNull) {
                    flagSetNull = false;
                    mainHandler.postDelayed(() -> pictureViewerActivity = null, 500);
                }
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
                nextPageUrl = null;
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
            if (page == startPage) {
                videoList.clear();
            }
            emptyVideo = true;
        }

        composeController.updatePictures(pictureList);
        composeController.updateVideos(videoList);
        composeController.getShowVideoTab().setValue(!videoList.isEmpty());

        if (page == startPage) {
            commentList.clear();
        }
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
        Rule activeRule = activeGalleryRule();
        boolean hasNextBySelector = activeRule != null && activeRule.nextPage != null
                && !TextUtils.isEmpty(nextPageUrl);
        if (flagNextPage && !onePage && (activeRule == null || activeRule.nextPage == null || hasNextBySelector)) {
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

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static boolean sameFavKey(Collection a, Collection b) {
        if (a == null || b == null) return false;
        return eq(a.idCode, b.idCode)
                && eq(a.title, b.title)
                && eq(a.referer, b.referer);
    }

    private LocalCollection createFavSnapshot() {
        LocalCollection snapshot = new LocalCollection(collection, site);
        snapshot.idCode = myCollection.idCode;
        snapshot.title = myCollection.title;
        snapshot.referer = myCollection.referer;
        if (!TextUtils.isEmpty(myCollection.cover)) {
            snapshot.cover = myCollection.cover;
        }
        return snapshot;
    }

    private LocalCollection createCheckTarget() {
        return new LocalCollection(myCollection, site);
    }

    private int addFavGroupNormalized(String title) {
        if (title == null) return -1;
        String trimmed = title.trim();
        if (trimmed.isEmpty()) return -1;
        List<CollectionGroup> existing = favouriteHolder.getGroups();
        CollectionGroup group = new CollectionGroup(0, trimmed);
        int gid = favouriteHolder.addFavGroup(group);
        if (gid <= 0) return -1;
        group.gid = gid;
        favouriteHolder.beginTransaction();
        try {
            for (int i = 0; i < existing.size(); i++) {
                CollectionGroup g = existing.get(i);
                g.index = i + 1;
                favouriteHolder.updateFavGroupIndex(g);
            }
            group.index = existing.size() + 1;
            favouriteHolder.updateFavGroupIndex(group);
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
        return gid;
    }

    private String resolveGroupTitleOnDb(int gid, String fallback) {
        List<CollectionGroup> groups = favouriteHolder.getGroups();
        for (CollectionGroup group : groups) {
            if (group != null && group.gid == gid && !TextUtils.isEmpty(group.title)) {
                return group.title;
            }
        }
        return fallback;
    }

    private LocalCollection findExistingFavouriteOnDb(Collection target) {
        List<Pair<CollectionGroup, List<LocalCollection>>> all = favouriteHolder.getFavourites();
        for (Pair<CollectionGroup, List<LocalCollection>> pair : all) {
            if (pair == null || pair.first == null || pair.second == null) continue;
            for (LocalCollection item : pair.second) {
                if (sameFavKey(item, target)) {
                    item.gid = pair.first.gid;
                    return item;
                }
            }
        }
        return null;
    }

    private void moveFavouriteToGroupOnDb(LocalCollection existing, int targetGid) {
        List<Pair<CollectionGroup, List<LocalCollection>>> all = favouriteHolder.getFavourites();
        favouriteHolder.beginTransaction();
        try {
            int nextIndex = 1;
            for (Pair<CollectionGroup, List<LocalCollection>> pair : all) {
                if (pair != null && pair.first != null && pair.first.gid == targetGid && pair.second != null) {
                    for (LocalCollection item : pair.second) {
                        if (item == null || item.cid == existing.cid) continue;
                        item.gid = targetGid;
                        item.index = nextIndex++;
                        favouriteHolder.updateFavouriteIndex(item);
                    }
                    break;
                }
            }
            existing.gid = targetGid;
            existing.index = nextIndex;
            favouriteHolder.updateFavouriteIndex(existing);
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
    }

    private boolean persistFavouriteToGroupOnDb(
            LocalCollection favSnapshot,
            LocalCollection checkTarget,
            int resolvedGid,
            String groupTitle
    ) {
        if (favouriteHolder.isFavourite(checkTarget)) {
            final LocalCollection existing = findExistingFavouriteOnDb(checkTarget);
            if (existing != null) {
                if (existing.gid == resolvedGid) {
                    mainHandler.post(() -> {
                        favorInFlight = false;
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        showSnackBar("已在「" + groupTitle + "」中");
                        if (composeController != null) composeController.getFavored().setValue(true);
                    });
                    return true;
                }
                moveFavouriteToGroupOnDb(existing, resolvedGid);
                mainHandler.post(() -> {
                    favorInFlight = false;
                    if (activityDestroyed || isFinishing() || isDestroyed()) return;
                    collection.cid = existing.cid;
                    myCollection.cid = existing.cid;
                    myCollection.gid = resolvedGid;
                    showSnackBar("已移动到「" + groupTitle + "」");
                    if (composeController != null) composeController.getFavored().setValue(true);
                });
                return true;
            }
            favouriteHolder.removeFavourite(checkTarget);
        }
        favSnapshot.gid = resolvedGid;
        final int cid = favouriteHolder.addFavourite(favSnapshot);
        if (cid >= 0) FavoriteSync.syncAdd(site, checkTarget.idCode);
        mainHandler.post(() -> {
            favorInFlight = false;
            if (activityDestroyed || isFinishing() || isDestroyed()) return;
            if (cid >= 0) {
                collection.cid = cid;
                myCollection.cid = cid;
                myCollection.gid = resolvedGid;
                showSnackBar("已收藏到「" + groupTitle + "」");
            }
            if (composeController != null) composeController.getFavored().setValue(true);
        });
        return true;
    }

    private void requestFavorGroups() {
        if (favorInFlight || myCollection == null || activityDestroyed || dbExecutor.isShutdown()) return;
        favorInFlight = true;
        final LocalCollection checkTarget = createCheckTarget();
        dbExecutor.execute(() -> {
            boolean posted = false;
            try {
                if (activityDestroyed) return;
                if (favouriteHolder == null) {
                    favouriteHolder = new FavouriteHolder(getApplicationContext());
                }
                List<CollectionGroup> groups = favouriteHolder.getGroups();
                if (groups == null) groups = new ArrayList<>();
                if (groups.isEmpty()) {
                    groups.add(new CollectionGroup(0, "未分类"));
                }
                int matchedGid = -1;
                if (favouriteHolder.isFavourite(checkTarget)) {
                    LocalCollection existing = findExistingFavouriteOnDb(checkTarget);
                    if (existing != null) matchedGid = existing.gid;
                }
                final List<CollectionGroup> loadedGroups = groups;
                final int currentGid = matchedGid;
                mainHandler.post(() -> {
                    favorInFlight = false;
                    if (activityDestroyed || isFinishing() || isDestroyed() || composeController == null) return;
                    composeController.showFavGroupPicker(loadedGroups, currentGid);
                });
                posted = true;
            } finally {
                if (!posted && !activityDestroyed) {
                    mainHandler.post(() -> favorInFlight = false);
                }
            }
        });
    }

    private void favorToGroup(final int targetGid) {
        if (favorInFlight || myCollection == null || activityDestroyed || dbExecutor.isShutdown()) return;
        favorInFlight = true;
        final LocalCollection favSnapshot = createFavSnapshot();
        final LocalCollection checkTarget = createCheckTarget();
        dbExecutor.execute(() -> {
            boolean posted = false;
            try {
                if (activityDestroyed) return;
                if (favouriteHolder == null) {
                    favouriteHolder = new FavouriteHolder(getApplicationContext());
                }
                int resolvedGid = targetGid;
                if (resolvedGid <= 0) {
                    CollectionGroup fallback = favouriteHolder.getGroupByTitle("未分类");
                    resolvedGid = (fallback != null) ? fallback.gid : addFavGroupNormalized("未分类");
                }
                if (resolvedGid <= 0) {
                    mainHandler.post(() -> {
                        favorInFlight = false;
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        showSnackBar("收藏失败");
                    });
                    posted = true;
                    return;
                }
                final String groupTitle = resolveGroupTitleOnDb(resolvedGid, "未分类");
                posted = persistFavouriteToGroupOnDb(favSnapshot, checkTarget, resolvedGid, groupTitle);
            } finally {
                if (!posted && !activityDestroyed) {
                    mainHandler.post(() -> favorInFlight = false);
                }
            }
        });
        MobclickAgent.onEvent(HViewerApplication.mContext, "FavorCollection");
    }

    private void createGroupAndFavor(final String rawTitle) {
        if (favorInFlight || myCollection == null || activityDestroyed || dbExecutor.isShutdown() || rawTitle == null) return;
        final String trimmed = rawTitle.trim();
        if (trimmed.isEmpty()) return;
        favorInFlight = true;
        final LocalCollection favSnapshot = createFavSnapshot();
        final LocalCollection checkTarget = createCheckTarget();
        dbExecutor.execute(() -> {
            boolean posted = false;
            try {
                if (activityDestroyed) return;
                if (favouriteHolder == null) {
                    favouriteHolder = new FavouriteHolder(getApplicationContext());
                }
                final int newGid = addFavGroupNormalized(trimmed);
                if (newGid <= 0) {
                    mainHandler.post(() -> {
                        favorInFlight = false;
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        showSnackBar("新建收藏夹失败");
                    });
                    posted = true;
                    return;
                }
                posted = persistFavouriteToGroupOnDb(favSnapshot, checkTarget, newGid, trimmed);
            } finally {
                if (!posted && !activityDestroyed) {
                    mainHandler.post(() -> favorInFlight = false);
                }
            }
        });
        MobclickAgent.onEvent(HViewerApplication.mContext, "FavorCollection");
    }

    private void favor() {
        if (favorInFlight || myCollection == null || activityDestroyed || dbExecutor.isShutdown()) return;
        favorInFlight = true;
        final LocalCollection checkTarget = createCheckTarget();
        dbExecutor.execute(() -> {
            boolean posted = false;
            try {
                if (activityDestroyed) return;
                if (favouriteHolder == null) {
                    favouriteHolder = new FavouriteHolder(getApplicationContext());
                }
                if (favouriteHolder.isFavourite(checkTarget)) {
                    favouriteHolder.removeFavourite(checkTarget);
                    FavoriteSync.syncRemove(site, checkTarget.idCode);
                    mainHandler.post(() -> {
                        favorInFlight = false;
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        showSnackBar("已取消收藏");
                        if (composeController != null) composeController.getFavored().setValue(false);
                    });
                    posted = true;
                } else {
                    // Auto-classify into a group named after the site category
                    // (settings switch, default on); off = pick a group manually.
                    CollectionGroup group = FavouriteHolder.isAutoClassifyEnabled(getApplicationContext())
                            ? favouriteHolder.getOrCreateGroupByTitle(
                                    FavouriteHolder.siteCategoryTitle(getApplicationContext(), site))
                            : null;
                    if (group != null) {
                        posted = persistFavouriteToGroupOnDb(createFavSnapshot(), checkTarget, group.gid, group.title);
                    } else {
                        mainHandler.post(() -> {
                            favorInFlight = false;
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (composeController != null) composeController.getFavored().setValue(false);
                            requestFavorGroups();
                        });
                        posted = true;
                    }
                }
            } finally {
                if (!posted && !activityDestroyed) {
                    mainHandler.post(() -> favorInFlight = false);
                }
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
    public void onBackPressed() {
        if (fromCoverExpand && !chromeExitStarted && composeController != null) {
            // Fade the title/capsule chrome out first, then finish
            // so the list cover shrink starts from a bare hero,
            // mirroring the entrance. 170ms covers the 160ms fade.
            chromeExitStarted = true;
            composeController.getChromeExiting().setValue(true);
            mainHandler.postDelayed(this::finish, 170);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void finish() {
        super.finish();
        if (fromCoverExpand) {
            // Return to the list with no window transition: the list
            // still holds the cover overlay at hero geometry and
            // shrinks it back into the card on resume. The theme pop
            // (push out right) would fight that shrink.
            overridePendingTransition(0, 0);
        }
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
