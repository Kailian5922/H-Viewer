package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import ml.puredark.hviewer.beans.MarketSiteCategory;
import ml.puredark.hviewer.beans.MarketSource;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.configs.UrlConfig;
import ml.puredark.hviewer.dataholders.MarketSourceHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.MarketComposeHost;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.ui.fragments.SettingFragment.KEY_PREF_MODE_R18_ENABLED;

public class MarketActivity extends BaseActivity {

    private SiteHolder siteHolder;
    private MarketSourceHolder marketSourceHolder;
    private final LinkedHashMap<MarketSiteCategory, List<MarketSiteCategory.MarketSite>> siteCategories = new LinkedHashMap<>();
    private final List<MarketSource> sourceList = new ArrayList<>();
    private final MarketComposeHost.MarketState marketState = new MarketComposeHost.MarketState();
    private boolean getting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        siteHolder = new SiteHolder(this);
        marketSourceHolder = new MarketSourceHolder(this);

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
                    String normalized = url.startsWith("http") ? url : "http://" + url;
                    MarketSource newSource = new MarketSource(0, name, normalized);
                    newSource.msid = marketSourceHolder.addSource(newSource);
                    loadSources(sourceList.size());
                },
                source -> {
                    marketSourceHolder.deleteSource(source);
                    loadSources(0);
                },
                (marketSite, categoryTitle) -> {
                    if (marketSite != null && !getting) {
                        updateSite(marketSite, categoryTitle, false, 0);
                    }
                },
                marketSite -> {
                    Site curr = siteHolder.getSiteByTitle(marketSite.title);
                    if (curr == null) return "添加";
                    if (curr.versionCode >= marketSite.versionCode) return "已有";
                    return "更新";
                }
        );

        loadSources(0);
    }

    private void toast(String msg) {
        runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
    }

    private void loadSources(int selected) {
        sourceList.clear();
        sourceList.addAll(marketSourceHolder.getMarketSources());
        sourceList.add(0, new MarketSource(0, "官方市场", UrlConfig.siteSourceUrl));
        sourceList.add(0, new MarketSource(0, "凯琳市场", UrlConfig.ourMarketUrl));
        sourceList.add(new MarketSource(-1, "添加来源", ""));

        int safeIdx = Math.min(Math.max(selected, 0), Math.max(sourceList.size() - 2, 0));
        marketState.updateSources(new ArrayList<>(sourceList), safeIdx);
        if (safeIdx < sourceList.size() && sourceList.get(safeIdx).msid >= 0) {
            getSitesFromSource(sourceList.get(safeIdx));
        }
    }

    private void publishCategories() {
        boolean modeR18Enabled = (boolean) SharedPreferencesUtil.getData(this, KEY_PREF_MODE_R18_ENABLED, false);
        List<MarketSiteCategory> filtered = new ArrayList<>();
        for (MarketSiteCategory category : siteCategories.keySet()) {
            if (category.r18 && !modeR18Enabled) continue;
            MarketSiteCategory copy = new MarketSiteCategory();
            copy.cid = category.cid;
            copy.title = category.title;
            copy.sites = new ArrayList<>();
            if (category.sites != null) {
                for (MarketSiteCategory.MarketSite s : category.sites) {
                    if (!s.r18 || modeR18Enabled) copy.sites.add(s);
                }
            }
            filtered.add(copy);
        }
        marketState.updateCategories(filtered);
        marketState.setLoading(false);
    }

    public void getSitesFromSource(MarketSource source) {
        siteCategories.clear();
        marketState.updateCategories(new ArrayList<>());
        marketState.setLoading(true);
        Logger.d("MarketActivity", "getSitesFromSource: " + source.jsonUrl);
        HViewerHttpClient.get(source.jsonUrl, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (result == null || "".equals(result)) {
                    marketState.setLoading(false);
                    return;
                }
                try {
                    JsonArray siteSources = new JsonParser().parse((String) result).getAsJsonArray();
                    if (siteSources.size() > 0 && siteSources.get(0).isJsonPrimitive()) {
                        String[] urls = new String[siteSources.size()];
                        for (int i = 0; i < siteSources.size(); i++) {
                            urls[i] = siteSources.get(i).getAsString();
                        }
                        getSitesFromMutiUrl(urls, new List[urls.length], 0, urls.length);
                    } else if (siteSources.size() > 0 && siteSources.get(0).isJsonObject()) {
                        List<MarketSiteCategory> list = new Gson().fromJson((String) result,
                                new TypeToken<List<MarketSiteCategory>>() {}.getType());
                        mergeCategories(list);
                        publishCategories();
                    } else {
                        onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                    }
                } catch (JsonSyntaxException e) {
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                } catch (Exception e) {
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                }
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                marketState.setLoading(false);
                toast(error.getErrorString());
            }
        });
    }

    private void mergeCategories(List<MarketSiteCategory> list) {
        if (list == null) return;
        for (MarketSiteCategory category : list) {
            if (!siteCategories.containsKey(category)) {
                siteCategories.put(category, category.sites);
            } else {
                List<MarketSiteCategory.MarketSite> sites = siteCategories.get(category);
                if (sites != null && category.sites != null) {
                    for (MarketSiteCategory.MarketSite s : category.sites) {
                        if (!sites.contains(s)) sites.add(s);
                    }
                }
            }
        }
    }

    public void getSitesFromMutiUrl(String[] sourceUrls, final List<MarketSiteCategory>[] categories, int curr, int total) {
        HViewerHttpClient.get(sourceUrls[curr], null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                try {
                    categories[curr] = new Gson().fromJson((String) result,
                            new TypeToken<List<MarketSiteCategory>>() {}.getType());
                    if (curr + 1 < total) {
                        getSitesFromMutiUrl(sourceUrls, categories, curr + 1, total);
                    } else {
                        for (List<MarketSiteCategory> list : categories) {
                            mergeCategories(list);
                        }
                        publishCategories();
                    }
                } catch (JsonSyntaxException e) {
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                }
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                marketState.setLoading(false);
                toast(error.getErrorString());
            }
        });
    }

    public void showReplaceDialog(final Site currSite, final Site newSite, final int versionCode) {
        runOnUiThread(() -> marketState.getConfirmRequest().setValue(
                new MarketComposeHost.ConfirmRequest(
                        currSite.title + "：是否直接覆盖同名站点？",
                        "选「添加为新站点」则保留旧站点，另加一个。",
                        "直接覆盖",
                        "添加为新站点",
                        () -> {
                            currSite.replace(newSite);
                            currSite.versionCode = versionCode;
                            siteHolder.updateSite(currSite);
                            toast("站点更新成功！");
                            setResult(RESULT_OK, new Intent());
                            marketState.notifySitesChanged();
                        },
                        () -> {
                            newSite.gid = currSite.gid;
                            int sid = siteHolder.addSite(newSite);
                            if (sid < 0) {
                                toast("插入数据库失败");
                                return;
                            }
                            newSite.sid = sid;
                            newSite.index = sid;
                            siteHolder.updateSiteIndex(newSite);
                            toast("站点添加成功！");
                            setResult(RESULT_OK, new Intent());
                            marketState.notifySitesChanged();
                        })));
    }

    public void updateSite(MarketSiteCategory.MarketSite marketSite, String categoryTitle, final boolean silent, final int flatPos) {
        if (getting) return;
        if (silent) {
            int cPos = -1, sPos = -1, size = 0;
            Set<MarketSiteCategory> cats = siteCategories.keySet();
            int i = 0;
            for (MarketSiteCategory category : cats) {
                if (category.sites != null) {
                    if (size + category.sites.size() > flatPos) {
                        cPos = i;
                        sPos = flatPos - size;
                        categoryTitle = category.title;
                        marketSite = category.sites.get(sPos);
                        break;
                    } else {
                        size += category.sites.size();
                    }
                }
                i++;
            }
            if (cPos == -1 || sPos == -1 || marketSite == null) {
                toast("站点全部更新完成！");
                marketState.notifySitesChanged();
                return;
            }
            Site currSite = siteHolder.getSiteByTitle(marketSite.title);
            if (currSite == null || currSite.versionCode >= marketSite.versionCode) {
                updateSite(null, null, true, flatPos + 1);
                return;
            }
        }
        if (marketSite == null) return;
        final String title = categoryTitle == null ? "未分类" : categoryTitle;
        final int versionCode = marketSite.versionCode;
        getting = true;
        HViewerHttpClient.get(marketSite.json, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                getting = false;
                try {
                    final Site newSite = new Gson().fromJson((String) result, Site.class);
                    final Site currSite = siteHolder.getSiteByTitle(newSite.title);
                    if (currSite == null) {
                        SiteGroup group = siteHolder.getGroupByTitle(title);
                        newSite.gid = group == null ? siteHolder.addSiteGroup(new SiteGroup(1, title)) : group.gid;
                        newSite.versionCode = versionCode;
                        siteHolder.addSite(newSite);
                        setResult(RESULT_OK, new Intent());
                        if (!silent) {
                            toast("站点添加成功！");
                            marketState.notifySitesChanged();
                        } else {
                            updateSite(null, null, true, flatPos + 1);
                        }
                    } else if (!silent) {
                        showReplaceDialog(currSite, newSite, versionCode);
                    } else {
                        currSite.replace(newSite);
                        currSite.versionCode = versionCode;
                        siteHolder.updateSite(currSite);
                        setResult(RESULT_OK, new Intent());
                        updateSite(null, null, true, flatPos + 1);
                    }
                } catch (JsonSyntaxException e) {
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_JSON));
                } catch (Exception e) {
                    onFailure(new HViewerHttpClient.HttpError(HViewerHttpClient.HttpError.ERROR_NETWORK));
                }
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                getting = false;
                toast(error.getErrorString());
            }
        });
    }

    void updateAll() {
        if (siteCategories.isEmpty()) {
            toast("请等待站点加载完毕");
            return;
        }
        marketState.getConfirmRequest().setValue(new MarketComposeHost.ConfirmRequest(
                "全部更新？",
                "将直接覆盖首个同名站点，收藏与分组保留。",
                "全部更新",
                "取消",
                () -> updateSite(null, null, true, 0),
                null));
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
        super.onDestroy();
        if (siteHolder != null) siteHolder.onDestroy();
        if (marketSourceHolder != null) marketSourceHolder.onDestroy();
    }
}
