package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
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

import androidx.core.util.Pair;

import com.umeng.analytics.MobclickAgent;

import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Category;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Rule;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.dataholders.SiteTagHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.UpdateManager;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.MainComposeHost;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.warp.WarpManager;

/**
 * 主界面（纯原生 Jetpack Compose）。
 */
public class MainActivity extends BaseActivity {

    private static final int RESULT_ADD_SITE = 1;
    private static final int RESULT_MODIFY_SITE = 2;
    private static final int RESULT_LOGIN = 3;
    private static final int RESULT_SITE_MARKET = 4;
    private static final int RESULT_SETTING = 5;
    private static final int RESULT_CF_CHALLENGE = 6;
    private static final long CF_CANCEL_COOLDOWN_MS = 30_000L;

    private static final AtomicBoolean startupDownloadRecovered = new AtomicBoolean(false);

    private SiteHolder siteHolder;
    private SiteTagHolder siteTagHolder;
    private DownloadManager downloadManager;
    private MainComposeHost.Controller composeController;

    private Site currSite;
    private Category currCategory;
    private String currUrl;
    private String currKeyword;
    private String nextPageUrl;
    private int startPage = 0;
    private int currPage = 0;
    private boolean onePage = false;
    private boolean isLoadingMore = false;
    private boolean isEndReached = false;
    private boolean isSearchMode = false;

    private final List<Collection> collectionList = new ArrayList<>();
    private final java.util.Set<String> coverRequests = new java.util.HashSet<>();
    private final java.util.Set<Integer> loginPromptedSiteIds = new java.util.HashSet<>();
    private WebView mWebView;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newFixedThreadPool(2);
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean activityDestroyed = false;
    private Runnable jsTimeoutRunnable;
    private Runnable jsRetryRunnable;
    private boolean jsResultDelivered = false;
    private boolean jsFetchIsLoadMore = false;
    private int jsScrollRetries = 0;
    private String jsLoadedUrl = null;
    private Intent pendingTagIntent = null;

    private boolean cfChallengeInFlight = false;
    private String lastCfCancelHost = null;
    private long lastCfCancelAt = 0L;
    private int pendingCfPage = 0;
    private boolean pendingCfIsLoadMore = false;

    // Back stack of list pages (site / category / tag / search), so the
    // back gesture returns to the previous page instead of exiting.
    private static class NavState {
        Site site;
        Category category;
        String url;
        String keyword;
        String title;
        boolean searchMode;
        int startPage;
        int currPage;
        boolean onePage;
        boolean endReached;
        String nextPageUrl;
        String jsLoadedUrl;
        List<Collection> collections;
        // Non-null: this entry is a collection detail page that was
        // cleared when its tag search jumped back to MainActivity
        // (singleTask). Back reopens the detail instead of a list.
        Collection reopenCollection;
    }

    private final Deque<NavState> navStack = new ArrayDeque<>();
    private int fetchGeneration = 0;

    // Next-page UI state mirrored into Compose (skeleton placeholders,
    // tap-to-retry row, prefetch gate).
    private void setLoadingMore(boolean v) {
        isLoadingMore = v;
        composeController.getLoadingMore().setValue(v);
    }

    private void updateHasMore() {
        composeController.getHasMore().setValue(!onePage && !isEndReached);
    }

    private Rule activeListRule(Site site, boolean searchMode) {
        if (site == null) return null;
        return (searchMode && site.searchRule != null && site.searchRule.item != null)
                ? site.searchRule : site.indexRule;
    }

    private static java.util.Map<String, String> buildWebViewHeaders(Site site, String targetUrl) {
        java.util.Map<String, String> map = new java.util.HashMap<>();
        if (site == null) return map;
        List<Pair<String, String>> headers = site.getHeaders();
        if (headers != null) {
            for (Pair<String, String> h : headers) {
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

    private void cancelJsPending() {
        if (jsTimeoutRunnable != null) {
            mainHandler.removeCallbacks(jsTimeoutRunnable);
            jsTimeoutRunnable = null;
        }
        if (jsRetryRunnable != null) {
            mainHandler.removeCallbacks(jsRetryRunnable);
            jsRetryRunnable = null;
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

    private void syncWebViewForSite(Site site) {
        if (site != null && (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_INDEX))) {
            if (mWebView == null) {
                mWebView = new WebView(this);
                WebSettings settings = mWebView.getSettings();
                settings.setJavaScriptEnabled(true);
                settings.setBlockNetworkImage(true);
                settings.setDomStorageEnabled(true);
                settings.setUseWideViewPort(true);
                settings.setLoadWithOverviewMode(true);
                settings.setUserAgentString(getResources().getString(R.string.UA));
                settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
                mWebView.addJavascriptInterface(this, "HtmlParser");
                composeController.getHeadlessWebView().setValue(mWebView);
            }
        } else {
            destroyWebView();
        }
    }

    private void pushCurrentNavState() {
        if (currSite == null || TextUtils.isEmpty(currUrl)) return;
        NavState st = new NavState();
        st.site = currSite;
        st.category = currCategory;
        st.url = currUrl;
        st.keyword = currKeyword;
        st.title = composeController.getCurrentTitle().getValue();
        st.searchMode = isSearchMode;
        st.startPage = startPage;
        st.currPage = currPage;
        st.onePage = onePage;
        st.endReached = isEndReached;
        st.nextPageUrl = nextPageUrl;
        st.jsLoadedUrl = jsLoadedUrl;
        st.collections = new ArrayList<>(collectionList);
        navStack.push(st);
        while (navStack.size() > 30) navStack.removeLast();
    }

    private void pushCollectionNavState(Site site, Collection collection) {
        if (site == null || collection == null) return;
        NavState st = new NavState();
        st.site = site;
        st.reopenCollection = collection;
        navStack.push(st);
        while (navStack.size() > 30) navStack.removeLast();
    }

    private boolean restorePreviousNavState() {
        NavState st = navStack.poll();
        if (st == null || st.site == null) return false;
        if (st.reopenCollection != null) {
            // Tag search came from this detail page. Restore the list
            // underneath first, then reopen the detail on top of it, so
            // back from the detail lands on that list (not the search).
            NavState under = navStack.peek();
            if (under != null && under.reopenCollection == null && under.site != null) {
                navStack.poll();
                applyNavState(under);
            }
            HViewerApplication.temp = st.site;
            HViewerApplication.temp2 = st.reopenCollection;
            startActivity(new Intent(this, CollectionActivity.class));
            return true;
        }
        applyNavState(st);
        return true;
    }

    private void applyNavState(NavState st) {
        fetchGeneration++; // drop in-flight results for the page we leave
        cancelJsPending();
        coverRequests.clear();
        composeController.clearCoverExpand();
        currSite = st.site;
        currCategory = st.category;
        currUrl = st.url;
        currKeyword = st.keyword;
        isSearchMode = st.searchMode;
        startPage = st.startPage;
        currPage = st.currPage;
        onePage = st.onePage;
        isEndReached = st.endReached;
        nextPageUrl = st.nextPageUrl;
        jsLoadedUrl = st.jsLoadedUrl;
        syncWebViewForSite(currSite);
        setLoadingMore(false);
        composeController.getLoadMoreFailed().setValue(false);
        composeController.getCurrentPage().setValue(currPage);
        updateHasMore();
        composeController.getCurrentSiteId().setValue(currSite.sid);
        composeController.getCurrentTitle().setValue(
                st.title != null ? st.title : currSite.title);
        composeController.setCategories(currSite.categories);
        composeController.getSelectedCategoryKey().setValue(
                currCategory != null ? currCategory.title + "\n" + currCategory.url : null);
        composeController.getLoading().setValue(false);
        collectionList.clear();
        if (st.collections != null) collectionList.addAll(st.collections);
        composeController.setCollections(collectionList);
        if (collectionList.isEmpty()) resetAndFetch();
    }

    @Override
    public void onBackPressed() {
        if (restorePreviousNavState()) return;
        super.onBackPressed();
    }

    public int getCollapsedBarHeight() {
        return 0;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setSwipeBackEnable(false);
        setDoubleBackExitEnabled(true);

        // 上次闪退还没发过日志: 提示一键发送 (含闪退记录)
        mainHandler.postDelayed(() -> {
            try {
                if (!activityDestroyed && !isFinishing() && !isDestroyed()
                        && ml.puredark.hviewer.helpers.AppLog.hasUnuploadedCrash(this)) {
                    ml.puredark.hviewer.helpers.AppLog.markCrashPrompted(this);
                    ml.puredark.hviewer.helpers.AppLog.showCrashPrompt(this);
                }
            } catch (Throwable ignored) {}
        }, 1500);

        composeController = new MainComposeHost.Controller(this);
        composeController.getInitialLoading().setValue(true);
        composeController.getLoading().setValue(true);
        composeController.attach(new MainComposeHost.Callbacks() {
            @Override
            public void onSelectSite(Site site) {
                if (currSite == null || site == null || site.sid != currSite.sid)
                    pushCurrentNavState();
                selectSite(site);
            }

            @Override
            public void onSiteLogin(Site site) {
                HViewerApplication.temp = site;
                startActivityForResult(new Intent(MainActivity.this, LoginActivity.class), RESULT_LOGIN);
            }

            @Override
            public void onSiteEdit(Site site) {
                HViewerApplication.temp = site;
                startActivityForResult(new Intent(MainActivity.this, ModifySiteActivity.class), RESULT_MODIFY_SITE);
            }

            @Override
            public void onSiteDelete(Site site) {
                if (site == null) return;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    siteHolder.deleteSite(site);
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (!activityDestroyed && !isFinishing() && !isDestroyed()) {
                            applyLoadedSites(groups);
                        }
                    });
                });
            }

            @Override
            public void onSiteMoveToGroup(Site site, SiteGroup targetGroup) {
                if (site == null || targetGroup == null) return;
                final int sid = site.sid;
                final int targetGid = targetGroup.gid;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    siteHolder.beginTransaction();
                    try {
                        List<Pair<SiteGroup, List<Site>>> currentGroups = siteHolder.getSites();
                        Site dbSite = null;
                        int maxIndex = 0;
                        for (Pair<SiteGroup, List<Site>> pair : currentGroups) {
                            if (pair.first != null && pair.first.gid == targetGid && pair.second != null) {
                                for (Site s : pair.second) {
                                    if (s != null && s.index > maxIndex) maxIndex = s.index;
                                }
                                if (pair.second.size() > maxIndex) maxIndex = pair.second.size();
                            }
                            if (dbSite == null && pair.second != null) {
                                for (Site s : pair.second) {
                                    if (s != null && s.sid == sid) {
                                        dbSite = s;
                                        break;
                                    }
                                }
                            }
                        }
                        if (dbSite != null && dbSite.gid != targetGid) {
                            dbSite.gid = targetGid;
                            dbSite.index = maxIndex + 1;
                            siteHolder.updateSite(dbSite);
                        }
                        siteHolder.setTransactionSuccessful();
                    } finally {
                        siteHolder.endTransaction();
                    }
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        syncCurrSiteMetadata(groups);
                        composeController.setSites(groups);
                        composeController.requestExpandGroup(targetGid);
                    });
                });
            }

            @Override
            public void onSiteCreateGroupAndMove(Site site, String groupTitle) {
                if (site == null || groupTitle == null) return;
                final String trimmedTitle = groupTitle.trim();
                if (trimmedTitle.isEmpty()) return;
                final int sid = site.sid;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    int createdGid = -1;
                    siteHolder.beginTransaction();
                    try {
                        List<Pair<SiteGroup, List<Site>>> currentGroups = siteHolder.getSites();
                        int maxGroupIndex = 0;
                        Site dbSite = null;
                        for (Pair<SiteGroup, List<Site>> pair : currentGroups) {
                            if (pair.first != null && pair.first.index > maxGroupIndex) {
                                maxGroupIndex = pair.first.index;
                            }
                            if (dbSite == null && pair.second != null) {
                                for (Site s : pair.second) {
                                    if (s != null && s.sid == sid) {
                                        dbSite = s;
                                        break;
                                    }
                                }
                            }
                        }
                        if (currentGroups.size() > maxGroupIndex) {
                            maxGroupIndex = currentGroups.size();
                        }
                        SiteGroup newGroup = new SiteGroup(0, trimmedTitle);
                        newGroup.index = maxGroupIndex + 1;
                        createdGid = siteHolder.addSiteGroup(newGroup);
                        if (createdGid > 0 && dbSite != null) {
                            dbSite.gid = createdGid;
                            dbSite.index = 1;
                            siteHolder.updateSite(dbSite);
                        }
                        siteHolder.setTransactionSuccessful();
                    } finally {
                        siteHolder.endTransaction();
                    }
                    final int targetGid = createdGid;
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        syncCurrSiteMetadata(groups);
                        composeController.setSites(groups);
                        if (targetGid > 0) {
                            composeController.requestExpandGroup(targetGid);
                        }
                    });
                });
            }

            @Override
            public void onSiteMoveOrder(Site site, int delta) {
                if (site == null || delta == 0) return;
                final int sid = site.sid;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    siteHolder.beginTransaction();
                    try {
                        List<Pair<SiteGroup, List<Site>>> currentGroups = siteHolder.getSites();
                        List<Site> siblings = null;
                        int pos = -1;
                        for (Pair<SiteGroup, List<Site>> pair : currentGroups) {
                            if (pair.second == null) continue;
                            for (int i = 0; i < pair.second.size(); i++) {
                                Site s = pair.second.get(i);
                                if (s != null && s.sid == sid) {
                                    siblings = new ArrayList<>(pair.second);
                                    pos = i;
                                    break;
                                }
                            }
                            if (siblings != null) break;
                        }
                        if (siblings != null && pos >= 0) {
                            int targetPos = pos + delta;
                            if (targetPos >= 0 && targetPos < siblings.size()) {
                                java.util.Collections.swap(siblings, pos, targetPos);
                                for (int i = 0; i < siblings.size(); i++) {
                                    Site s = siblings.get(i);
                                    s.index = i + 1;
                                    siteHolder.updateSiteIndex(s);
                                }
                            }
                        }
                        siteHolder.setTransactionSuccessful();
                    } finally {
                        siteHolder.endTransaction();
                    }
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        syncCurrSiteMetadata(groups);
                        composeController.setSites(groups);
                    });
                });
            }

            @Override
            public void onSiteGroupRename(SiteGroup group, String newTitle) {
                if (group == null || newTitle == null) return;
                final String trimmedTitle = newTitle.trim();
                if (trimmedTitle.isEmpty()) return;
                final int gid = group.gid;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    siteHolder.beginTransaction();
                    try {
                        List<SiteGroup> dbGroups = siteHolder.getGroups();
                        for (SiteGroup g : dbGroups) {
                            if (g != null && g.gid == gid) {
                                g.title = trimmedTitle;
                                siteHolder.updateSiteGroup(g);
                                break;
                            }
                        }
                        siteHolder.setTransactionSuccessful();
                    } finally {
                        siteHolder.endTransaction();
                    }
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        composeController.setSites(groups);
                    });
                });
            }

            @Override
            public void onSiteGroupMoveOrder(SiteGroup group, int delta) {
                if (group == null || delta == 0) return;
                final int gid = group.gid;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    siteHolder.beginTransaction();
                    try {
                        List<SiteGroup> dbGroups = siteHolder.getGroups();
                        int pos = -1;
                        for (int i = 0; i < dbGroups.size(); i++) {
                            SiteGroup g = dbGroups.get(i);
                            if (g != null && g.gid == gid) {
                                pos = i;
                                break;
                            }
                        }
                        if (pos >= 0) {
                            int targetPos = pos + delta;
                            if (targetPos >= 0 && targetPos < dbGroups.size()) {
                                java.util.Collections.swap(dbGroups, pos, targetPos);
                                for (int i = 0; i < dbGroups.size(); i++) {
                                    SiteGroup g = dbGroups.get(i);
                                    g.index = i + 1;
                                    siteHolder.updateSiteGroupIndex(g);
                                }
                            }
                        }
                        siteHolder.setTransactionSuccessful();
                    } finally {
                        siteHolder.endTransaction();
                    }
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        composeController.setSites(groups);
                    });
                });
            }

            @Override
            public void onSiteGroupDelete(SiteGroup group) {
                if (group == null) return;
                // Delete the group together with its sites (confirmed in
                // the sheet). Only reselect a site when the current one
                // was inside the deleted group; otherwise just refresh
                // the drawer list so browsing is not interrupted.
                boolean currentDeleted = false;
                if (currSite != null) {
                    for (Pair<SiteGroup, List<Site>> pair : composeController.getSiteGroups()) {
                        if (pair.first != null && pair.first.gid == group.gid
                                && pair.second != null) {
                            for (Site s : pair.second) {
                                if (s.sid == currSite.sid) currentDeleted = true;
                            }
                        }
                    }
                }
                final boolean needReselect = currentDeleted;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    siteHolder.deleteSiteGroup(group);
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        if (needReselect) {
                            currSite = null;
                            applyLoadedSites(groups);
                        } else {
                            composeController.setSites(groups);
                        }
                    });
                });
            }

            @Override
            public void onSelectCategory(Category category) {
                if (currCategory == null || !TextUtils.equals(currUrl, category.url))
                    pushCurrentNavState();
                currCategory = category;
                composeController.getSelectedCategoryKey().setValue(
                        category.title + "\n" + category.url);
                if (currSite != null && category.title != null) {
                    SharedPreferencesUtil.saveData(MainActivity.this,
                            "site_last_category_" + currSite.sid, category.title);
                }
                isSearchMode = false;
                currKeyword = null;
                currUrl = category.url;
                composeController.getCurrentTitle().setValue(
                        (currSite != null ? currSite.title : "") + " · " + category.title);
                resetAndFetch();
            }

            @Override
            public void onCollectionClick(Collection collection, boolean fromCoverExpand) {
                if (currSite == null || collection == null) return;
                HViewerApplication.temp = currSite;
                HViewerApplication.temp2 = collection;
                Intent intent = new Intent(MainActivity.this, CollectionActivity.class);
                intent.putExtra(CollectionActivity.EXTRA_FROM_COVER_EXPAND, fromCoverExpand);
                startActivity(intent);
                if (fromCoverExpand) {
                    // The cover already grew to the detail hero's exact
                    // geometry, so swap windows with no transition. The
                    // theme push would slide the detail in over the
                    // landed cover (and PrivacyGuard's cover under it),
                    // flashing the whole interface. Page navigation
                    // elsewhere keeps the WeChat-style push; only the
                    // cover tap uses the expand.
                    overridePendingTransition(0, 0);
                }
            }

            @Override
            public void onRequestCover(Collection collection) {
                requestCover(collection);
            }

            @Override
            public void onRefresh() {
                resetAndFetch();
            }

            @Override
            public void onLoadMore() {
                if (!onePage && !isLoadingMore && !isEndReached && currSite != null) {
                    composeController.getLoadMoreFailed().setValue(false);
                    setLoadingMore(true);
                    fetchCollections(currPage + 1, true);
                }
            }

            @Override
            public void onJumpToPage(int page) {
                jumpToPage(page);
            }

            @Override
            public void onSearch(String keyword) {
                if (currSite == null) return;
                if (TextUtils.isEmpty(currSite.searchUrl)) {
                    showSnackBar("当前站点不支持搜索");
                    return;
                }
                pushCurrentNavState();
                isSearchMode = true;
                currCategory = null;
                composeController.getSelectedCategoryKey().setValue(null);
                currKeyword = keyword;
                currUrl = currSite.searchUrl;
                dbExecutor.execute(() -> {
                    if (HViewerApplication.searchHistoryHolder != null) {
                        HViewerApplication.searchHistoryHolder.addSearchHistory(keyword);
                    }
                });
                composeController.getCurrentTitle().setValue(currSite.title + " · " + keyword);
                resetAndFetch();
            }

            @Override
            public void onOpenSiteSearch() {
                Intent intent = new Intent(MainActivity.this, MultiSearchActivity.class);
                if (currSite != null) intent.putExtra(MultiSearchActivity.EXTRA_SID, currSite.sid);
                intent.putExtra(MultiSearchActivity.EXTRA_SINGLE, true);
                startActivity(intent);
            }

            @Override
            public void onOpenMultiSearch() {
                Intent intent = new Intent(MainActivity.this, MultiSearchActivity.class);
                if (currSite != null) intent.putExtra(MultiSearchActivity.EXTRA_SID, currSite.sid);
                intent.putExtra(MultiSearchActivity.EXTRA_GROUP, true);
                startActivity(intent);
            }

            @Override
            public void onToggleGrid() {
                int cur = composeController.getGridColumns().getValue();
                int next = cur >= 3 ? 1 : cur + 1;
                composeController.getGridColumns().setValue(next);
                composeController.isGrid().setValue(next > 1);
                SharedPreferencesUtil.saveData(MainActivity.this, "main_grid_columns", next);
                if (currSite != null) {
                    currSite.isGrid = next > 1;
                    final Site siteSnapshot = currSite;
                    dbExecutor.execute(() -> {
                        if (!activityDestroyed && siteHolder != null) {
                            siteHolder.updateSite(siteSnapshot);
                        }
                    });
                }
            }

            @Override
            public void onOpenFavourite() {
                startActivity(new Intent(MainActivity.this, FavouriteActivity.class));
            }

            @Override
            public void onOpenHistory() {
                startActivity(new Intent(MainActivity.this, HistoryActivity.class));
            }

            @Override
            public void onOpenDownload() {
                startActivity(new Intent(MainActivity.this, DownloadActivity.class));
            }

            @Override
            public void onOpenSetting() {
                startActivityForResult(new Intent(MainActivity.this, SettingActivity.class), RESULT_SETTING);
            }

            @Override
            public void onOpenAddSite() {
                startActivityForResult(new Intent(MainActivity.this, AddSiteActivity.class), RESULT_ADD_SITE);
            }

            @Override
            public void onOpenMarket() {
                startActivityForResult(new Intent(MainActivity.this, MarketActivity.class), RESULT_SITE_MARKET);
            }

            @Override
            public void onExit() {
                finish();
            }
        });

        Intent intent = getIntent();
        if (intent != null && "search".equals(intent.getAction())) {
            pendingTagIntent = intent;
        }

        loadSitesAndSelectInitial();

        // Recover any downloads left in STATUS_GETTING/STATUS_DOWNLOADING from a
        // prior process kill, strictly off the UI thread.
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            try {
                downloadManager = new DownloadManager(getApplicationContext());
                if (startupDownloadRecovered.compareAndSet(false, true)) {
                    downloadManager.getDownloadingTasks();
                    if (!downloadManager.isDownloading()) {
                        downloadManager.setAllPaused();
                        downloadManager.saveDownloadingTasks();
                    }
                }
            } catch (Throwable ignored) {
            }
        });

        // Silent update check
        mainHandler.postDelayed(() -> {
            try {
                if (!activityDestroyed && !isFinishing() && !isDestroyed()) {
                    UpdateManager.checkUpdate(this);
                }
            } catch (Throwable ignored) {
            }
        }, 1200);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (composeController != null) {
            composeController.clearCoverExpand();
        }
        if (intent != null && "search".equals(intent.getAction())) {
            if (currSite == null) {
                pendingTagIntent = intent;
            } else {
                handleTagIntent(intent);
            }
        }
    }

    // Tag search: back should return to the detail page the tag was
    // tapped on, then to the list under it. MainActivity is singleTask,
    // so arriving here cleared that detail activity; record it in the
    // nav stack (temp/temp2 still hold its site/collection).
    private void pushTagReturnStates(Intent intent) {
        pushCurrentNavState();
        if (intent.getBooleanExtra("returnToCollection", false)
                && HViewerApplication.temp instanceof Site
                && HViewerApplication.temp2 instanceof Collection) {
            pushCollectionNavState((Site) HViewerApplication.temp,
                    (Collection) HViewerApplication.temp2);
        }
    }

    private void handleTagIntent(Intent intent) {
        Object obj = intent.getSerializableExtra("tag");
        Site targetSite = (HViewerApplication.temp instanceof Site)
                ? (Site) HViewerApplication.temp : currSite;
        if (obj instanceof Tag && targetSite != null) {
            Tag tag = (Tag) obj;
            boolean hasTagUrl = !TextUtils.isEmpty(tag.url);
            boolean hasKeywordSearch = !TextUtils.isEmpty(tag.title) && !TextUtils.isEmpty(targetSite.searchUrl);
            if (!hasTagUrl && !hasKeywordSearch) {
                return;
            }
            pushTagReturnStates(intent);
            if (currSite == null || currSite.sid != targetSite.sid) {
                currSite = targetSite;
                composeController.getCurrentSiteId().setValue(currSite.sid);
                composeController.setCategories(currSite.categories);
                syncWebViewForSite(currSite);
            }
            currCategory = null;
            composeController.getSelectedCategoryKey().setValue(null);
            if (hasTagUrl) {
                isSearchMode = false;
                currKeyword = null;
                currUrl = tag.url;
            } else {
                isSearchMode = true;
                currKeyword = tag.title;
                currUrl = currSite.searchUrl;
            }
            composeController.getCurrentTitle().setValue(currSite.title + " · " + tag.title);
            resetAndFetch();
        }
    }

    private void ensureHoldersOnDbThread() {
        if (siteHolder == null) {
            siteHolder = new SiteHolder(getApplicationContext());
        }
        if (siteTagHolder == null) {
            siteTagHolder = new SiteTagHolder(getApplicationContext());
        }
    }

    private void syncCurrSiteMetadata(List<Pair<SiteGroup, List<Site>>> groups) {
        if (currSite == null || groups == null) return;
        for (Pair<SiteGroup, List<Site>> pair : groups) {
            if (pair.second == null) continue;
            for (Site s : pair.second) {
                if (s != null && s.sid == currSite.sid) {
                    currSite.gid = s.gid;
                    currSite.index = s.index;
                    return;
                }
            }
        }
    }

    private void loadSitesAndSelectInitial() {
        composeController.getInitialLoading().setValue(true);
        dbExecutor.execute(() -> {
            if (activityDestroyed) return;
            ensureHoldersOnDbThread();
            final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
            mainHandler.post(() -> {
                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                applyLoadedSites(groups);
            });
        });
    }

    private void applyLoadedSites(List<Pair<SiteGroup, List<Site>>> groups) {
        composeController.getInitialLoading().setValue(false);
        composeController.setSites(groups);

        boolean remLast = (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PRER_VIEW_REMLASTSITE, false);
        int lastSid = (int) SharedPreferencesUtil.getData(this, SettingFragment.KEY_LAST_SITE_ID, -1);

        Site initial = null;
        if (remLast && lastSid >= 0) {
            for (Pair<SiteGroup, List<Site>> g : groups) {
                if (g.second == null) continue;
                for (Site s : g.second) {
                    if (s.sid == lastSid) {
                        initial = s;
                        break;
                    }
                }
                if (initial != null) break;
            }
        }
        if (initial == null) {
            for (Pair<SiteGroup, List<Site>> g : groups) {
                if (g.second != null && !g.second.isEmpty()) {
                    initial = g.second.get(0);
                    break;
                }
            }
        }
        if (initial != null) {
            selectSite(initial);
            if (pendingTagIntent != null) {
                Intent tagIntent = pendingTagIntent;
                pendingTagIntent = null;
                handleTagIntent(tagIntent);
            }
        } else {
            pendingTagIntent = null;
            composeController.getLoading().setValue(false);
            composeController.getCurrentTitle().setValue("H-Viewer");
            composeController.setCollections(new ArrayList<>());
        }
    }

    private void selectSite(Site site) {
        if (site == null) return;
        currSite = site;
        currCategory = null;
        currKeyword = null;
        isSearchMode = false;
        currUrl = site.indexUrl;
        // Restore the category last chosen on this site, if it still exists.
        Object savedCat = null;
        try {
            savedCat = SharedPreferencesUtil.getData(this, "site_last_category_" + site.sid, "");
        } catch (Throwable ignored) {
        }
        if (savedCat instanceof String && !((String) savedCat).isEmpty() && site.categories != null) {
            for (Category cat : site.categories) {
                if (cat != null && savedCat.equals(cat.title) && !TextUtils.isEmpty(cat.url)) {
                    currCategory = cat;
                    currUrl = cat.url;
                    break;
                }
            }
        }

        SharedPreferencesUtil.saveData(this, SettingFragment.KEY_LAST_SITE_ID, site.sid);
        composeController.getCurrentSiteId().setValue(site.sid);
        composeController.getCurrentTitle().setValue(
                (site.title != null ? site.title : "H-Viewer")
                        + (currCategory != null ? " · " + currCategory.title : ""));
        composeController.isGrid().setValue(site.isGrid);
        Object cols = SharedPreferencesUtil.getData(this, "main_grid_columns", site.isGrid ? 2 : 1);
        int c = cols instanceof Integer ? (Integer) cols : (site.isGrid ? 2 : 1);
        composeController.getGridColumns().setValue(Math.max(1, Math.min(3, c)));
        composeController.setCategories(site.categories);
        composeController.getSelectedCategoryKey().setValue(
                currCategory != null ? currCategory.title + "\n" + currCategory.url : null);

        syncWebViewForSite(site);

        resetAndFetch();

        if (site.hasFlag(Site.FLAG_LOGIN_REQUIRED)
                && TextUtils.isEmpty(site.cookie)
                && !TextUtils.isEmpty(site.loginUrl)
                && loginPromptedSiteIds.add(site.sid)) {
            showSnackBar("该站点需要登录才能访问");
            HViewerApplication.temp = site;
            startActivityForResult(new Intent(MainActivity.this, LoginActivity.class), RESULT_LOGIN);
        }
    }

    private void parseUrl(String url) {
        if (TextUtils.isEmpty(url)) {
            onePage = true;
            startPage = 0;
            currPage = 0;
            return;
        }
        String pageStr = RuleParser.parseUrl(url).get("page");
        try {
            if (pageStr == null) {
                onePage = true;
                startPage = 0;
            } else {
                onePage = false;
                String[] parts = pageStr.split(":");
                startPage = Integer.parseInt(parts.length > 1 ? parts[0] : pageStr);
            }
            currPage = startPage;
        } catch (NumberFormatException e) {
            onePage = true;
            startPage = 0;
            currPage = 0;
        }
        Rule active = activeListRule(currSite, isSearchMode);
        if ((active != null && active.nextPage != null)
                || (currSite != null && currSite.hasFlag(Site.FLAG_JS_SCROLL))) {
            onePage = false;
        }
    }

    /**
     * Compose list cards only know collection.cover.  Sites such as yande.re
     * pools have no cover in their index HTML, but do implement the existing
     * preloadGallery flag: lazily parse the visible item's gallery once and
     * use its first picture thumbnail as the cover.
     */
    private void requestCover(final Collection collection) {
        if (activityDestroyed || currSite == null || collection == null || TextUtils.isEmpty(collection.idCode)) return;
        if (!TextUtils.isEmpty(collection.cover)) return;
        final Site site = currSite;
        if (!site.hasFlag(Site.FLAG_PRELOAD_GALLERY) || site.galleryRule == null) return;
        final String key = site.sid + ":" + collection.idCode;
        if (!coverRequests.add(key)) return;
        final int generation = fetchGeneration;
        final String url = site.getGalleryUrl(collection.idCode, 0, collection.pictures);
        final boolean post = site.hasFlag(Site.FLAG_POST_GALLERY) || site.hasFlag(Site.FLAG_POST_ALL);
        HViewerHttpClient.get(url, site.getHeaders(), post, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (activityDestroyed || generation != fetchGeneration) return;
                if (!(result instanceof String)) {
                    mainHandler.post(() -> coverRequests.remove(key));
                    return;
                }
                final String html = (String) result;
                bgExecutor.execute(() -> {
                    if (activityDestroyed || generation != fetchGeneration) return;
                    final Collection parsed = new Collection(0);
                    try {
                        RuleParser.getCollectionDetail(parsed, html, site.galleryRule, url);
                    } catch (Exception e) {
                        Logger.d("MainActivity", "cover preload failed: " + e);
                    }
                    final String loadedCover = parsed.cover;
                    final List<Picture> loadedPictures = parsed.pictures;
                    final List<Tag> loadedTags = parsed.tags;
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        if (generation != fetchGeneration || currSite == null || currSite.sid != site.sid) return;
                        coverRequests.remove(key);
                        if (TextUtils.isEmpty(loadedCover)) return;
                        boolean stillPresent = false;
                        for (Collection c : collectionList) {
                            if (c == collection) {
                                stillPresent = true;
                                break;
                            }
                        }
                        if (!stillPresent) return;
                        if (TextUtils.isEmpty(collection.cover)) collection.cover = loadedCover;
                        if ((collection.pictures == null || collection.pictures.isEmpty()) && loadedPictures != null)
                            collection.pictures = loadedPictures;
                        if ((collection.tags == null || collection.tags.isEmpty()) && loadedTags != null)
                            collection.tags = loadedTags;
                        collection.preloaded = true;
                        composeController.updateCollectionCover(collection);
                    });
                });
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                mainHandler.post(() -> coverRequests.remove(key));
            }
        });
    }

    private void resetAndFetch() {
        if (currSite == null || TextUtils.isEmpty(currUrl)) return;
        fetchGeneration++;
        cancelJsPending();
        nextPageUrl = null;
        jsScrollRetries = 0;
        jsLoadedUrl = null;
        isEndReached = false;
        setLoadingMore(false);
        composeController.getLoadMoreFailed().setValue(false);
        coverRequests.clear();
        collectionList.clear();
        composeController.setCollections(collectionList);
        parseUrl(currUrl);
        composeController.getCurrentPage().setValue(currPage);
        updateHasMore();
        composeController.getLoading().setValue(true);
        fetchCollections(startPage, false);
    }

    private void jumpToPage(int page) {
        if (currSite == null || TextUtils.isEmpty(currUrl)) return;
        if (page < 1) {
            showSnackBar("请输入大于等于 1 的页码");
            return;
        }
        if (onePage) {
            showSnackBar("当前页面不支持翻页");
            return;
        }
        fetchGeneration++;
        cancelJsPending();
        nextPageUrl = null;
        jsScrollRetries = 0;
        jsLoadedUrl = null;
        isEndReached = false;
        setLoadingMore(false);
        composeController.getLoadMoreFailed().setValue(false);
        coverRequests.clear();
        collectionList.clear();
        composeController.setCollections(collectionList);
        currPage = page;
        composeController.getCurrentPage().setValue(currPage);
        updateHasMore();
        composeController.getLoading().setValue(true);
        fetchCollections(page, false);
    }

    private void maybeLaunchCloudflareChallenge(String url, Site site, int page, boolean isLoadMore) {
        if (activityDestroyed || isFinishing() || isDestroyed() || cfChallengeInFlight || TextUtils.isEmpty(url)) {
            showSnackBar("触发站点安全验证（Cloudflare），请重试");
            return;
        }
        String host = null;
        try {
            host = android.net.Uri.parse(url).getHost();
        } catch (Throwable ignored) {}
        long now = System.currentTimeMillis();
        if (host != null && host.equals(lastCfCancelHost) && (now - lastCfCancelAt) < CF_CANCEL_COOLDOWN_MS) {
            showSnackBar("站点需要完成安全验证，请下拉刷新重试");
            return;
        }
        if (!HViewerHttpClient.tryAcquireChallengeLaunch(url)) {
            showSnackBar("安全验证反复未通过，已暂停自动重试，请稍后再下拉刷新");
            return;
        }
        cfChallengeInFlight = true;
        pendingCfPage = page;
        pendingCfIsLoadMore = isLoadMore;
        Intent intent = new Intent(MainActivity.this, CloudflareChallengeActivity.class);
        intent.putExtra(CloudflareChallengeActivity.EXTRA_URL, url);
        intent.putExtra(CloudflareChallengeActivity.EXTRA_TITLE, site != null ? site.title : "");
        startActivityForResult(intent, RESULT_CF_CHALLENGE);
    }

    private void fetchCollections(final int page, final boolean isLoadMore) {
        if (activityDestroyed || currSite == null || TextUtils.isEmpty(currUrl)) {
            if (composeController != null) composeController.getLoading().setValue(false);
            setLoadingMore(false);
            return;
        }
        String encodedKeyword = currKeyword;
        if (!TextUtils.isEmpty(currKeyword)) {
            try {
                encodedKeyword = URLEncoder.encode(currKeyword, "utf-8");
            } catch (UnsupportedEncodingException ignored) {
            }
        }
        final int generation = fetchGeneration;
        final Site site = currSite;
        final boolean searchMode = isSearchMode;
        final Rule activeRule = activeListRule(site, searchMode);
        final String targetUrl;
        if (isLoadMore && activeRule != null && activeRule.nextPage != null) {
            if (TextUtils.isEmpty(nextPageUrl)) {
                isEndReached = true;
                setLoadingMore(false);
                composeController.getLoading().setValue(false);
                updateHasMore();
                return;
            }
            targetUrl = nextPageUrl;
        } else {
            targetUrl = site.getListUrl(currUrl, page, encodedKeyword, collectionList);
        }
        Logger.d("MainActivity", "fetchCollections: " + targetUrl);

        if (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_INDEX)) {
            if (mWebView == null) {
                composeController.getLoading().setValue(false);
                setLoadingMore(false);
                if (isLoadMore)
                    composeController.getLoadMoreFailed().setValue(true);
                return;
            }
            cancelJsPending();
            jsResultDelivered = false;
            jsFetchIsLoadMore = isLoadMore;
            final boolean isScroll = site.hasFlag(Site.FLAG_JS_SCROLL);
            final String customJs = (activeRule != null && !TextUtils.isEmpty(activeRule.js))
                    ? activeRule.js : null;
            jsTimeoutRunnable = () -> {
                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                if (generation != fetchGeneration || jsResultDelivered) return;
                AppLog.append("webview", "main list JS timeout 30s page=" + page
                        + " loadMore=" + isLoadMore + " scroll=" + isScroll
                        + " url=" + AppLog.safeUrl(targetUrl));
                jsResultDelivered = true;
                if (mWebView != null) mWebView.stopLoading();
                composeController.getLoading().setValue(false);
                setLoadingMore(false);
                if (isLoadMore) {
                    composeController.getLoadMoreFailed().setValue(true);
                }
            };
            mainHandler.postDelayed(jsTimeoutRunnable, 30000);

            if (isLoadMore && isScroll && targetUrl != null && targetUrl.equals(jsLoadedUrl)) {
                jsScrollRetries = 0;
                mWebView.evaluateJavascript(
                        "window.scrollTo(0, document.body.scrollHeight);"
                                + "document.documentElement.scrollTop = document.documentElement.scrollHeight;",
                        null);
                if (customJs != null) {
                    mWebView.evaluateJavascript(customJs, null);
                }
                final String quotedUrl = JSONObject.quote(targetUrl);
                jsRetryRunnable = () -> {
                    if (activityDestroyed || isFinishing() || isDestroyed()) return;
                    if (generation != fetchGeneration || jsResultDelivered || mWebView == null) return;
                    mWebView.loadUrl("javascript:window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                            + quotedUrl + ", " + page + ", " + generation + ");");
                };
                mainHandler.postDelayed(jsRetryRunnable, 2000);
                return;
            }

            mWebView.setWebViewClient(new WebViewClient() {
                private boolean pageFinishedDispatched = false;

                @Override
                public void onPageFinished(WebView view, String loadedUrl) {
                    if (activityDestroyed || generation != fetchGeneration || jsResultDelivered || pageFinishedDispatched) {
                        return;
                    }
                    pageFinishedDispatched = true;
                    jsLoadedUrl = loadedUrl;
                    jsScrollRetries = 0;
                    if (customJs != null) {
                        view.evaluateJavascript(customJs, null);
                    }
                    if (isScroll) {
                        view.evaluateJavascript(
                                "window.scrollTo(0, document.body.scrollHeight);"
                                        + "document.documentElement.scrollTop = document.documentElement.scrollHeight;",
                                null);
                    }
                    final String quotedUrl = JSONObject.quote(loadedUrl != null ? loadedUrl : "");
                    long waitMs = isScroll ? 1800L : (customJs != null ? 1000L : 500L);
                    jsRetryRunnable = () -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        if (generation != fetchGeneration || jsResultDelivered || mWebView == null) return;
                        mWebView.loadUrl("javascript:window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                                + quotedUrl + ", " + page + ", " + generation + ");");
                    };
                    mainHandler.postDelayed(jsRetryRunnable, waitMs);
                }

                @Override
                public void onReceivedError(WebView view, int errorCode, String description, String failingUrl) {
                    AppLog.append("webview", "main list onReceivedError code=" + errorCode
                            + " desc=" + description + " url=" + AppLog.safeUrl(failingUrl));
                    if (activityDestroyed || generation != fetchGeneration || jsResultDelivered) return;
                    jsResultDelivered = true;
                    cancelJsPending();
                    composeController.getLoading().setValue(false);
                    setLoadingMore(false);
                    if (isLoadMore) {
                        composeController.getLoadMoreFailed().setValue(true);
                    }
                }

                @Override
                public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                    if (request != null && !request.isForMainFrame()) return;
                    AppLog.append("webview", "main list onReceivedError code="
                            + (error != null ? error.getErrorCode() : -1)
                            + " desc=" + (error != null ? error.getDescription() : null)
                            + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                    ? request.getUrl().toString() : targetUrl));
                    if (activityDestroyed || generation != fetchGeneration || jsResultDelivered) return;
                    jsResultDelivered = true;
                    cancelJsPending();
                    composeController.getLoading().setValue(false);
                    setLoadingMore(false);
                    if (isLoadMore) {
                        composeController.getLoadMoreFailed().setValue(true);
                    }
                }

                @Override
                public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                WebResourceResponse errorResponse) {
                    int status = errorResponse != null ? errorResponse.getStatusCode() : -1;
                    boolean mainFrame = request == null || request.isForMainFrame();
                    // Subresource 404s are noise; 403/429/5xx hint at blocking/CF.
                    if (!mainFrame && status != 403 && status != 429 && status < 500) return;
                    AppLog.append("webview", "main list onReceivedHttpError status=" + status
                            + " mainFrame=" + mainFrame
                            + " url=" + AppLog.safeUrl(request != null && request.getUrl() != null
                                    ? request.getUrl().toString() : targetUrl));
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
                        AppLog.append("webview", "main list console "
                                + consoleMessage.messageLevel() + " " + msg
                                + " src=" + AppLog.safeUrl(consoleMessage.sourceId())
                                + ":" + consoleMessage.lineNumber());
                    }
                    return super.onConsoleMessage(consoleMessage);
                }
            });
            java.util.Map<String, String> extraHeaders = buildWebViewHeaders(site, targetUrl);
            if (!extraHeaders.isEmpty()) {
                mWebView.loadUrl(targetUrl, extraHeaders);
            } else {
                mWebView.loadUrl(targetUrl);
            }
        } else {
            boolean post = site.hasFlag(Site.FLAG_POST_INDEX) || site.hasFlag(Site.FLAG_POST_ALL);
            HViewerHttpClient.get(targetUrl, site.getHeaders(), post,
                    new HViewerHttpClient.OnResponseListener() {
                        @Override
                        public void onSuccess(String contentType, Object result) {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration) return;
                            if (result instanceof String) {
                                HViewerHttpClient.clearChallengeLaunches(targetUrl);
                                processResultOnUi((String) result, targetUrl, page, generation, site, searchMode, isLoadMore);
                            } else {
                                onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                            }
                        }

                        @Override
                        public void onFailure(HViewerHttpClient.HttpError error) {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            if (generation != fetchGeneration) return;
                            mainHandler.post(() -> {
                                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                                if (generation != fetchGeneration) return;
                                composeController.getLoading().setValue(false);
                                setLoadingMore(false);
                                if (isLoadMore)
                                    composeController.getLoadMoreFailed().setValue(true);
                                if (error != null && error.getErrorCode() == HViewerHttpClient.HttpError.ERROR_CLOUDFLARE) {
                                    maybeLaunchCloudflareChallenge(
                                            !TextUtils.isEmpty(error.challengeUrl) ? error.challengeUrl : targetUrl,
                                            site, page, isLoadMore);
                                } else if (error != null) {
                                    showSnackBar(error.getErrorString());
                                }
                            });
                        }
                    });
        }
    }

    @JavascriptInterface
    public void onResultGot(final String html, final String url, final int page) {
        onResultGotForGen(html, url, page, fetchGeneration);
    }

    @JavascriptInterface
    public void onResultGotForGen(final String html, final String url, final int page, final int generation) {
        mainHandler.post(() -> {
            if (activityDestroyed || isFinishing() || isDestroyed()) return;
            if (generation != fetchGeneration || currSite == null) return;
            jsResultDelivered = true;
            cancelJsPending();
            processResultOnUi(html, url, page, generation, currSite, isSearchMode, jsFetchIsLoadMore);
        });
    }

    private void processResultOnUi(
            final String html,
            final String url,
            final int page,
            final int generation,
            final Site site,
            final boolean searchMode,
            final boolean isLoadMore) {
        if (activityDestroyed || isFinishing() || isDestroyed()) return;
        if (generation != fetchGeneration || site == null) return;
        final List<Collection> existingSnapshot = isLoadMore
                ? new ArrayList<>(collectionList)
                : new ArrayList<>();
        bgExecutor.execute(() -> {
            if (activityDestroyed || generation != fetchGeneration) return;
            Rule rule = activeListRule(site, searchMode);
            final List<Collection> parsed = RuleParser.getCollections(new ArrayList<>(), html, rule, url);
            if (site.hasFlag(Site.FLAG_EXTRA_INDEX_INFO) && site.extraRule != null
                    && parsed != null && !parsed.isEmpty()) {
                List<Collection> extraCollections = RuleParser.getCollections(
                        new ArrayList<>(), html, site.extraRule, url);
                for (int i = 0; i < extraCollections.size() && i < parsed.size(); i++) {
                    parsed.get(i).fillEmpty(extraCollections.get(i));
                }
            }
            final String extractedNextPage = (rule != null && rule.nextPage != null)
                    ? RuleParser.getNextPageUrl(html, rule, url) : null;
            final List<Category> dynamicCategories = (!searchMode && !isLoadMore
                    && site.categoryRule != null && site.categoryRule.item != null)
                    ? RuleParser.getCategories(html, site.categoryRule, url) : null;
            // Random-order list: server reshuffles only the main block, other
            // page blocks stay fixed. Shuffle client-side so refresh visibly changes.
            if (parsed != null && (site.hasFlag(Site.FLAG_SHUFFLE_INDEX) || Site.isRandomOrderUrl(url))) {
                java.util.Collections.shuffle(parsed);
            }
            final List<Collection> deduped = new ArrayList<>();
            if (parsed != null) {
                java.util.Set<String> seenKeys = new java.util.HashSet<>(
                        existingSnapshot.size() + parsed.size());
                for (Collection existing : existingSnapshot) {
                    if (existing != null) {
                        String k = !TextUtils.isEmpty(existing.idCode)
                                ? "id:" + existing.idCode : "t:" + existing.title;
                        seenKeys.add(k);
                    }
                }
                for (Collection c : parsed) {
                    if (c == null) continue;
                    String k = !TextUtils.isEmpty(c.idCode)
                            ? "id:" + c.idCode : "t:" + c.title;
                    if (seenKeys.add(k)) {
                        deduped.add(c);
                    }
                }
            }
            mainHandler.post(() -> {
                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                if (generation != fetchGeneration || currSite == null || currSite.sid != site.sid) return;
                if (dynamicCategories != null && !dynamicCategories.isEmpty()) {
                    site.categories = dynamicCategories;
                    composeController.setCategories(dynamicCategories);
                }
                if (rule != null && rule.nextPage != null) {
                    nextPageUrl = (!TextUtils.isEmpty(extractedNextPage) && !extractedNextPage.equals(url))
                            ? extractedNextPage : null;
                }
                if (!isLoadMore) {
                    collectionList.clear();
                }
                boolean addedAny = false;
                if (parsed != null && !parsed.isEmpty()) {
                    int startSize = collectionList.size();
                    for (Collection c : deduped) {
                        c.cid = collectionList.size() + 1;
                        collectionList.add(c);
                    }
                    addedAny = collectionList.size() > startSize;
                }

                // For FLAG_JS_SCROLL infinite-scroll sites, retry scrolling up to 2 times if AJAX hasn't rendered yet.
                if (!addedAny && site.hasFlag(Site.FLAG_JS_SCROLL)
                        && (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_INDEX))
                        && mWebView != null && jsScrollRetries < 2) {
                    jsScrollRetries++;
                    jsResultDelivered = false;
                    mWebView.evaluateJavascript(
                            "window.scrollTo(0, document.body.scrollHeight);"
                                    + "document.documentElement.scrollTop = document.documentElement.scrollHeight;",
                            null);
                    final String quotedUrl = JSONObject.quote(url != null ? url : "");
                    jsRetryRunnable = () -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        if (generation != fetchGeneration || jsResultDelivered || mWebView == null) return;
                        mWebView.loadUrl("javascript:window.HtmlParser.onResultGotForGen(document.documentElement.outerHTML, "
                                + quotedUrl + ", " + page + ", " + generation + ");");
                    };
                    mainHandler.postDelayed(jsRetryRunnable, 2000);
                    return;
                }

                composeController.getLoading().setValue(false);
                setLoadingMore(false);
                composeController.getLoadMoreFailed().setValue(false);
                if (parsed == null || parsed.isEmpty() || (!addedAny && isLoadMore)) {
                    isEndReached = true;
                } else {
                    currPage = page;
                    composeController.getCurrentPage().setValue(currPage);
                    if (rule != null && rule.nextPage != null && TextUtils.isEmpty(nextPageUrl)) {
                        isEndReached = true;
                    }
                }
                updateHasMore();
                composeController.setCollections(collectionList);
                MobclickAgent.onEvent(HViewerApplication.mContext, "LoadCollections");
            });
        });
    }


    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == RESULT_CF_CHALLENGE) {
            cfChallengeInFlight = false;
            if (resultCode == RESULT_OK) {
                String freshCookies = data != null
                        ? data.getStringExtra(CloudflareChallengeActivity.RESULT_COOKIES) : null;
                if (currSite != null && !TextUtils.isEmpty(freshCookies)) {
                    currSite.cookie = HViewerHttpClient.mergeCookies(currSite.cookie, freshCookies);
                    final Site updated = currSite;
                    dbExecutor.execute(() -> {
                        if (activityDestroyed) return;
                        ensureHoldersOnDbThread();
                        siteHolder.updateSite(updated);
                    });
                }
                if (currSite != null) {
                    if (pendingCfIsLoadMore) {
                        setLoadingMore(true);
                    } else {
                        composeController.getLoading().setValue(true);
                    }
                    fetchCollections(pendingCfPage, pendingCfIsLoadMore);
                }
            } else {
                String cancelledUrl = data != null
                        ? data.getStringExtra(CloudflareChallengeActivity.EXTRA_URL) : currUrl;
                try {
                    if (!TextUtils.isEmpty(cancelledUrl)) {
                        lastCfCancelHost = android.net.Uri.parse(cancelledUrl).getHost();
                    }
                } catch (Throwable ignored) {}
                lastCfCancelAt = System.currentTimeMillis();
            }
            return;
        }
        if (resultCode == RESULT_OK) {
            if (requestCode == RESULT_ADD_SITE || requestCode == RESULT_SITE_MARKET || requestCode == RESULT_MODIFY_SITE) {
                final Site pendingSite = (HViewerApplication.temp instanceof Site) ? (Site) HViewerApplication.temp : null;
                if (pendingSite != null) HViewerApplication.temp = null;
                dbExecutor.execute(() -> {
                    if (activityDestroyed) return;
                    ensureHoldersOnDbThread();
                    final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                    mainHandler.post(() -> {
                        if (activityDestroyed || isFinishing() || isDestroyed()) return;
                        composeController.setSites(groups);
                        if (pendingSite != null) {
                            selectSite(pendingSite);
                        }
                    });
                });
            } else if (requestCode == RESULT_SETTING) {
                loadSitesAndSelectInitial();
            } else if (requestCode == RESULT_LOGIN) {
                if (HViewerApplication.temp instanceof Site) {
                    final Site updated = (Site) HViewerApplication.temp;
                    HViewerApplication.temp = null;
                    dbExecutor.execute(() -> {
                        if (activityDestroyed) return;
                        ensureHoldersOnDbThread();
                        siteHolder.updateSite(updated);
                        final List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
                        mainHandler.post(() -> {
                            if (activityDestroyed || isFinishing() || isDestroyed()) return;
                            composeController.setSites(groups);
                        });
                    });
                    if (currSite != null && currSite.sid == updated.sid) {
                        currSite = updated;
                        resetAndFetch();
                    }
                }
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (ml.puredark.hviewer.BuildConfig.HAS_PROXY) WarpManager.markBootOk(this);
    }

    @Override
    public void onPause() {
        if (ml.puredark.hviewer.BuildConfig.HAS_PROXY) WarpManager.markBootOkNow(this);
        super.onPause();
    }

    @Override
    public void onDestroy() {
        final boolean finishing = isFinishing();
        final boolean changingConfig = isChangingConfigurations();
        activityDestroyed = true;
        fetchGeneration++;
        mainHandler.removeCallbacksAndMessages(null);
        destroyWebView();
        bgExecutor.shutdownNow();
        dbExecutor.execute(() -> {
            if (downloadManager != null) {
                try {
                    if (!changingConfig) {
                        if (finishing) {
                            downloadManager.setAllPaused();
                        }
                        downloadManager.saveDownloadingTasks();
                    }
                    downloadManager.unbindService(getApplicationContext());
                } catch (Throwable ignored) {
                }
                downloadManager = null;
            }
            if (siteHolder != null) siteHolder.onDestroy();
            if (siteTagHolder != null) siteTagHolder.onDestroy();
        });
        dbExecutor.shutdown();
        super.onDestroy();
    }
}
