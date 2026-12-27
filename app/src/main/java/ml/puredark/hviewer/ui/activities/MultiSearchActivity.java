package ml.puredark.hviewer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.support.v4.util.Pair;
import android.support.v7.widget.RecyclerView;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import butterknife.BindView;
import butterknife.ButterKnife;
import butterknife.OnClick;
import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Rule;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.adapters.CollectionAdapter;
import ml.puredark.hviewer.ui.dataproviders.ListDataProvider;
import okhttp3.Call;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import ml.puredark.hviewer.ui.customs.FlowLayout;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * 多源搜索：并发搜全部已添加且支持搜索的站点，结果按站点顺序分组、
 * 每条标站点名，点条目进对应站点的图册。单站失败/超时不挡其他站，
 * 新搜索取消旧请求。
 */
public class MultiSearchActivity extends BaseActivity {

    public static final String EXTRA_KEYWORD = "keyword";
    public static final String EXTRA_SID = "sid";
    private static final String PREF_SELECTED = "pica_search_selected_sids";
    private static final String PREF_SORT = "pica_search_sort";
    // 排序：label, orderby, order（WordPress 系站点搜索参数）
    private static final String[][] SORTS = {
            {"最新", "date", "desc"}, {"热门", "comment_count", "desc"},
            {"随机", "rand", "desc"}, {"最早", "date", "asc"}};
    private static final long SITE_TIMEOUT_MS = 20000;
    private static final int MAX_RESULTS_PER_SITE = 50;

    private static final int STATE_PENDING = 0;
    private static final int STATE_DONE = 1;
    private static final int STATE_FAILED = 2;
    private static final int STATE_TIMEOUT = 3;

    @BindView(R.id.coordinator_layout)
    FrameLayout coordinatorLayout;
    @BindView(R.id.btn_return)
    ImageView btnReturn;
    @BindView(R.id.panel_filter)
    ScrollView panelFilter;
    @BindView(R.id.panel_result)
    LinearLayout panelResult;
    @BindView(R.id.flow_sites)
    FlowLayout flowSites;
    @BindView(R.id.flow_sort)
    FlowLayout flowSort;
    @BindView(R.id.layout_sort)
    LinearLayout layoutSort;
    @BindView(R.id.flow_history)
    FlowLayout flowHistory;
    @BindView(R.id.layout_hot)
    LinearLayout layoutHot;
    @BindView(R.id.flow_hot)
    FlowLayout flowHot;
    @BindView(R.id.et_keyword)
    EditText etKeyword;
    @BindView(R.id.tv_status)
    TextView tvStatus;
    @BindView(R.id.progress)
    ProgressBar progress;
    @BindView(R.id.rv_collection)
    RecyclerView rvCollection;
    @BindView(R.id.tv_empty)
    TextView tvEmpty;

    private CollectionAdapter adapter;
    private SiteHolder siteHolder;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final List<Site> allSites = new ArrayList<>();
    private final Set<Integer> selectedSids = new HashSet<>();
    private int selectedSort = 0;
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
        setContentView(R.layout.activity_multi_search);
        ButterKnife.bind(this);
        setContainer(coordinatorLayout);
        siteHolder = new SiteHolder(this);
        initFilterPanel();

        ListDataProvider<Collection> dataProvider = new ListDataProvider<>(new ArrayList<Collection>());
        adapter = new CollectionAdapter(this, dataProvider, null);
        rvCollection.setAdapter(adapter);
        adapter.setOnItemClickListener(new CollectionAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(View v, int position) {
                Collection collection = (Collection) adapter.getDataProvider().getItem(position);
                if (collection instanceof LocalCollection) {
                    HViewerApplication.temp = ((LocalCollection) collection).site;
                    HViewerApplication.temp2 = collection;
                    startActivity(new Intent(MultiSearchActivity.this, CollectionActivity.class));
                }
            }

            @Override
            public boolean onItemLongClick(View v, int position) {
                return false;
            }
        });

        etKeyword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                startSearch(etKeyword.getText().toString());
                return true;
            }
            return false;
        });

        String keyword = getIntent().getStringExtra(EXTRA_KEYWORD);
        if (!TextUtils.isEmpty(keyword)) {
            etKeyword.setText(keyword);
            etKeyword.setSelection(keyword.length());
            startSearch(keyword);
        } else {
            etKeyword.requestFocus();
        }
    }

    @OnClick(R.id.btn_return)
    void back() {
        onBackPressed();
    }

    @OnClick({R.id.btn_search, R.id.btn_search_icon})
    void onSearchClick() {
        startSearch(etKeyword.getText().toString());
    }

    @OnClick(R.id.btn_clear_history)
    void onClearHistory() {
        HViewerApplication.searchHistoryHolder.clear();
        buildHistoryChips();
    }

    @Override
    public void onBackPressed() {
        if (showingResult) {
            showingResult = false;
            panelResult.setVisibility(View.GONE);
            panelFilter.setVisibility(View.VISIBLE);
            buildHistoryChips();
            return;
        }
        super.onBackPressed();
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private TextView makeChip(String text, boolean selected) {
        TextView chip = new TextView(this);
        chip.setText(selected ? "✓ " + text : text);
        chip.setTextSize(15);
        chip.setTextColor(getResources().getColor(R.color.pica_on_surface));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(18), dp(12), dp(18), dp(12));
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected
                : R.drawable.bg_chip_unselected);
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, dp(10), dp(10));
        chip.setLayoutParams(lp);
        return chip;
    }

    private void initFilterPanel() {
        allSites.addAll(loadSearchableSites());
        String saved = (String) SharedPreferencesUtil.getData(this, PREF_SELECTED, "");
        if (saved != null && !saved.isEmpty()) {
            for (String part : saved.split(","))
                try { selectedSids.add(Integer.parseInt(part.trim())); }
                catch (NumberFormatException ignored) {}
        }
        int extraSid = getIntent().getIntExtra(EXTRA_SID, -1);
        if (selectedSids.isEmpty() && extraSid >= 0)
            selectedSids.add(extraSid);
        if (selectedSids.isEmpty())
            for (Site site : allSites) selectedSids.add(site.sid);
        selectedSort = (Integer) SharedPreferencesUtil.getData(this, PREF_SORT, 0);
        if (selectedSort < 0 || selectedSort >= SORTS.length) selectedSort = 0;
        buildSiteChips();
        buildSortChips();
        buildHistoryChips();
        fetchHotSearch();
    }

    private void saveSelection() {
        StringBuilder sb = new StringBuilder();
        for (Integer sid : selectedSids) {
            if (sb.length() > 0) sb.append(",");
            sb.append(sid);
        }
        SharedPreferencesUtil.saveData(this, PREF_SELECTED, sb.toString());
    }

    private void buildSiteChips() {
        flowSites.removeAllViews();
        for (final Site site : allSites) {
            TextView chip = makeChip(site.title, selectedSids.contains(site.sid));
            chip.setOnClickListener(v -> {
                if (selectedSids.contains(site.sid)) selectedSids.remove(site.sid);
                else selectedSids.add(site.sid);
                saveSelection();
                buildSiteChips();
                buildSortChips();
            });
            flowSites.addView(chip);
        }
    }

    private boolean supportsSort(Site site) {
        return site.searchUrl != null && (site.searchUrl.contains("orderby")
                || site.searchUrl.contains("?s=") || site.searchUrl.contains("&s="));
    }

    private void buildSortChips() {
        boolean any = false;
        for (Site site : allSites)
            if (selectedSids.contains(site.sid) && supportsSort(site)) { any = true; break; }
        layoutSort.setVisibility(any ? View.VISIBLE : View.GONE);
        flowSort.removeAllViews();
        for (int i = 0; i < SORTS.length; i++) {
            final int idx = i;
            TextView chip = makeChip(SORTS[i][0], idx == selectedSort);
            chip.setOnClickListener(v -> {
                selectedSort = idx;
                SharedPreferencesUtil.saveData(this, PREF_SORT, idx);
                buildSortChips();
            });
            flowSort.addView(chip);
        }
    }

    private void buildHistoryChips() {
        flowHistory.removeAllViews();
        List<String> histories = HViewerApplication.searchHistoryHolder.getSearchHistory();
        if (histories == null) return;
        int count = 0;
        for (final String keyword : histories) {
            if (TextUtils.isEmpty(keyword) || count++ >= 20) continue;
            TextView chip = makeChip(keyword, false);
            chip.setOnClickListener(v -> {
                etKeyword.setText(keyword);
                etKeyword.setSelection(keyword.length());
                startSearch(keyword);
            });
            flowHistory.addView(chip);
        }
    }

    // 热搜：选中站点里有 embedVideo 站时抓其 /top-search/ 词墙，失败静默
    private void fetchHotSearch() {
        Site hotSite = null;
        for (Site site : allSites)
            if (site.hasFlag(Site.FLAG_EMBED_VIDEO)) { hotSite = site; break; }
        if (hotSite == null) return;
        Uri uri = Uri.parse(hotSite.indexUrl);
        if (uri.getScheme() == null || uri.getHost() == null) return;
        String url = uri.getScheme() + "://" + uri.getHost() + "/top-search/";
        HViewerHttpClient.get(url, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (!(result instanceof String)) return;
                final String html = (String) result;
                new Thread(() -> {
                    try {
                        Document doc = Jsoup.parse(html);
                        Elements links = doc.select("table a[href]");
                        final List<String> words = new ArrayList<>();
                        Set<String> seen = new HashSet<>();
                        for (Element link : links) {
                            String href = link.attr("href").trim();
                            String title = link.text().trim();
                            if (title.isEmpty() || !seen.add(title)) continue;
                            if (!href.contains("/category/") && !href.contains("/tag/")) continue;
                            words.add(title);
                            if (words.size() >= 24) break;
                        }
                        if (words.isEmpty()) return;
                        mainHandler.post(() -> {
                            flowHot.removeAllViews();
                            for (final String word : words) {
                                TextView chip = makeChip(word, false);
                                chip.setOnClickListener(v -> {
                                    etKeyword.setText(word);
                                    etKeyword.setSelection(word.length());
                                    startSearch(word);
                                });
                                flowHot.addView(chip);
                            }
                            layoutHot.setVisibility(View.VISIBLE);
                        });
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }).start();
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
            }
        });
    }

    private String applySort(Site site, String url) {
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

    private List<Site> loadSearchableSites() {
        List<Site> sites = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        skippedJsSites = 0;
        for (Pair<SiteGroup, List<Site>> group : siteHolder.getSites()) {
            if (group.second == null)
                continue;
            for (Site site : group.second) {
                if (site == null || TextUtils.isEmpty(site.searchUrl))
                    continue;
                // 需要 JS 渲染的站点走不了普通请求，跳过并在状态里说明
                if (site.hasFlag(Site.FLAG_JS_NEEDED_ALL) || site.hasFlag(Site.FLAG_JS_NEEDED_INDEX)) {
                    skippedJsSites++;
                    continue;
                }
                // 同名同搜索地址的副本只搜一次
                if (!seen.add(site.title + "|" + site.searchUrl))
                    continue;
                // 多源结果不预抓图册详情，避免几十上百个并发详情请求；
                // 这里改的是本次从数据库解析出的副本，不落盘
                if (site.flag != null)
                    site.flag = site.flag.replace(Site.FLAG_PRELOAD_GALLERY, "");
                sites.add(site);
            }
        }
        return sites;
    }

    private int parseStartPage(String url) {
        String pageStr = RuleParser.parseUrl(url).get("page");
        if (pageStr == null)
            return 0;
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
        hideKeyboard();
        currKeyword = keyword;
        final int gen = ++generation;
        cancelPending();
        states.clear();
        adapter.getDataProvider().setDataSet(new ArrayList<Collection>());
        adapter.notifyDataSetChanged();
        tvEmpty.setVisibility(View.GONE);

        List<Site> sites = new ArrayList<>();
        for (Site site : loadSearchableSites())
            if (selectedSids.contains(site.sid)) sites.add(site);
        showingResult = true;
        panelFilter.setVisibility(View.GONE);
        panelResult.setVisibility(View.VISIBLE);
        if (sites.isEmpty()) {
            progress.setVisibility(View.GONE);
            tvStatus.setText("没有选中站点");
            tvEmpty.setText("回上一页在「目标」里选至少一个站点");
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        HViewerApplication.searchHistoryHolder.addSearchHistory(keyword);

        String encoded = keyword;
        try {
            encoded = URLEncoder.encode(keyword, "utf-8");
        } catch (UnsupportedEncodingException e) {
            e.printStackTrace();
        }

        for (Site site : sites) {
            SiteState state = new SiteState();
            state.site = site;
            states.add(state);
        }
        updateStatus();

        for (final SiteState state : states) {
            final Site site = state.site;
            final String url = applySort(site, site.getListUrl(site.searchUrl, parseStartPage(site.searchUrl), encoded, null));
            Logger.d("MultiSearch", site.title + " -> " + url);
            boolean post = site.hasFlag(Site.FLAG_POST_INDEX) || site.hasFlag(Site.FLAG_POST_ALL);
            Call call = HViewerHttpClient.getCall(url, site.disableHProxy, site.getHeaders(), post,
                    new HViewerHttpClient.OnResponseListener() {
                        @Override
                        public void onSuccess(String contentType, Object result) {
                            if (gen != generation || state.status != STATE_PENDING)
                                return;
                            if (!(result instanceof String)) {
                                markFinished(gen, state, STATE_FAILED, null);
                                return;
                            }
                            final String html = (String) result;
                            new Thread(() -> {
                                List<LocalCollection> parsed = new ArrayList<>();
                                try {
                                    Rule rule = (site.searchRule != null && site.searchRule.item != null)
                                            ? site.searchRule : site.indexRule;
                                    List<Collection> collections =
                                            RuleParser.getCollections(new ArrayList<>(), html, rule, url);
                                    Set<String> seenIds = new HashSet<>();
                                    for (Collection c : collections) {
                                        if (TextUtils.isEmpty(c.idCode) || !seenIds.add(c.idCode))
                                            continue;
                                        // 分类行标站点名，分组来源一眼可见
                                        c.category = site.title
                                                + (TextUtils.isEmpty(c.category) ? "" : " · " + c.category);
                                        c.cid = site.sid * 1000 + parsed.size() + 1;
                                        parsed.add(new LocalCollection(c, site));
                                        if (parsed.size() >= MAX_RESULTS_PER_SITE)
                                            break;
                                    }
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                                mainHandler.post(() -> markFinished(gen, state, STATE_DONE, parsed));
                            }).start();
                        }

                        @Override
                        public void onFailure(HViewerHttpClient.HttpError error) {
                            markFinished(gen, state, STATE_FAILED, null);
                        }
                    });
            state.call = call;
            if (state.status == STATE_PENDING) {
                state.timeoutRunnable = () -> {
                    if (gen != generation || state.status != STATE_PENDING)
                        return;
                    if (state.call != null)
                        state.call.cancel();
                    markFinished(gen, state, STATE_TIMEOUT, null);
                };
                mainHandler.postDelayed(state.timeoutRunnable, SITE_TIMEOUT_MS);
            }
        }
    }

    private void markFinished(int gen, SiteState state, int status, List<LocalCollection> results) {
        if (gen != generation || state.status != STATE_PENDING)
            return;
        state.status = status;
        if (state.timeoutRunnable != null)
            mainHandler.removeCallbacks(state.timeoutRunnable);
        if (results != null)
            state.results = results;
        rebuildList();
        updateStatus();
    }

    private void rebuildList() {
        List<Collection> flat = new ArrayList<>();
        for (SiteState state : states)
            flat.addAll(state.results);
        adapter.getDataProvider().setDataSet(flat);
        adapter.notifyDataSetChanged();
    }

    private void updateStatus() {
        int finished = 0;
        int total = 0;
        List<String> failed = new ArrayList<>();
        for (SiteState state : states) {
            if (state.status != STATE_PENDING)
                finished++;
            total += state.results.size();
            if (state.status == STATE_FAILED)
                failed.add(state.site.title);
            else if (state.status == STATE_TIMEOUT)
                failed.add(state.site.title + "(超时)");
        }
        boolean searching = finished < states.size();
        progress.setVisibility(searching ? View.VISIBLE : View.GONE);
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
        tvStatus.setText(sb.toString());
        if (!searching && total == 0) {
            tvEmpty.setText("全部站点都没搜到「" + currKeyword + "」");
            tvEmpty.setVisibility(View.VISIBLE);
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null)
            imm.hideSoftInputFromWindow(etKeyword.getWindowToken(), 0);
        etKeyword.clearFocus();
    }

    @Override
    public void onDestroy() {
        generation++;
        cancelPending();
        if (siteHolder != null)
            siteHolder.onDestroy();
        super.onDestroy();
    }
}
