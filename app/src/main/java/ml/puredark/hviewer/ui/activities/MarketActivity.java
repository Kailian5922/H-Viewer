package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.core.util.Pair;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.BuildConfig;
import ml.puredark.hviewer.beans.MarketSiteCategory;
import ml.puredark.hviewer.beans.MarketSource;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.configs.UrlConfig;
import ml.puredark.hviewer.dataholders.MarketSourceHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.MarketComposeHost;
import ml.puredark.hviewer.ui.compose.UpdateDialogHost;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import okhttp3.Call;
import okhttp3.Headers;

import static ml.puredark.hviewer.ui.fragments.SettingFragment.KEY_PREF_MODE_R18_ENABLED;

public class MarketActivity extends BaseActivity {

    private SiteHolder siteHolder;
    private MarketSourceHolder marketSourceHolder;
    private final LinkedHashMap<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> siteCategories = new LinkedHashMap<>();
    private final List<MarketSource> sourceList = new ArrayList<>();
    private final Map<String, Integer> installedVersions = new ConcurrentHashMap<>();
    private final MarketComposeHost.MarketState marketState = new MarketComposeHost.MarketState();
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final Gson gson = new Gson();
    private boolean getting = false;
    private int sourceGeneration = 0;
    private Call currentSourceCall = null;
    private boolean announcementShown = false;
    private static final String KEY_ANNOUNCEMENT_READ_ID = "market_announcement_read_id";

    private void ensureHoldersOnBg() {
        if (siteHolder == null) siteHolder = new SiteHolder(this);
        if (marketSourceHolder == null) marketSourceHolder = new MarketSourceHolder(this);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        MarketComposeHost.attach(
                this,
                marketState,
                this::back,
                this::updateAll,
                index -> {
                    if (index >= 0 && index < sourceList.size()) {
                        MarketSource src = sourceList.get(index);
                        if (src.msid >= 0) getSitesFromSource(src);
                    }
                },
                (name, url) -> {
                    if (bgExecutor.isShutdown()) return;
                    final String normalized = url.startsWith("http") ? url : "http://" + url;
                    bgExecutor.execute(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        ensureHoldersOnBg();
                        if (marketSourceHolder == null) return;
                        MarketSource newSource = new MarketSource(0, name, normalized);
                        newSource.msid = marketSourceHolder.addSource(newSource);
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                loadSources(sourceList.size());
                            }
                        });
                    });
                },
                source -> {
                    if (bgExecutor.isShutdown()) return;
                    bgExecutor.execute(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        ensureHoldersOnBg();
                        if (marketSourceHolder == null) return;
                        marketSourceHolder.deleteSource(source);
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                loadSources(0);
                            }
                        });
                    });
                },
                (marketSite, categoryTitle) -> {
                    if (marketSite != null && !getting) {
                        updateSite(marketSite, categoryTitle, false, 0);
                    }
                },
                marketSite -> {
                    if (marketSite == null || marketSite.title == null) return "添加";
                    Integer ver = installedVersions.get(marketSite.title);
                    if (ver == null) return "添加";
                    if (ver >= marketSite.versionCode) return "已有";
                    return "更新";
                }
        );

        loadSources(0);
    }

    private void toast(String msg) {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadInstalledVersionsSync() {
        ensureHoldersOnBg();
        if (siteHolder == null) return;
        Map<String, Integer> map = new HashMap<>();
        List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
        if (groups != null) {
            for (Pair<SiteGroup, List<Site>> g : groups) {
                if (g == null || g.second == null) continue;
                for (Site s : g.second) {
                    if (s == null || s.title == null) continue;
                    Integer cur = map.get(s.title);
                    if (cur == null || s.versionCode > cur) {
                        map.put(s.title, s.versionCode);
                    }
                }
            }
        }
        installedVersions.clear();
        installedVersions.putAll(map);
    }

    private void loadSources(int selected) {
        if (bgExecutor.isShutdown()) return;
        marketState.setLoading(true);
        bgExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            ensureHoldersOnBg();
            if (marketSourceHolder == null) return;
            loadInstalledVersionsSync();
            final List<MarketSource> loaded = new ArrayList<>();
            List<MarketSource> custom = marketSourceHolder.getMarketSources();
            if (custom != null) loaded.addAll(custom);
            loaded.add(0, new MarketSource(0, "官方市场", UrlConfig.ourMarketUrl));
            loaded.add(new MarketSource(-1, "添加来源", ""));

            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                sourceList.clear();
                sourceList.addAll(loaded);
                int safeIdx = Math.min(Math.max(selected, 0), Math.max(sourceList.size() - 2, 0));
                marketState.updateSources(new ArrayList<>(sourceList), safeIdx);
                marketState.notifySitesChanged();
                if (safeIdx < sourceList.size() && sourceList.get(safeIdx).msid >= 0) {
                    getSitesFromSource(sourceList.get(safeIdx));
                } else {
                    marketState.setLoading(false);
                }
            });
        });
    }

    private List<MarketSiteCategory> buildFilteredCategories(
            LinkedHashMap<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> map,
            boolean modeR18Enabled) {
        List<MarketSiteCategory> filtered = new ArrayList<>();
        for (Map.Entry<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> entry : map.entrySet()) {
            MarketSiteCategory category = entry.getKey();
            if (category == null || (category.r18 && !modeR18Enabled)) continue;
            MarketSiteCategory copy = new MarketSiteCategory();
            copy.cid = category.cid;
            copy.title = category.title;
            copy.sites = new ArrayList<>();
            List<MarketSiteCategory.MarketSite> sites = entry.getValue();
            if (sites != null) {
                for (MarketSiteCategory.MarketSite s : sites) {
                    if (s != null && (!s.r18 || modeR18Enabled)) copy.sites.add(s);
                }
            }
            filtered.add(copy);
        }
        return filtered;
    }

    public void getSitesFromSource(MarketSource source) {
        final int gen = ++sourceGeneration;
        if (currentSourceCall != null) {
            currentSourceCall.cancel();
            currentSourceCall = null;
        }
        siteCategories.clear();
        marketState.setUpdatableCount(0);
        marketState.updateCategories(new ArrayList<>());
        marketState.setLoading(true);
        Logger.d("MarketActivity", "getSitesFromSource: " + source.jsonUrl);
        final boolean modeR18Enabled = Boolean.TRUE.equals(
                SharedPreferencesUtil.getData(this, KEY_PREF_MODE_R18_ENABLED, false));
        final boolean officialSource = UrlConfig.ourMarketUrl.equals(source.jsonUrl);
        List<Pair<String, String>> headers = null;
        if (officialSource) {
            headers = new ArrayList<>();
            headers.add(new Pair<>("X-App-Version", BuildConfig.VERSION_NAME));
            headers.add(new Pair<>("X-App-Flavor", BuildConfig.HAS_PROXY ? "full" : "lite"));
        }
        currentSourceCall = HViewerHttpClient.getCall(source.jsonUrl, headers, false, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onResponseHeaders(Headers responseHeaders) {
                if (!officialSource || responseHeaders == null) return;
                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                maybeShowAnnouncement(responseHeaders);
            }

            @Override
            public void onSuccess(String contentType, Object result) {
                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                if (!(result instanceof String) || "".equals(result)) {
                    AppLog.append("market", "source parse failed: empty/non-string result url="
                            + AppLog.safeUrl(source.jsonUrl));
                    marketState.setLoading(false);
                    return;
                }
                final String jsonStr = (String) result;
                if (bgExecutor.isShutdown()) return;
                bgExecutor.execute(() -> {
                    if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                    try {
                        JsonArray siteSources = JsonParser.parseString(jsonStr).getAsJsonArray();
                        if (siteSources.size() > 0 && siteSources.get(0).isJsonPrimitive()) {
                            final String[] urls = new String[siteSources.size()];
                            for (int i = 0; i < siteSources.size(); i++) {
                                urls[i] = siteSources.get(i).getAsString();
                            }
                            runOnUiThread(() -> {
                                if (gen == sourceGeneration && !isFinishing() && !isDestroyed()) {
                                    getSitesFromMutiUrl(urls, new List[urls.length], 0, urls.length, gen, modeR18Enabled);
                                }
                            });
                        } else if (siteSources.size() > 0 && siteSources.get(0).isJsonObject()) {
                            List<MarketSiteCategory> list = gson.fromJson(jsonStr,
                                    new TypeToken<List<MarketSiteCategory>>() {}.getType());
                            final LinkedHashMap<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> merged = new LinkedHashMap<>();
                            mergeCategoriesInto(merged, list);
                            final List<MarketSiteCategory> filtered = buildFilteredCategories(merged, modeR18Enabled);
                            runOnUiThread(() -> {
                                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                                siteCategories.clear();
                                siteCategories.putAll(merged);
                                marketState.updateCategories(filtered);
                                refreshUpdatableCount();
                                marketState.setLoading(false);
                            });
                        } else {
                            AppLog.append("market", "source parse failed: empty/unexpected array size="
                                    + siteSources.size() + " len=" + jsonStr.length()
                                    + " url=" + AppLog.safeUrl(source.jsonUrl));
                            onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                        }
                    } catch (JsonSyntaxException e) {
                        AppLog.append("market", "source parse failed len=" + jsonStr.length()
                                + " url=" + AppLog.safeUrl(source.jsonUrl) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                    } catch (Exception e) {
                        AppLog.append("market", "source parse failed len=" + jsonStr.length()
                                + " url=" + AppLog.safeUrl(source.jsonUrl) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                    }
                });
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                AppLog.append("market", "source onFailure url=" + AppLog.safeUrl(source.jsonUrl)
                        + " error=" + (error != null
                                ? error.getErrorCode() + " " + error.getErrorString() : "null"));
                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                runOnUiThread(() -> {
                    if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                    marketState.setLoading(false);
                    if (error != null) toast(error.getErrorString());
                });
            }
        });
    }


    private void maybeShowAnnouncement(Headers responseHeaders) {
        if (announcementShown) return;
        String encoded = responseHeaders.get("X-App-Announcement");
        String id = responseHeaders.get("X-App-Announcement-Id");
        if (encoded == null || encoded.isEmpty() || id == null || id.isEmpty()) return;
        Object readId = SharedPreferencesUtil.getData(this, KEY_ANNOUNCEMENT_READ_ID, "");
        if (id.equals(readId)) return;
        final String message;
        try {
            message = java.net.URLDecoder.decode(encoded, "UTF-8");
        } catch (Exception e) {
            return;
        }
        if (message.isEmpty()) return;
        announcementShown = true;
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            UpdateDialogHost.showAnnouncement(this, message, () ->
                    SharedPreferencesUtil.saveData(this, KEY_ANNOUNCEMENT_READ_ID, id));
        });
    }

    private void mergeCategoriesInto(
            LinkedHashMap<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> target,
            List<MarketSiteCategory> list) {
        if (list == null) return;
        for (MarketSiteCategory category : list) {
            if (category == null) continue;
            if (!target.containsKey(category)) {
                target.put(category, category.sites != null ? new ArrayList<>(category.sites) : new ArrayList<>());
            } else {
                List<MarketSiteCategory.MarketSite> sites = target.get(category);
                if (sites != null && category.sites != null) {
                    for (MarketSiteCategory.MarketSite s : category.sites) {
                        if (s != null && !sites.contains(s)) sites.add(s);
                    }
                }
            }
        }
    }

    public void getSitesFromMutiUrl(String[] sourceUrls, final List<MarketSiteCategory>[] categories,
                                    int curr, int total, final int gen, final boolean modeR18Enabled) {
        if (sourceUrls == null || curr >= total || gen != sourceGeneration || isFinishing() || isDestroyed()) {
            return;
        }
        currentSourceCall = HViewerHttpClient.getCall(sourceUrls[curr], null, false, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                if (!(result instanceof String)) {
                    AppLog.append("market", "multi source parse failed: non-string result index="
                            + curr + "/" + total + " url=" + AppLog.safeUrl(sourceUrls[curr]));
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                    return;
                }
                final String jsonStr = (String) result;
                if (bgExecutor.isShutdown()) return;
                bgExecutor.execute(() -> {
                    if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                    try {
                        categories[curr] = gson.fromJson(jsonStr,
                                new TypeToken<List<MarketSiteCategory>>() {}.getType());
                        if (curr + 1 < total) {
                            runOnUiThread(() -> {
                                if (gen == sourceGeneration && !isFinishing() && !isDestroyed()) {
                                    getSitesFromMutiUrl(sourceUrls, categories, curr + 1, total, gen, modeR18Enabled);
                                }
                            });
                        } else {
                            final LinkedHashMap<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> merged = new LinkedHashMap<>();
                            for (List<MarketSiteCategory> list : categories) {
                                mergeCategoriesInto(merged, list);
                            }
                            final List<MarketSiteCategory> filtered = buildFilteredCategories(merged, modeR18Enabled);
                            runOnUiThread(() -> {
                                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                                siteCategories.clear();
                                siteCategories.putAll(merged);
                                marketState.updateCategories(filtered);
                                refreshUpdatableCount();
                                marketState.setLoading(false);
                            });
                        }
                    } catch (JsonSyntaxException e) {
                        AppLog.append("market", "multi source parse failed index=" + curr + "/" + total
                                + " len=" + jsonStr.length()
                                + " url=" + AppLog.safeUrl(sourceUrls[curr]) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                    } catch (Exception e) {
                        AppLog.append("market", "multi source parse failed index=" + curr + "/" + total
                                + " len=" + jsonStr.length()
                                + " url=" + AppLog.safeUrl(sourceUrls[curr]) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                    }
                });
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                AppLog.append("market", "multi source onFailure index=" + curr + "/" + total
                        + " url=" + AppLog.safeUrl(sourceUrls[curr])
                        + " error=" + (error != null
                                ? error.getErrorCode() + " " + error.getErrorString() : "null"));
                if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                runOnUiThread(() -> {
                    if (gen != sourceGeneration || isFinishing() || isDestroyed()) return;
                    marketState.setLoading(false);
                    if (error != null) toast(error.getErrorString());
                });
            }
        });
    }

    public void showReplaceDialog(final Site currSite, final Site newSite, final int versionCode) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            marketState.getConfirmRequest().setValue(
                new MarketComposeHost.ConfirmRequest(
                        currSite.title + "：是否直接覆盖同名站点？",
                        "选「添加为新站点」则保留旧站点，另加一个。",
                        "直接覆盖",
                        "添加为新站点",
                        () -> {
                            if (bgExecutor.isShutdown()) return;
                            bgExecutor.execute(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                ensureHoldersOnBg();
                                if (siteHolder == null) return;
                                String savedCookie = currSite.cookie;
                                currSite.replace(newSite);
                                if (savedCookie != null && !savedCookie.isEmpty()) {
                                    currSite.cookie = savedCookie;
                                }
                                currSite.versionCode = versionCode;
                                siteHolder.updateSite(currSite);
                                if (currSite.title != null) {
                                    installedVersions.put(currSite.title, versionCode);
                                }
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    toast("站点更新成功！");
                                    setResult(RESULT_OK, new Intent());
                                    refreshUpdatableCount();
                                    marketState.notifySitesChanged();
                                });
                            });
                        },
                        () -> {
                            if (bgExecutor.isShutdown()) return;
                            bgExecutor.execute(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                ensureHoldersOnBg();
                                if (siteHolder == null) return;
                                newSite.gid = currSite.gid;
                                newSite.versionCode = versionCode;
                                int sid = siteHolder.addSite(newSite);
                                if (sid < 0) {
                                    toast("插入数据库失败");
                                    return;
                                }
                                newSite.sid = sid;
                                newSite.index = sid;
                                siteHolder.updateSiteIndex(newSite);
                                if (newSite.title != null) {
                                    Integer cur = installedVersions.get(newSite.title);
                                    if (cur == null || versionCode > cur) {
                                        installedVersions.put(newSite.title, versionCode);
                                    }
                                }
                                runOnUiThread(() -> {
                                    if (isFinishing() || isDestroyed()) return;
                                    toast("站点添加成功！");
                                    setResult(RESULT_OK, new Intent());
                                    marketState.notifySitesChanged();
                                });
                            });
                        }));
        });
    }

    public void updateSite(MarketSiteCategory.MarketSite marketSite, String categoryTitle, final boolean silent, final int flatPos) {
        if (getting || isFinishing() || isDestroyed()) return;
        int currentPos = flatPos;
        if (silent) {
            while (true) {
                int cPos = -1, sPos = -1, size = 0;
                MarketSiteCategory.MarketSite candidate = null;
                String candidateCat = null;
                int i = 0;
                for (Map.Entry<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> entry : siteCategories.entrySet()) {
                    MarketSiteCategory category = entry.getKey();
                    List<MarketSiteCategory.MarketSite> sites = entry.getValue();
                    if (category != null && sites != null) {
                        if (size + sites.size() > currentPos) {
                            cPos = i;
                            sPos = currentPos - size;
                            candidateCat = category.title;
                            candidate = sites.get(sPos);
                            break;
                        } else {
                            size += sites.size();
                        }
                    }
                    i++;
                }
                if (cPos == -1 || sPos == -1 || candidate == null) {
                    toast("站点全部更新完成！");
                    marketState.notifySitesChanged();
                    return;
                }
                Integer cachedVer = candidate.title != null ? installedVersions.get(candidate.title) : null;
                if (cachedVer == null || cachedVer >= candidate.versionCode) {
                    currentPos++;
                    continue;
                }
                marketSite = candidate;
                categoryTitle = candidateCat;
                break;
            }
        }
        if (marketSite == null) return;
        final int nextFlatPos = currentPos;
        final String title = categoryTitle == null ? "未分类" : categoryTitle;
        final int versionCode = marketSite.versionCode;
        final String siteTitle = marketSite.title;
        final String siteJsonUrl = marketSite.json;
        getting = true;
        HViewerHttpClient.get(marketSite.json, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (isFinishing() || isDestroyed()) {
                    getting = false;
                    return;
                }
                if (!(result instanceof String)) {
                    AppLog.append("market", "site rule parse failed: non-string result site="
                            + siteTitle + " url=" + AppLog.safeUrl(siteJsonUrl));
                    getting = false;
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                    return;
                }
                final String jsonStr = (String) result;
                if (bgExecutor.isShutdown()) {
                    getting = false;
                    return;
                }
                bgExecutor.execute(() -> {
                    if (isFinishing() || isDestroyed()) {
                        runOnUiThread(() -> getting = false);
                        return;
                    }
                    ensureHoldersOnBg();
                    if (siteHolder == null) {
                        runOnUiThread(() -> getting = false);
                        return;
                    }
                    try {
                        final Site newSite = gson.fromJson(jsonStr, Site.class);
                        if (newSite == null || newSite.title == null) {
                            AppLog.append("market", "site rule parse failed: null site/title site="
                                    + siteTitle + " len=" + jsonStr.length()
                                    + " url=" + AppLog.safeUrl(siteJsonUrl));
                            runOnUiThread(() -> {
                                getting = false;
                                toast("站点规则解析失败");
                            });
                            return;
                        }
                        final Site currSite = siteHolder.getSiteByTitle(newSite.title);
                        if (currSite == null) {
                            SiteGroup group = siteHolder.getGroupByTitle(title);
                            newSite.gid = group == null ? siteHolder.addSiteGroup(new SiteGroup(1, title)) : group.gid;
                            newSite.versionCode = versionCode;
                            int sid = siteHolder.addSite(newSite);
                            if (sid >= 0) {
                                newSite.sid = sid;
                                newSite.index = sid;
                                siteHolder.updateSiteIndex(newSite);
                            }
                            installedVersions.put(newSite.title, versionCode);
                            runOnUiThread(() -> {
                                getting = false;
                                if (isFinishing() || isDestroyed()) return;
                                setResult(RESULT_OK, new Intent());
                                if (!silent) {
                                    toast("站点添加成功！");
                                    marketState.notifySitesChanged();
                                } else {
                                    updateSite(null, null, true, nextFlatPos + 1);
                                }
                            });
                        } else if (!silent) {
                            runOnUiThread(() -> {
                                getting = false;
                                if (!isFinishing() && !isDestroyed()) {
                                    showReplaceDialog(currSite, newSite, versionCode);
                                }
                            });
                        } else {
                            String savedCookie = currSite.cookie;
                            currSite.replace(newSite);
                            if (savedCookie != null && !savedCookie.isEmpty()) {
                                currSite.cookie = savedCookie;
                            }
                            currSite.versionCode = versionCode;
                            siteHolder.updateSite(currSite);
                            installedVersions.put(currSite.title, versionCode);
                            runOnUiThread(() -> {
                                getting = false;
                                if (isFinishing() || isDestroyed()) return;
                                setResult(RESULT_OK, new Intent());
                                refreshUpdatableCount();
                                updateSite(null, null, true, nextFlatPos + 1);
                            });
                        }
                    } catch (JsonSyntaxException e) {
                        AppLog.append("market", "site rule parse failed site=" + siteTitle
                                + " len=" + jsonStr.length()
                                + " url=" + AppLog.safeUrl(siteJsonUrl) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        runOnUiThread(() -> {
                            getting = false;
                            onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                        });
                    } catch (Exception e) {
                        AppLog.append("market", "site rule parse failed site=" + siteTitle
                                + " len=" + jsonStr.length()
                                + " url=" + AppLog.safeUrl(siteJsonUrl) + " "
                                + e.getClass().getSimpleName() + ": " + e.getMessage());
                        runOnUiThread(() -> {
                            getting = false;
                            onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                        });
                    }
                });
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                AppLog.append("market", "site rule onFailure site=" + siteTitle
                        + " url=" + AppLog.safeUrl(siteJsonUrl)
                        + " error=" + (error != null
                                ? error.getErrorCode() + " " + error.getErrorString() : "null"));
                getting = false;
                if (error != null) toast(error.getErrorString());
            }
        });
    }

    private List<Pair<MarketSiteCategory.MarketSite, String>> collectUpdatableSites() {
        List<Pair<MarketSiteCategory.MarketSite, String>> list = new ArrayList<>();
        java.util.Set<String> seenTitles = new java.util.HashSet<>();
        for (Map.Entry<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> entry : siteCategories.entrySet()) {
            MarketSiteCategory category = entry.getKey();
            List<MarketSiteCategory.MarketSite> sites = entry.getValue();
            if (category == null || sites == null) continue;
            for (MarketSiteCategory.MarketSite s : sites) {
                if (s == null || s.title == null || s.json == null) continue;
                Integer installedVer = installedVersions.get(s.title);
                if (installedVer != null && installedVer < s.versionCode && seenTitles.add(s.title)) {
                    list.add(new Pair<>(s, category.title != null ? category.title : "未分类"));
                }
            }
        }
        return list;
    }

    private void refreshUpdatableCount() {
        marketState.setUpdatableCount(collectUpdatableSites().size());
    }

    void updateAll() {
        if (getting) {
            toast("正在更新中，请稍候");
            return;
        }
        if (siteCategories.isEmpty()) {
            toast("请等待站点加载完毕");
            return;
        }
        final List<Pair<MarketSiteCategory.MarketSite, String>> targets = collectUpdatableSites();
        if (targets.isEmpty()) {
            refreshUpdatableCount();
            toast("当前市场源下已安装的站点均已是最新版");
            return;
        }
        marketState.getConfirmRequest().setValue(new MarketComposeHost.ConfirmRequest(
                "一键更新 " + targets.size() + " 个站点？",
                "将仅更新有新版本的已安装站点，保留你的分组、排序与登录 Cookie。",
                "立即更新",
                "取消",
                () -> runBatchUpdate(targets),
                null));
    }

    private void runBatchUpdate(final List<Pair<MarketSiteCategory.MarketSite, String>> targets) {
        if (getting || targets == null || targets.isEmpty() || bgExecutor.isShutdown()) return;
        getting = true;
        final int total = targets.size();
        marketState.setBatchProgress("正在更新 0/" + total + "…");
        bgExecutor.execute(() -> {
            ensureHoldersOnBg();
            int ok = 0;
            int fail = 0;
            for (int i = 0; i < total; i++) {
                if (isFinishing() || isDestroyed() || siteHolder == null) break;
                final int doneIdx = i + 1;
                Pair<MarketSiteCategory.MarketSite, String> item = targets.get(i);
                MarketSiteCategory.MarketSite ms = item.first;
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        marketState.setBatchProgress("正在更新 " + doneIdx + "/" + total + " · " + ms.title);
                    }
                });
                try {
                    Object resp = HViewerHttpClient.get(ms.json, null);
                    if (!(resp instanceof String) || ((String) resp).isEmpty()) {
                        AppLog.append("market", "batch update empty resp site=" + ms.title);
                        fail++;
                        continue;
                    }
                    Site newSite = gson.fromJson((String) resp, Site.class);
                    if (newSite == null || newSite.title == null) {
                        AppLog.append("market", "batch update invalid site json site=" + ms.title);
                        fail++;
                        continue;
                    }
                    Site currSite = siteHolder.getSiteByTitle(newSite.title);
                    if (currSite != null) {
                        String savedCookie = currSite.cookie;
                        currSite.replace(newSite);
                        if (savedCookie != null && !savedCookie.isEmpty()) {
                            currSite.cookie = savedCookie;
                        }
                        currSite.versionCode = ms.versionCode;
                        siteHolder.updateSite(currSite);
                        installedVersions.put(currSite.title, ms.versionCode);
                        ok++;
                    } else {
                        fail++;
                    }
                } catch (Throwable t) {
                    AppLog.append("market", "batch update fail site=" + ms.title + " " + t.getMessage());
                    fail++;
                }
            }
            final int finalOk = ok;
            final int finalFail = fail;
            runOnUiThread(() -> {
                getting = false;
                marketState.setBatchProgress(null);
                if (isFinishing() || isDestroyed()) return;
                if (finalOk > 0) setResult(RESULT_OK, new Intent());
                refreshUpdatableCount();
                marketState.notifySitesChanged();
                if (finalFail == 0) {
                    toast("批量更新完成：已更新 " + finalOk + " 个站点");
                } else {
                    toast("批量更新完成：成功 " + finalOk + " 个，失败 " + finalFail + " 个");
                }
            });
        });
    }

    @Override
    public void onBackPressed() {
        back();
    }

    void back() {
        if (getting) {
            toast("正在更新站点，请等待更新完毕后再返回");
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onDestroy() {
        sourceGeneration++;
        if (currentSourceCall != null) {
            currentSourceCall.cancel();
            currentSourceCall = null;
        }
        if (!bgExecutor.isShutdown()) {
            bgExecutor.execute(() -> {
                if (siteHolder != null) {
                    siteHolder.onDestroy();
                    siteHolder = null;
                }
                if (marketSourceHolder != null) {
                    marketSourceHolder.onDestroy();
                    marketSourceHolder = null;
                }
            });
            bgExecutor.shutdown();
        }
        super.onDestroy();
    }
}
