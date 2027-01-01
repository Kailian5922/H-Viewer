package ml.puredark.hviewer.ui.activities;

import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.util.Pair;
import androidx.documentfile.provider.DocumentFile;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Selector;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.helpers.WebViewHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.compose.PictureViewerComposeHost;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.FileType;
import ml.puredark.hviewer.utils.RegexValidateUtil;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import okhttp3.Call;

import static ml.puredark.hviewer.ui.fragments.SettingFragment.DIREACTION_LEFT_TO_RIGHT;
import static ml.puredark.hviewer.ui.fragments.SettingFragment.DIREACTION_RIGHT_TO_LEFT;
import static ml.puredark.hviewer.ui.fragments.SettingFragment.DIREACTION_TOP_TO_BOTTOM;

/**
 * 图片浏览器（纯原生 Jetpack Compose）。
 */
public class PictureViewerActivity extends BaseActivity {

    private static final String TAG = "PictureViewerActivity";
    private static final int MAX_AUTO_RETRIES = 2;
    private static final long RETRY_BACKOFF_BASE_MS = 500L;
    private static final long WEBVIEW_TIMEOUT_MS = 30_000L;
    private static final long WEBVIEW_EXTRA_JS_DELAY_MS = 1_000L;

    private boolean volumeKeyEnabled = false;
    private String viewDirection = DIREACTION_LEFT_TO_RIGHT;
    private CollectionActivity collectionActivity;
    private Site site = null;
    private Collection collection = null;
    private List<Picture> pictures = null;
    private int currPos = 0;
    private int preloadPages = 2;
    private boolean viewHighRes = false;
    private final Set<Integer> resolving = new HashSet<>();
    private final Set<Integer> failedPages = new HashSet<>();
    private final Map<Integer, Integer> pageGenerations = new HashMap<>();
    private final Map<Integer, Call> activeCalls = new HashMap<>();
    private final Map<Integer, WebView> activeWebViews = new HashMap<>();
    private final Map<Integer, Runnable> webViewTimeouts = new HashMap<>();
    private final Map<Integer, Runnable> retryRunnables = new HashMap<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newFixedThreadPool(2);
    private volatile boolean activityDestroyed = false;

    private PictureViewerComposeHost.Controller composeController;

    private static final class PictureSelectors {
        final Selector urlSelector;
        final Selector highResSelector;
        final String extraJs;

        PictureSelectors(Selector urlSelector, Selector highResSelector, String extraJs) {
            this.urlSelector = urlSelector;
            this.highResSelector = highResSelector;
            this.extraJs = extraJs;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MDStatusBarCompat.setImageTransparent(this);
        setSwipeBackEnable(false);

        if (HViewerApplication.temp instanceof CollectionActivity)
            collectionActivity = (CollectionActivity) HViewerApplication.temp;
        if (HViewerApplication.temp2 instanceof Site)
            site = (Site) HViewerApplication.temp2;
        if (HViewerApplication.temp3 instanceof Collection)
            collection = (Collection) HViewerApplication.temp3;
        if (HViewerApplication.temp4 instanceof List)
            pictures = (List<Picture>) HViewerApplication.temp4;

        if (site == null || collection == null || pictures == null) {
            Toast.makeText(this, "数据错误，请刷新后重试", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (collectionActivity != null)
            collectionActivity.setPictureViewerActivity(this);
        HViewerApplication.temp = null;
        HViewerApplication.temp2 = null;
        HViewerApplication.temp3 = null;
        HViewerApplication.temp4 = null;

        volumeKeyEnabled = (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_VOLUME_FLICK, true);
        viewHighRes = (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_HIGH_RES, false);
        Object preloadObj = SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_PRELOAD_PAGES, 2);
        preloadPages = (preloadObj instanceof Integer) ? Math.max(0, Math.min(10, (Integer) preloadObj)) : 2;
        currPos = getIntent().getIntExtra("position", 0);

        viewDirection = (String) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_DIRECTION, DIREACTION_LEFT_TO_RIGHT);
        if (!DIREACTION_LEFT_TO_RIGHT.equals(viewDirection)
                && !DIREACTION_RIGHT_TO_LEFT.equals(viewDirection)
                && !DIREACTION_TOP_TO_BOTTOM.equals(viewDirection)) {
            viewDirection = DIREACTION_LEFT_TO_RIGHT;
        }

        LinkedHashMap<String, String> headerMap = new LinkedHashMap<>();
        List<Pair<String, String>> siteHeaders = site.getHeaders();
        if (siteHeaders != null) {
            for (Pair<String, String> h : siteHeaders) {
                if (h != null && !TextUtils.isEmpty(h.first) && h.second != null) {
                    headerMap.put(h.first.trim(), h.second.trim());
                }
            }
        }

        composeController = new PictureViewerComposeHost.Controller(this);
        composeController.isVertical().setValue(DIREACTION_TOP_TO_BOTTOM.equals(viewDirection));
        composeController.getReverseLayout().setValue(DIREACTION_RIGHT_TO_LEFT.equals(viewDirection));
        composeController.getHighResEnabled().setValue(viewHighRes);
        composeController.getOneHandMode().setValue((boolean) SharedPreferencesUtil.getData(
                this, SettingFragment.KEY_PREF_VIEW_ONE_HAND, false));
        composeController.getPreloadPages().setValue(preloadPages);
        composeController.getDefaultHeaders().setValue(headerMap);
        composeController.setPictures(pictures);

        composeController.attach(currPos, new PictureViewerComposeHost.Callbacks() {
            @Override
            public void onBack() {
                finish();
            }

            @Override
            public void onPageChanged(int index) {
                currPos = index;
                cancelOutOfWindowResolutions(index);
                preloadAdjacentPages(index);
            }

            @Override
            public void onToggleHighRes() {
                viewHighRes = !viewHighRes;
                composeController.getHighResEnabled().setValue(viewHighRes);
                if (pictures != null) {
                    for (int i = 0; i < pictures.size(); i++) {
                        Picture pic = pictures.get(i);
                        if (pic != null && !TextUtils.isEmpty(pic.pic)) {
                            resolvePictureUrl(i, true);
                        }
                    }
                }
                resolvePictureUrl(currPos, true);
            }

            @Override
            public void onRotateScreen() {
                int ori = getResources().getConfiguration().orientation;
                if (ori == Configuration.ORIENTATION_LANDSCAPE) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                }
            }

            @Override
            public void onRequestResolvePic(int index) {
                resolvePictureUrl(index, true);
            }

            @Override
            public void onRetryPicture(int index) {
                retryPicture(index);
            }

            @Override
            public void onSavePicture(int index) {
                savePicture(index);
            }

            @Override
            public void onSharePicture(int index) {
                sharePicture(index);
            }

            @Override
            public void onShowInfo(int index) {
                showInfo(index);
            }
        });
        resolvePictureUrl(currPos, true);
        preloadAdjacentPages(currPos);
    }

    public void notifyDataSetChanged(List<Picture> newPictures) {
        if (activityDestroyed || newPictures == null || composeController == null) return;
        mainHandler.post(() -> {
            if (activityDestroyed || isFinishing() || isDestroyed()) return;
            boolean prefixMatches = isPrefixMatch(this.pictures, newPictures);
            if (!prefixMatches) {
                cancelAllPendingResolutions();
                failedPages.clear();
            }
            this.pictures = newPictures;
            composeController.setPictures(newPictures);
            resolvePictureUrl(currPos, true);
            preloadAdjacentPages(currPos);
        });
    }

    private static boolean isPrefixMatch(List<Picture> current, List<Picture> next) {
        if (current == null || current.isEmpty() || next.size() < current.size()) {
            return false;
        }
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i) != next.get(i)) {
                return false;
            }
        }
        return true;
    }

    private void cancelOutOfWindowResolutions(int center) {
        int minKeep = Math.max(0, center - 1);
        int maxKeep = center + Math.max(1, preloadPages);
        java.util.Set<Integer> toCancel = new java.util.HashSet<>();
        for (Integer idx : resolving) {
            if (idx < minKeep || idx > maxKeep) toCancel.add(idx);
        }
        for (Integer idx : activeWebViews.keySet()) {
            if (idx < minKeep || idx > maxKeep) toCancel.add(idx);
        }
        for (Integer idx : retryRunnables.keySet()) {
            if (idx < minKeep || idx > maxKeep) toCancel.add(idx);
        }
        for (Integer idx : toCancel) {
            cancelPendingResolution(idx);
        }
    }

    private void preloadAdjacentPages(int center) {
        if (activityDestroyed || pictures == null || pictures.isEmpty()) return;
        int max = Math.min(pictures.size() - 1, center + preloadPages);
        for (int i = center + 1; i <= max; i++) {
            resolvePictureUrl(i, true);
        }
        if (center - 1 >= 0) {
            resolvePictureUrl(center - 1, true);
        }
    }

    private PictureSelectors resolvePictureSelectors(Site targetSite) {
        if (targetSite == null) return null;
        Selector urlSelector = null;
        Selector highResSelector = null;
        String extraJs = null;
        if (targetSite.hasFlag(Site.FLAG_SINGLE_PAGE_BIG_PICTURE) && targetSite.extraRule != null) {
            if (targetSite.extraRule.pictureRule != null
                    && (targetSite.extraRule.pictureRule.url != null
                    || targetSite.extraRule.pictureRule.highRes != null)) {
                urlSelector = targetSite.extraRule.pictureRule.url;
                highResSelector = targetSite.extraRule.pictureRule.highRes;
            } else if (targetSite.extraRule.pictureUrl != null
                    || targetSite.extraRule.pictureHighRes != null) {
                urlSelector = targetSite.extraRule.pictureUrl;
                highResSelector = targetSite.extraRule.pictureHighRes;
            }
            if (!TextUtils.isEmpty(targetSite.extraRule.js)) {
                extraJs = targetSite.extraRule.js;
            }
        }
        if (urlSelector == null && highResSelector == null && targetSite.picUrlSelector != null) {
            urlSelector = targetSite.picUrlSelector;
        }
        if (urlSelector == null && highResSelector == null) {
            return null;
        }
        return new PictureSelectors(urlSelector, highResSelector, extraJs);
    }

    private int nextPageGeneration(int index) {
        Integer cur = pageGenerations.get(index);
        int next = (cur == null ? 0 : cur) + 1;
        pageGenerations.put(index, next);
        return next;
    }

    private boolean isCurrentGeneration(int index, Picture picture, int generation) {
        if (activityDestroyed || isFinishing() || isDestroyed()) return false;
        if (pictures == null || index < 0 || index >= pictures.size()) return false;
        if (pictures.get(index) != picture) return false;
        Integer cur = pageGenerations.get(index);
        return cur != null && cur == generation;
    }

    private void normalizeRefererForSite(Picture picture) {
        if (picture == null || site == null) return;
        if (picture.pic != null
                && (picture.pic.startsWith("file://") || picture.pic.startsWith("content://"))) {
            return;
        }
        if (site.hasFlag(Site.FLAG_SINGLE_PAGE_BIG_PICTURE)) {
            String galleryRefererHost = RegexValidateUtil.getHostFromUrl(site.galleryUrl);
            if (!TextUtils.isEmpty(galleryRefererHost)) {
                String pictureRefererHost = RegexValidateUtil.getHostFromUrl(picture.referer);
                if (!galleryRefererHost.equals(pictureRefererHost)) {
                    picture.referer = galleryRefererHost;
                }
            }
        }
    }

    private void deliverResolvedPicture(int index, Picture picture, boolean forceHighRes) {
        if (composeController == null || picture == null || TextUtils.isEmpty(picture.pic)) return;
        normalizeRefererForSite(picture);
        boolean useHighRes = forceHighRes && viewHighRes && !TextUtils.isEmpty(picture.highRes);
        picture.loadedHighRes = useHighRes;
        String resolved = useHighRes ? picture.highRes : picture.pic;
        composeController.updateResolvedUrl(index, resolved, picture.referer);
    }

    private void markPageFailed(int index) {
        failedPages.add(index);
        if (composeController != null) {
            composeController.markResolutionFailed(index, true);
        }
    }

    private void cancelPendingResolution(int index) {
        nextPageGeneration(index);
        resolving.remove(index);
        Runnable retryTask = retryRunnables.remove(index);
        if (retryTask != null) {
            mainHandler.removeCallbacks(retryTask);
        }
        Call call = activeCalls.remove(index);
        if (call != null) {
            try {
                call.cancel();
            } catch (Throwable ignored) {
            }
        }
        destroyWebViewForIndex(index);
    }

    private void cancelAllPendingResolutions() {
        for (Runnable r : new ArrayList<>(retryRunnables.values())) {
            mainHandler.removeCallbacks(r);
        }
        retryRunnables.clear();
        for (Call call : new ArrayList<>(activeCalls.values())) {
            try {
                call.cancel();
            } catch (Throwable ignored) {
            }
        }
        activeCalls.clear();
        destroyAllWebViews();
        resolving.clear();
        pageGenerations.clear();
    }

    private void destroyWebViewForIndex(int index) {
        Runnable timeout = webViewTimeouts.remove(index);
        if (timeout != null) {
            mainHandler.removeCallbacks(timeout);
        }
        WebView webView = activeWebViews.remove(index);
        destroyWebViewSafely(webView);
    }

    private void destroyAllWebViews() {
        for (Runnable timeout : new ArrayList<>(webViewTimeouts.values())) {
            mainHandler.removeCallbacks(timeout);
        }
        webViewTimeouts.clear();
        for (WebView webView : new ArrayList<>(activeWebViews.values())) {
            destroyWebViewSafely(webView);
        }
        activeWebViews.clear();
    }

    private void destroyWebViewSafely(WebView webView) {
        if (webView == null) return;
        try {
            webView.stopLoading();
            webView.setWebViewClient(new WebViewClient());
            webView.loadUrl("about:blank");
            ViewParent parent = webView.getParent();
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(webView);
            }
            webView.removeAllViews();
            webView.destroy();
        } catch (Throwable ignored) {
        }
    }

    private void retryPicture(final int index) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> retryPicture(index));
            return;
        }
        if (activityDestroyed || isFinishing() || isDestroyed()
                || pictures == null || index < 0 || index >= pictures.size()) {
            return;
        }
        final Picture picture = pictures.get(index);
        if (picture == null) return;

        cancelPendingResolution(index);
        failedPages.remove(index);
        picture.retries = 0;
        if (composeController != null) {
            composeController.markResolutionFailed(index, false);
        }

        PictureSelectors selectors = resolvePictureSelectors(site);
        boolean isLocalFile = picture.pic != null
                && (picture.pic.startsWith("file://") || picture.pic.startsWith("content://"));
        if (selectors != null
                && !isLocalFile
                && !TextUtils.isEmpty(picture.url)
                && !Picture.hasPicPosfix(picture.url)) {
            picture.pic = null;
            if (selectors.highResSelector != null) {
                picture.highRes = null;
            }
            if (composeController != null) {
                composeController.clearResolvedUrlForRetry(index);
            }
        }
        resolvePictureUrl(index, true);
    }

    private void resolvePictureUrl(final int index, final boolean forceHighRes) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> resolvePictureUrl(index, forceHighRes));
            return;
        }
        if (activityDestroyed || isFinishing() || isDestroyed()
                || pictures == null || index < 0 || index >= pictures.size()) {
            return;
        }
        final Picture picture = pictures.get(index);
        if (picture == null) return;

        if (!TextUtils.isEmpty(picture.pic)) {
            failedPages.remove(index);
            deliverResolvedPicture(index, picture, forceHighRes);
            return;
        }
        if (failedPages.contains(index)) {
            return;
        }
        if (TextUtils.isEmpty(picture.url)) {
            markPageFailed(index);
            return;
        }
        if (resolving.contains(index)) {
            return;
        }

        final PictureSelectors selectors = resolvePictureSelectors(site);
        if (selectors == null || Picture.hasPicPosfix(picture.url)) {
            picture.pic = picture.url;
            picture.retries = 0;
            failedPages.remove(index);
            deliverResolvedPicture(index, picture, forceHighRes);
            return;
        }

        resolving.add(index);
        final int generation = nextPageGeneration(index);
        startIndirectResolution(index, picture, selectors, forceHighRes, generation);
    }

    private void startIndirectResolution(
            final int index,
            final Picture picture,
            final PictureSelectors selectors,
            final boolean forceHighRes,
            final int generation
    ) {
        if (!isCurrentGeneration(index, picture, generation)) {
            return;
        }
        if (site != null
                && (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_PICTURE))) {
            resolveViaWebView(index, picture, selectors, forceHighRes, generation);
        } else {
            resolveViaHttp(index, picture, selectors, forceHighRes, generation);
        }
    }

    private void resolveViaHttp(
            final int index,
            final Picture picture,
            final PictureSelectors selectors,
            final boolean forceHighRes,
            final int generation
    ) {
        final Site siteSnapshot = site;
        final String url = picture.url;
        if (siteSnapshot == null || TextUtils.isEmpty(url)) {
            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, false);
            return;
        }
        Call prevCall = activeCalls.remove(index);
        if (prevCall != null) {
            try {
                prevCall.cancel();
            } catch (Throwable ignored) {
            }
        }
        final boolean post = siteSnapshot.hasFlag(Site.FLAG_POST_PICTURE)
                || siteSnapshot.hasFlag(Site.FLAG_POST_ALL);
        Call call = HViewerHttpClient.getCall(url, siteSnapshot.getHeaders(), post,
                new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        if (!isCurrentGeneration(index, picture, generation)) {
                            return;
                        }
                        activeCalls.remove(index);
                        if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("image")) {
                            resolving.remove(index);
                            failedPages.remove(index);
                            picture.pic = url;
                            picture.retries = 0;
                            deliverResolvedPicture(index, picture, forceHighRes);
                            return;
                        }
                        if (!(result instanceof String) || TextUtils.isEmpty((String) result)) {
                            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, true);
                            return;
                        }
                        parseHtmlAndDeliver(index, picture, (String) result, url, selectors, forceHighRes, generation);
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        if (!isCurrentGeneration(index, picture, generation)) {
                            return;
                        }
                        activeCalls.remove(index);
                        boolean allowAutoRetry = error == null
                                || error.getErrorCode() != HViewerHttpClient.HttpError.ERROR_WRONG_URL;
                        handleResolutionFailure(index, picture, selectors, forceHighRes, generation, allowAutoRetry);
                    }
                });
        if (call != null && isCurrentGeneration(index, picture, generation)) {
            activeCalls.put(index, call);
        }
    }

    private void resolveViaWebView(
            final int index,
            final Picture picture,
            final PictureSelectors selectors,
            final boolean forceHighRes,
            final int generation
    ) {
        if (!isCurrentGeneration(index, picture, generation)) {
            return;
        }
        final Site siteSnapshot = site;
        final String url = picture.url;
        if (siteSnapshot == null || TextUtils.isEmpty(url)) {
            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, false);
            return;
        }

        destroyWebViewForIndex(index);

        final WebView webView;
        try {
            webView = new WebView(this);
        } catch (Throwable t) {
            Logger.d(TAG, "Failed to create WebView for picture resolution: " + t.getMessage());
            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, false);
            return;
        }
        activeWebViews.put(index, webView);

        String customUa = null;
        final Map<String, String> extraHeaders = new LinkedHashMap<>();
        List<Pair<String, String>> siteHeaders = siteSnapshot.getHeaders();
        boolean hasRefererHeader = false;
        if (siteHeaders != null) {
            for (Pair<String, String> h : siteHeaders) {
                if (h == null || TextUtils.isEmpty(h.first) || h.second == null) continue;
                String name = h.first.trim();
                String value = h.second.trim();
                if ("cookie".equalsIgnoreCase(name)) {
                    continue;
                } else if ("user-agent".equalsIgnoreCase(name)) {
                    customUa = value;
                } else {
                    if ("referer".equalsIgnoreCase(name)) {
                        hasRefererHeader = true;
                    }
                    extraHeaders.put(name, value);
                }
            }
        }
        if (!hasRefererHeader && !TextUtils.isEmpty(picture.referer)) {
            extraHeaders.put("Referer", picture.referer);
        }

        String mergedCookies = siteSnapshot.cookie != null ? siteSnapshot.cookie : "";
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(webView, true);
            if (!TextUtils.isEmpty(siteSnapshot.cookie)) {
                for (String part : siteSnapshot.cookie.split(";")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        cm.setCookie(url, trimmed);
                    }
                }
                cm.flush();
            }
            String existingCookies = cm.getCookie(url);
            if (!TextUtils.isEmpty(existingCookies)) {
                mergedCookies = HViewerHttpClient.mergeCookies(mergedCookies, existingCookies);
            }
        } catch (Throwable ignored) {
        }

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setBlockNetworkImage(true);
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_CACHE_ELSE_NETWORK);
        String ua;
        if (mergedCookies.contains("cf_clearance=") || HViewerHttpClient.isChallengedOrigin(url)) {
            String browserUa = WebViewHelper.browserUserAgent(this);
            ua = !TextUtils.isEmpty(browserUa) ? browserUa : getResources().getString(R.string.UA);
        } else if (!TextUtils.isEmpty(customUa)) {
            ua = customUa;
        } else {
            ua = getResources().getString(R.string.UA);
        }
        settings.setUserAgentString(ua);

        final boolean[] settled = {false};
        final boolean[] pageFinishedDispatched = {false};

        final Runnable timeoutRunnable = () -> {
            if (settled[0] || activeWebViews.get(index) != webView) return;
            AppLog.append("webview", "picture resolve JS timeout 30s index=" + index
                    + " url=" + AppLog.safeUrl(url));
            settled[0] = true;
            destroyWebViewForIndex(index);
            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, true);
        };
        webViewTimeouts.put(index, timeoutRunnable);
        mainHandler.postDelayed(timeoutRunnable, WEBVIEW_TIMEOUT_MS);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                if (settled[0]
                        || pageFinishedDispatched[0]
                        || !isCurrentGeneration(index, picture, generation)
                        || activeWebViews.get(index) != view) {
                    return;
                }
                pageFinishedDispatched[0] = true;
                final Runnable captureHtml = () -> {
                    if (settled[0]
                            || !isCurrentGeneration(index, picture, generation)
                            || activeWebViews.get(index) != view) {
                        if (activeWebViews.get(index) == view) {
                            destroyWebViewForIndex(index);
                        }
                        return;
                    }
                    try {
                        view.evaluateJavascript(
                                "(function(){return document.documentElement ? document.documentElement.outerHTML : '';})()",
                                value -> {
                                    if (settled[0]) {
                                        if (activeWebViews.get(index) == view) {
                                            destroyWebViewForIndex(index);
                                        }
                                        return;
                                    }
                                    settled[0] = true;
                                    if (activeWebViews.get(index) == view) {
                                        destroyWebViewForIndex(index);
                                    }
                                    if (!isCurrentGeneration(index, picture, generation)) {
                                        return;
                                    }
                                    String html = decodeJsString(value);
                                    if (TextUtils.isEmpty(html)) {
                                        handleResolutionFailure(index, picture, selectors, forceHighRes, generation, true);
                                        return;
                                    }
                                    parseHtmlAndDeliver(index, picture, html, url, selectors, forceHighRes, generation);
                                });
                    } catch (Throwable t) {
                        if (!settled[0]) {
                            settled[0] = true;
                            if (activeWebViews.get(index) == view) {
                                destroyWebViewForIndex(index);
                            }
                            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, true);
                        }
                    }
                };
                if (!TextUtils.isEmpty(selectors.extraJs)) {
                    try {
                        view.evaluateJavascript(selectors.extraJs, null);
                    } catch (Throwable ignored) {
                    }
                    mainHandler.postDelayed(captureHtml, WEBVIEW_EXTRA_JS_DELAY_MS);
                } else {
                    captureHtml.run();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && !request.isForMainFrame()) return;
                AppLog.append("webview", "picture resolve onReceivedError index=" + index
                        + " code=" + (error != null ? error.getErrorCode() : -1)
                        + " desc=" + (error != null ? error.getDescription() : null)
                        + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                ? request.getUrl().toString() : url));
                if (settled[0] || activeWebViews.get(index) != view) return;
                settled[0] = true;
                destroyWebViewForIndex(index);
                handleResolutionFailure(index, picture, selectors, forceHighRes, generation, true);
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                            WebResourceResponse errorResponse) {
                int status = errorResponse != null ? errorResponse.getStatusCode() : -1;
                boolean mainFrame = request == null || request.isForMainFrame();
                if (!mainFrame && status != 403 && status != 429 && status < 500) return;
                AppLog.append("webview", "picture resolve onReceivedHttpError index=" + index
                        + " status=" + status + " mainFrame=" + mainFrame
                        + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                ? request.getUrl().toString() : url));
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
                if (consoleMessage != null
                        && (consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR
                                || consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.WARNING)) {
                    String msg = consoleMessage.message();
                    if (msg != null && msg.length() > 300) msg = msg.substring(0, 300);
                    AppLog.append("webview", "picture resolve console index=" + index + " "
                            + consoleMessage.messageLevel() + " " + msg
                            + " src=" + AppLog.safeUrl(consoleMessage.sourceId())
                            + ":" + consoleMessage.lineNumber());
                }
                return super.onConsoleMessage(consoleMessage);
            }
        });

        try {
            if (extraHeaders.isEmpty()) {
                webView.loadUrl(url);
            } else {
                webView.loadUrl(url, extraHeaders);
            }
        } catch (Throwable t) {
            settled[0] = true;
            destroyWebViewForIndex(index);
            handleResolutionFailure(index, picture, selectors, forceHighRes, generation, false);
        }
    }

    private static String decodeJsString(String raw) {
        if (TextUtils.isEmpty(raw) || "null".equals(raw)) return "";
        try {
            JsonElement element = JsonParser.parseString(raw);
            if (element != null && element.isJsonPrimitive()) {
                return element.getAsString();
            }
        } catch (Throwable ignored) {
        }
        return raw;
    }

    private void parseHtmlAndDeliver(
            final int index,
            final Picture picture,
            final String html,
            final String sourceUrl,
            final PictureSelectors selectors,
            final boolean forceHighRes,
            final int generation
    ) {
        bgExecutor.execute(() -> {
            if (activityDestroyed) return;
            String parsedPic = (selectors.urlSelector != null)
                    ? RuleParser.getPictureUrl(html, selectors.urlSelector, sourceUrl) : "";
            String parsedHighRes = (selectors.highResSelector != null)
                    ? RuleParser.getPictureUrl(html, selectors.highResSelector, sourceUrl) : "";
            if (TextUtils.isEmpty(parsedPic) && !TextUtils.isEmpty(parsedHighRes)) {
                parsedPic = parsedHighRes;
            }
            final String finalPic = parsedPic;
            final String finalHighRes = parsedHighRes;
            mainHandler.post(() -> {
                if (!isCurrentGeneration(index, picture, generation)) {
                    return;
                }
                if (!TextUtils.isEmpty(finalPic)) {
                    resolving.remove(index);
                    failedPages.remove(index);
                    picture.pic = finalPic;
                    if (!TextUtils.isEmpty(finalHighRes)) {
                        picture.highRes = finalHighRes;
                    }
                    picture.retries = 0;
                    picture.referer = picture.url;
                    deliverResolvedPicture(index, picture, forceHighRes);
                } else {
                    handleResolutionFailure(index, picture, selectors, forceHighRes, generation, true);
                }
            });
        });
    }

    private void handleResolutionFailure(
            final int index,
            final Picture picture,
            final PictureSelectors selectors,
            final boolean forceHighRes,
            final int generation,
            final boolean allowAutoRetry
    ) {
        if (!isCurrentGeneration(index, picture, generation)) {
            return;
        }
        if (allowAutoRetry && picture.retries < MAX_AUTO_RETRIES) {
            picture.retries++;
            long delayMs = RETRY_BACKOFF_BASE_MS * picture.retries;
            Runnable retryTask = () -> {
                retryRunnables.remove(index);
                if (!isCurrentGeneration(index, picture, generation)) {
                    return;
                }
                startIndirectResolution(index, picture, selectors, forceHighRes, generation);
            };
            Runnable prevRetry = retryRunnables.put(index, retryTask);
            if (prevRetry != null) {
                mainHandler.removeCallbacks(prevRetry);
            }
            mainHandler.postDelayed(retryTask, delayMs);
        } else {
            resolving.remove(index);
            markPageFailed(index);
        }
    }

    private void showSnackBarOnUi(final String msg) {
        mainHandler.post(() -> {
            if (!activityDestroyed && !isFinishing() && !isDestroyed()) {
                showSnackBar(msg);
            }
        });
    }

    private void savePicture(int index) {
        if (pictures == null || index < 0 || index >= pictures.size()) return;
        final Picture picture = pictures.get(index);
        final String url = (viewHighRes && !TextUtils.isEmpty(picture.highRes)) ? picture.highRes
                : (!TextUtils.isEmpty(picture.pic) ? picture.pic : picture.url);
        if (TextUtils.isEmpty(url)) {
            showSnackBar("图片地址为空");
            return;
        }
        ImageLoader.fetchImageBytes(this, url, site.cookie, picture.referer,
                new ImageLoader.ImageBytesCallback() {
                    @Override
                    public void onSuccess(byte[] bytes) {
                        if (activityDestroyed) return;
                        if (bytes == null || bytes.length == 0) {
                            showSnackBarOnUi("图片下载失败");
                            return;
                        }
                        try {
                            String postfix = FileType.getFileType(bytes, FileType.TYPE_IMAGE);
                            if (TextUtils.isEmpty(postfix)) postfix = "jpg";
                            String fileName = FileHelper.filenameFilter(collection.title) + "_" + (index + 1) + "." + postfix;
                            DocumentFile doc = FileHelper.createFileIfNotExist(fileName, DownloadManager.getDownloadPath(), "Pictures");
                            if (doc != null) {
                                boolean ok = FileHelper.writeBytes(bytes, doc);
                                if (ok) {
                                    showSnackBarOnUi("已保存到 " + Uri.decode(doc.getUri().toString()));
                                } else {
                                    showSnackBarOnUi("保存失败，请检查存储空间或目录权限");
                                }
                            } else {
                                showSnackBarOnUi("保存失败，请检查下载目录");
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                            showSnackBarOnUi("保存失败");
                        }
                    }

                    @Override
                    public void onFailure(Throwable error) {
                        showSnackBarOnUi("图片下载失败");
                    }
                });
    }

    private void sharePicture(int index) {
        if (pictures == null || index < 0 || index >= pictures.size()) return;
        final Picture picture = pictures.get(index);
        final String url = (viewHighRes && !TextUtils.isEmpty(picture.highRes)) ? picture.highRes
                : (!TextUtils.isEmpty(picture.pic) ? picture.pic : picture.url);
        if (TextUtils.isEmpty(url)) return;
        ImageLoader.fetchImageBytes(this, url, site.cookie, picture.referer,
                new ImageLoader.ImageBytesCallback() {
                    @Override
                    public void onSuccess(byte[] bytes) {
                        if (activityDestroyed) return;
                        if (bytes == null || bytes.length == 0) {
                            showSnackBarOnUi("分享失败");
                            return;
                        }
                        try {
                            String postfix = FileType.getFileType(bytes, FileType.TYPE_IMAGE);
                            if (TextUtils.isEmpty(postfix)) postfix = "jpg";
                            File shareDir = new File(getCacheDir(), "share");
                            if (!shareDir.exists()) {
                                shareDir.mkdirs();
                            } else {
                                // Prune old temp share files (> 30 min) so cache does not grow unboundedly.
                                File[] oldFiles = shareDir.listFiles();
                                if (oldFiles != null) {
                                    long cutoff = System.currentTimeMillis() - 30L * 60L * 1000L;
                                    for (File f : oldFiles) {
                                        if (f.isFile() && f.lastModified() < cutoff) {
                                            f.delete();
                                        }
                                    }
                                }
                            }
                            File outFile = new File(shareDir, "share_" + System.currentTimeMillis() + "." + postfix);
                            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                fos.write(bytes);
                                fos.flush();
                            }
                            final Uri shareUri = FileProvider.getUriForFile(
                                    PictureViewerActivity.this,
                                    getPackageName() + ".fileprovider",
                                    outFile);
                            mainHandler.post(() -> {
                                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                                try {
                                    Intent intent = new Intent(Intent.ACTION_SEND);
                                    intent.setType("image/*");
                                    intent.putExtra(Intent.EXTRA_STREAM, shareUri);
                                    intent.setClipData(ClipData.newRawUri("", shareUri));
                                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    startActivity(Intent.createChooser(intent, "分享图片"));
                                } catch (Exception e) {
                                    e.printStackTrace();
                                    showSnackBar("分享失败");
                                }
                            });
                        } catch (Exception e) {
                            e.printStackTrace();
                            showSnackBarOnUi("分享失败");
                        }
                    }

                    @Override
                    public void onFailure(Throwable error) {
                        showSnackBarOnUi("分享失败");
                    }
                });
    }

    private void showInfo(int index) {
        if (pictures == null || index < 0 || index >= pictures.size()) return;
        Picture pic = pictures.get(index);
        StringBuilder sb = new StringBuilder();
        sb.append("页码: ").append(index + 1).append(" / ").append(pictures.size()).append("\n");
        if (!TextUtils.isEmpty(pic.url)) sb.append("页面: ").append(pic.url).append("\n");
        if (!TextUtils.isEmpty(pic.pic)) sb.append("图片: ").append(pic.pic).append("\n");
        if (!TextUtils.isEmpty(pic.highRes)) sb.append("高清: ").append(pic.highRes).append("\n");
        if (!TextUtils.isEmpty(pic.thumbnail)) sb.append("缩略: ").append(pic.thumbnail);
        composeController.getInfoLines().setValue(sb.toString());
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (volumeKeyEnabled && composeController != null) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                composeController.requestRelativePage(-1);
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                composeController.requestRelativePage(1);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (volumeKeyEnabled && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onDestroy() {
        activityDestroyed = true;
        cancelAllPendingResolutions();
        failedPages.clear();
        mainHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        if (collectionActivity != null) {
            collectionActivity.setPictureViewerActivity(null);
            collectionActivity = null;
        }
        super.onDestroy();
    }
}
