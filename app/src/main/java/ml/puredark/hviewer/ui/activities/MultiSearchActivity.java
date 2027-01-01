package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.core.util.Pair;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Rule;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.MultiSearchComposeHost;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.helpers.AppLog;
import okhttp3.Call;

/**
 * 多源搜索（纯原生 Jetpack Compose）。
 */
public class MultiSearchActivity extends BaseActivity {

    public static final String EXTRA_KEYWORD = "keyword";
    public static final String EXTRA_SID = "sid";
    /** FAB entry: default-select only the current site. */
    public static final String EXTRA_SINGLE = "single";
    /** Overflow-menu entry: default-select every searchable site in the current site's group. */
    public static final String EXTRA_GROUP = "group";
    private static final String PREF_SELECTED = "pica_search_selected_sids";
    private static final String PREF_SORT = "pica_search_sort";
    private static final String[][] SORTS = {
            {"最新", "date", "desc"}, {"热门", "comment_count", "desc"},
            {"随机", "rand", "desc"}, {"最早", "date", "asc"}};
    private static final long SITE_TIMEOUT_MS = 20000;
    private static final int MAX_RESULTS_PER_SITE = 50;

    private static final int STATE_PENDING = 0;
    private static final int STATE_DONE = 1;
    private static final int STATE_FAILED = 2;
    private static final int STATE_TIMEOUT = 3;

    private MultiSearchComposeHost.Controller composeController;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService parseExecutor = Executors.newFixedThreadPool(4);

    private final List<Site> allSites = new ArrayList<>();
    private final Map<Integer, String> groupTitleBySid = new HashMap<>();
    private final Set<Integer> selectedSids = new HashSet<>();
    private boolean singleMode = false;
    private int selectedSort = 0;
    private boolean sitesLoaded = false;
    private String pendingKeyword = null;
    private boolean showingResult = false;
    private int generation = 0;
    private String currKeyword = "";
    private int skippedJsSites = 0;
    private final List<SiteState> states = new ArrayList<>();

    private static class SiteState {
        Site site;
        int status = STATE_PENDING;
        List<LocalCollection> results = new ArrayList<>();
        Call call;
        Runnable timeoutRunnable;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        composeController = new MultiSearchComposeHost.Controller(this);
        composeController.attach(new MultiSearchComposeHost.Callbacks() {
            @Override
            public void onBack() {
                onBackPressed();
            }

            @Override
            public void onSearch(String keyword) {
                startSearch(keyword);
            }

            @Override
            public void onToggleSite(int sid) {
                if (selectedSids.contains(sid)) selectedSids.remove(sid);
                else selectedSids.add(sid);
                // Single-site entry must not overwrite the saved multi-source selection.
                if (!singleMode) saveSelection();
                composeController.setSelectedSids(selectedSids);
                syncSortUi();
            }

            @Override
            public void onSelectSort(int index) {
                selectedSort = index;
                SharedPreferencesUtil.saveData(MultiSearchActivity.this, PREF_SORT, index);
                syncSortUi();
            }

            @Override
            public void onClearHistory() {
                if (HViewerApplication.searchHistoryHolder != null) {
                    HViewerApplication.searchHistoryHolder.clear();
                }
                syncHistoryUi();
            }

            @Override
            public void onResultClick(Collection collection) {
                if (collection instanceof LocalCollection) {
                    HViewerApplication.temp = ((LocalCollection) collection).site;
                    HViewerApplication.temp2 = collection;
                    startActivity(new Intent(MultiSearchActivity.this, CollectionActivity.class));
                }
            }
        });

        String keyword = getIntent().getStringExtra(EXTRA_KEYWORD);
        if (!TextUtils.isEmpty(keyword)) {
            pendingKeyword = keyword;
            composeController.getKeyword().setValue(keyword);
            showingResult = true;
            composeController.getShowingResult().setValue(true);
            composeController.getSearching().setValue(true);
        }

        initFilterPanel();
    }

    @Override
    public void onBackPressed() {
        if (showingResult) {
            showingResult = false;
            pendingKeyword = null;
            generation++;
            cancelPending();
            composeController.getSearching().setValue(false);
            composeController.getShowingResult().setValue(false);
            syncHistoryUi();
            return;
        }
        super.onBackPressed();
    }

    private void initFilterPanel() {
        final String saved = (String) SharedPreferencesUtil.getData(this, PREF_SELECTED, "");
        final int extraSid = getIntent().getIntExtra(EXTRA_SID, -1);
        singleMode = getIntent().getBooleanExtra(EXTRA_SINGLE, false);
        final boolean groupMode = getIntent().getBooleanExtra(EXTRA_GROUP, false);
        int sort = 0;
        Object sortObj = SharedPreferencesUtil.getData(this, PREF_SORT, 0);
        if (sortObj instanceof Integer) {
            sort = (Integer) sortObj;
        }
        if (sort < 0 || sort >= SORTS.length) sort = 0;
        final int initialSort = sort;
        syncHistoryUi();

        parseExecutor.execute(() -> {
            final int[] skipped = new int[1];
            final List<Site> loaded = loadSearchableSites(skipped);
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                allSites.clear();
                allSites.addAll(loaded);
                skippedJsSites = skipped[0];

                java.util.Set<Integer> validSids = new java.util.HashSet<>();
                Site current = null;
                for (Site site : allSites) {
                    validSids.add(site.sid);
                    if (site.sid == extraSid) {
                        current = site;
                    }
                }

                selectedSids.clear();
                if (singleMode) {
                    if (current != null) {
                        // FAB: single-source search on the current site.
                        selectedSids.add(current.sid);
                    } else if (extraSid >= 0) {
                        showSnackBar("当前站点不支持快速搜索（或需要JS渲染），已切换为已选站点");
                    }
                } else if (groupMode && current != null) {
                    // Overflow menu: multi-source over the current site's whole group.
                    String groupTitle = groupTitleBySid.get(current.sid);
                    if (groupTitle != null && !groupTitle.trim().isEmpty()
                            && !"未分类".equals(groupTitle.trim())) {
                        for (Site site : allSites) {
                            if (site.gid == current.gid
                                    && groupTitle.equals(groupTitleBySid.get(site.sid))) {
                                selectedSids.add(site.sid);
                            }
                        }
                    }
                    if (selectedSids.isEmpty()) selectedSids.add(current.sid);
                }
                if (selectedSids.isEmpty() && saved != null && !saved.isEmpty()) {
                    for (String part : saved.split(",")) {
                        try {
                            int sid = Integer.parseInt(part.trim());
                            if (validSids.contains(sid)) {
                                selectedSids.add(sid);
                            }
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                if (selectedSids.isEmpty() && current != null) {
                    selectedSids.add(current.sid);
                }
                if (selectedSids.isEmpty()) {
                    for (Site site : allSites) selectedSids.add(site.sid);
                }
                selectedSort = initialSort;
                sitesLoaded = true;

                composeController.setSites(allSites, selectedSids);
                syncSortUi();

                String kw = pendingKeyword;
                pendingKeyword = null;
                if (!TextUtils.isEmpty(kw) && showingResult) {
                    startSearch(kw);
                }
            });
        });
    }

    private void saveSelection() {
        StringBuilder sb = new StringBuilder();
        for (Integer sid : selectedSids) {
            if (sb.length() > 0) sb.append(",");
            sb.append(sid);
        }
        SharedPreferencesUtil.saveData(this, PREF_SELECTED, sb.toString());
    }

    private boolean supportsSort(Site site) {
        return site.searchUrl != null && (site.searchUrl.contains("orderby")
                || site.searchUrl.contains("?s=") || site.searchUrl.contains("&s="));
    }

    private void syncSortUi() {
        boolean any = false;
        for (Site site : allSites) {
            if (selectedSids.contains(site.sid) && supportsSort(site)) {
                any = true;
                break;
            }
        }
        List<String> labels = new ArrayList<>();
        for (String[] s : SORTS) labels.add(s[0]);
        composeController.setSortOptions(labels, selectedSort, any);
    }

    private void syncHistoryUi() {
        List<String> histories = HViewerApplication.searchHistoryHolder != null
                ? HViewerApplication.searchHistoryHolder.getSearchHistory() : null;
        List<String> trimmed = new ArrayList<>();
        if (histories != null) {
            for (String kw : histories) {
                if (!TextUtils.isEmpty(kw) && trimmed.size() < 20) trimmed.add(kw);
            }
        }
        composeController.setHistories(trimmed);
    }

    private String applySort(Site site, String url) {
        if (url == null) return null;
        if (!supportsSort(site) || selectedSort == 0 && !url.contains("orderby"))
            return url;
        String orderby = SORTS[selectedSort][1];
        String order = SORTS[selectedSort][2];
        if (url.contains("orderby="))
            url = url.replaceAll("orderby=[^&]*", "orderby=" + orderby);
        else
            url += (url.contains("?") ? "&" : "?") + "orderby=" + orderby;
        if (url.contains("order="))
            url = url.replaceAll("(?<![a-z])order=[^&]*", "order=" + order);
        else
            url += "&order=" + order;
        if ("rand".equals(orderby))
            url += "&_r=" + System.currentTimeMillis();
        return url;
    }

    private List<Site> loadSearchableSites(int[] skippedOut) {
        List<Site> sites = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int skipped = 0;
        SiteHolder holder = null;
        try {
            holder = new SiteHolder(getApplicationContext());
            for (Pair<SiteGroup, List<Site>> group : holder.getSites()) {
                if (group == null || group.second == null) continue;
                for (Site site : group.second) {
                    if (site == null || TextUtils.isEmpty(site.searchUrl)) continue;
                    if (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_INDEX)) {
                        skipped++;
                        continue;
                    }
                    if (!seen.add(site.title + "|" + site.searchUrl)) continue;
                    if (site.flag != null)
                        site.flag = site.flag.replace(Site.FLAG_PRELOAD_GALLERY, "");
                    if (group.first != null) {
                        groupTitleBySid.put(site.sid, group.first.title);
                    }
                    sites.add(site);
                }
            }
        } finally {
            if (holder != null) holder.onDestroy();
        }
        if (skippedOut != null && skippedOut.length > 0) skippedOut[0] = skipped;
        return sites;
    }

    private int parseStartPage(String url) {
        String pageStr = RuleParser.parseUrl(url).get("page");
        if (pageStr == null) return 0;
        try {
            return Integer.parseInt(pageStr.split(":")[0]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void cancelPending() {
        for (SiteState state : states) {
            if (state.timeoutRunnable != null)
                mainHandler.removeCallbacks(state.timeoutRunnable);
            if (state.call != null)
                state.call.cancel();
        }
    }

    private void startSearch(String rawKeyword) {
        final String keyword = (rawKeyword == null) ? "" : rawKeyword.trim();
        if (keyword.isEmpty()) {
            Toast.makeText(this, "输入关键词", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!sitesLoaded) {
            pendingKeyword = keyword;
            composeController.getKeyword().setValue(keyword);
            showingResult = true;
            composeController.getShowingResult().setValue(true);
            composeController.getSearching().setValue(true);
            return;
        }
        currKeyword = keyword;
        composeController.getKeyword().setValue(keyword);
        final int gen = ++generation;
        cancelPending();
        states.clear();
        composeController.setResults(new ArrayList<>());
        composeController.getEmptyText().setValue("");

        List<Site> sites = new ArrayList<>();
        for (Site site : allSites) {
            if (selectedSids.contains(site.sid)) sites.add(site);
        }
        showingResult = true;
        composeController.getShowingResult().setValue(true);
        if (sites.isEmpty()) {
            composeController.getSearching().setValue(false);
            composeController.getStatusText().setValue("没有选中站点");
            composeController.getEmptyText().setValue("回上一页在「搜索目标」里选至少一个站点");
            return;
        }
        if (HViewerApplication.searchHistoryHolder != null) {
            HViewerApplication.searchHistoryHolder.addSearchHistory(keyword);
        }

        String encoded = keyword;
        try {
            encoded = URLEncoder.encode(keyword, "utf-8");
        } catch (UnsupportedEncodingException e) {
            AppLog.error("MultiSearchActivity", "startSearch", e);
        }

        for (Site site : sites) {
            SiteState state = new SiteState();
            state.site = site;
            states.add(state);
        }
        updateStatus();

        for (final SiteState state : states) {
            final Site site = state.site;
            int startPage = parseStartPage(site.searchUrl);
            String rawListUrl = site.getListUrl(site.searchUrl, startPage, encoded, null);
            final String url = applySort(site, rawListUrl);
            if (TextUtils.isEmpty(url)) {
                markFinished(gen, state, STATE_FAILED, null);
                continue;
            }
            Logger.d("MultiSearch", site.title + " -> " + url);
            boolean post = site.hasFlag(Site.FLAG_POST_INDEX) || site.hasFlag(Site.FLAG_POST_ALL);
            if (post && !url.contains("?") && Site.getJsonParams(site.searchUrl, startPage, encoded, null) == null) {
                post = false;
            }
            Call call = HViewerHttpClient.getCall(url, site.getHeaders(), post,
                    new HViewerHttpClient.OnResponseListener() {
                        @Override
                        public void onSuccess(String contentType, Object result) {
                            if (isFinishing() || isDestroyed() || gen != generation || state.status != STATE_PENDING)
                                return;
                            if (!(result instanceof String)) {
                                markFinished(gen, state, STATE_FAILED, null);
                                return;
                            }
                            final String html = (String) result;
                            if (parseExecutor.isShutdown()) return;
                            parseExecutor.execute(() -> {
                                if (gen != generation || isFinishing() || isDestroyed()) return;
                                List<LocalCollection> parsed = new ArrayList<>();
                                try {
                                    Rule rule = (site.searchRule != null && site.searchRule.item != null)
                                            ? site.searchRule : site.indexRule;
                                    if (rule != null && rule.item != null
                                            && (!TextUtils.isEmpty(rule.item.selector) || !TextUtils.isEmpty(rule.item.path))) {
                                        List<Collection> collections =
                                                RuleParser.getCollections(new ArrayList<>(), html, rule, url);
                                        if (collections != null) {
                                            Set<String> seenIds = new HashSet<>();
                                            for (Collection c : collections) {
                                                if (c == null || TextUtils.isEmpty(c.idCode) || !seenIds.add(c.idCode))
                                                    continue;
                                                c.category = site.title
                                                        + (TextUtils.isEmpty(c.category) ? "" : " · " + c.category);
                                                c.cid = site.sid * 1000 + parsed.size() + 1;
                                                parsed.add(new LocalCollection(c, site));
                                                if (parsed.size() >= MAX_RESULTS_PER_SITE) break;
                                            }
                                        }
                                    }
                                } catch (Exception e) {
                                    AppLog.error("MultiSearchActivity", "onSuccess", e);
                                }
                                mainHandler.post(() -> markFinished(gen, state, STATE_DONE, parsed));
                            });
                        }

                        @Override
                        public void onFailure(HViewerHttpClient.HttpError error) {
                            markFinished(gen, state, STATE_FAILED, null);
                        }
                    });
            state.call = call;
            if (state.status == STATE_PENDING) {
                state.timeoutRunnable = () -> {
                    if (gen != generation || state.status != STATE_PENDING) return;
                    if (state.call != null) state.call.cancel();
                    markFinished(gen, state, STATE_TIMEOUT, null);
                };
                mainHandler.postDelayed(state.timeoutRunnable, SITE_TIMEOUT_MS);
            }
        }
    }

    private void markFinished(int gen, SiteState state, int status, List<LocalCollection> results) {
        if (isFinishing() || isDestroyed() || gen != generation || state.status != STATE_PENDING) return;
        state.status = status;
        if (state.timeoutRunnable != null)
            mainHandler.removeCallbacks(state.timeoutRunnable);
        if (results != null && !results.isEmpty()) {
            state.results = results;
            rebuildList();
        }
        updateStatus();
    }

    private void rebuildList() {
        List<Collection> flat = new ArrayList<>();
        for (SiteState state : states) flat.addAll(state.results);
        composeController.setResults(flat);
    }

    private void updateStatus() {
        int finished = 0;
        int total = 0;
        List<String> failed = new ArrayList<>();
        for (SiteState state : states) {
            if (state.status != STATE_PENDING) finished++;
            total += state.results.size();
            if (state.status == STATE_FAILED) failed.add(state.site.title);
            else if (state.status == STATE_TIMEOUT) failed.add(state.site.title + "(超时)");
        }
        boolean searching = finished < states.size();
        composeController.getSearching().setValue(searching);
        StringBuilder sb = new StringBuilder();
        if (searching) {
            sb.append("搜索中 ").append(finished).append("/").append(states.size())
                    .append(" 站 · 已找到 ").append(total).append(" 条");
        } else {
            sb.append("完成：").append(states.size()).append(" 站共 ").append(total).append(" 条");
            if (!failed.isEmpty())
                sb.append(" · 失败：").append(TextUtils.join("、", failed));
            if (skippedJsSites > 0)
                sb.append(" · 跳过需JS的站点 ").append(skippedJsSites).append(" 个");
        }
        composeController.getStatusText().setValue(sb.toString());
        if (!searching && total == 0) {
            composeController.getEmptyText().setValue("全部站点都没搜到「" + currKeyword + "」");
        } else {
            composeController.getEmptyText().setValue("");
        }
    }

    @Override
    public void onDestroy() {
        generation++;
        cancelPending();
        mainHandler.removeCallbacksAndMessages(null);
        parseExecutor.shutdownNow();
        super.onDestroy();
    }
}
