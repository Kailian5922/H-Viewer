package ml.puredark.hviewer.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.webkit.CookieManager;

import androidx.core.util.Pair;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.MarketSource;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.dataholders.HistoryHolder;
import ml.puredark.hviewer.dataholders.MarketSourceHolder;
import ml.puredark.hviewer.dataholders.SearchHistoryHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.dataholders.SiteTagHolder;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Single-file backup bundle (sites, favourites, history, downloads,
 * market sources, search history, site tags, cookies, preferences incl.
 * WARP account/settings, VLESS nodes/subscriptions and WebDAV config)
 * synced over WebDAV. Version 1 bundles (no history/downloads/etc.)
 * still restore; missing fields are skipped.
 */
public class WebDavBackup {
    public static final String FILE_NAME = "hviewer-backup.json";
    private static final String[] PREF_FILES = {
            SharedPreferencesUtil.FILE_NAME, "warp_account", "vless_nodes", "webdav_backup"
    };

    /** Site tags of one site; restored by site title (sid may differ). */
    public static class SiteTags {
        public String siteTitle;
        public int sid;
        public List<Tag> tags;
    }

    /** Cookies of one origin, as a "name=value; name2=value2" header. */
    public static class OriginCookies {
        public String origin;
        public String cookie;
    }

    public static String bundleJson() {
        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("version", 2);
        bundle.put("time", System.currentTimeMillis());
        List<Pair<SiteGroup, List<Site>>> sites;
        SiteHolder siteHolder = new SiteHolder(mContext);
        try {
            sites = siteHolder.getSites();
            bundle.put("sites", sites);
        } finally {
            siteHolder.onDestroy();
        }
        FavouriteHolder favHolder = new FavouriteHolder(mContext);
        try {
            bundle.put("favourites", favHolder.getFavourites());
        } finally {
            favHolder.onDestroy();
        }
        HistoryHolder historyHolder = new HistoryHolder(mContext);
        try {
            bundle.put("history", historyHolder.getHistories());
        } finally {
            historyHolder.onDestroy();
        }
        DownloadTaskHolder downloadHolder = new DownloadTaskHolder(mContext);
        try {
            Map<String, Object> downloads = new LinkedHashMap<>();
            downloads.put("groups", downloadHolder.getDownloadedTasksFromDB());
            downloads.put("downloading", downloadHolder.getDownloadingTasksFromDB());
            bundle.put("downloads", downloads);
        } finally {
            downloadHolder.onDestroy();
        }
        MarketSourceHolder marketHolder = new MarketSourceHolder(mContext);
        try {
            bundle.put("marketSources", marketHolder.getMarketSources());
        } finally {
            marketHolder.onDestroy();
        }
        bundle.put("searchHistory", new SearchHistoryHolder(mContext).getSearchHistory());
        bundle.put("siteTags", collectSiteTags(sites));
        bundle.put("cookies", collectCookies(sites));
        Map<String, Object> prefs = new LinkedHashMap<>();
        for (String name : PREF_FILES) {
            if ("webdav_backup".equals(name)) continue;
            Map<String, ?> all = mContext.getSharedPreferences(name, Context.MODE_PRIVATE).getAll();
            if ("warp_account".equals(name)) {
                Map<String, Object> filtered = new LinkedHashMap<>(all);
                filtered.remove("best_rtt_ms");
                filtered.remove("best_endpoint_ts");
                prefs.put(name, filtered);
            } else {
                prefs.put(name, all);
            }
        }
        bundle.put("prefs", prefs);
        return HViewerApplication.getGson().toJson(bundle);
    }

    private static boolean isLongPrefKey(String prefFile, String key) {
        if ("warp_account".equals(prefFile)) {
            return "best_rtt_ms".equals(key) || "best_endpoint_ts".equals(key);
        }
        return key.endsWith("_ts") || key.endsWith("_at") || key.endsWith("_ms");
    }

    private static List<SiteTags> collectSiteTags(List<Pair<SiteGroup, List<Site>>> sites) {
        List<SiteTags> result = new ArrayList<>();
        if (sites == null) return result;
        SiteTagHolder holder = new SiteTagHolder(mContext);
        try {
            for (Pair<SiteGroup, List<Site>> pair : sites) {
                if (pair == null || pair.second == null) continue;
                for (Site site : pair.second) {
                    if (site == null) continue;
                    List<Tag> tags = holder.getRandomTags(site.sid, Integer.MAX_VALUE);
                    if (tags == null || tags.isEmpty()) continue;
                    SiteTags entry = new SiteTags();
                    entry.siteTitle = site.title;
                    entry.sid = site.sid;
                    entry.tags = tags;
                    result.add(entry);
                }
            }
        } finally {
            holder.onDestroy();
        }
        return result;
    }

    /**
     * CookieManager cannot enumerate domains, so cookies are collected
     * per origin from the known site URLs. getCookie returns only
     * name=value pairs (no domain/path/expires attributes).
     */
    private static List<OriginCookies> collectCookies(List<Pair<SiteGroup, List<Site>>> sites) {
        List<OriginCookies> result = new ArrayList<>();
        if (sites == null) return result;
        Set<String> origins = new LinkedHashSet<>();
        for (Pair<SiteGroup, List<Site>> pair : sites) {
            if (pair == null || pair.second == null) continue;
            for (Site site : pair.second) {
                if (site == null) continue;
                addOrigin(origins, site.indexUrl);
                addOrigin(origins, site.galleryUrl);
                addOrigin(origins, site.searchUrl);
                addOrigin(origins, site.loginUrl);
            }
        }
        CookieManager cm = CookieManager.getInstance();
        for (String origin : origins) {
            String cookie = cm.getCookie(origin + "/");
            if (cookie == null || cookie.trim().isEmpty()) continue;
            OriginCookies entry = new OriginCookies();
            entry.origin = origin;
            entry.cookie = cookie;
            result.add(entry);
        }
        return result;
    }

    private static void addOrigin(Set<String> origins, String url) {
        if (url == null) return;
        try {
            URL u = new URL(url.replace("{page:1}", "1").replace("{keyword}", "test"));
            if (u.getHost() == null || u.getHost().isEmpty()) return;
            String origin = u.getProtocol() + "://" + u.getHost();
            if (u.getPort() > 0) origin += ":" + u.getPort();
            origins.add(origin);
        } catch (Exception ignored) {
        }
    }

    public static String restoreBundle(String json, boolean overwrite) {
        if (json == null || json.trim().isEmpty()) {
            AppLog.append("webdav", "restore failed: empty bundle overwrite=" + overwrite);
            return "备份内容为空";
        }
        try {
            JsonElement rootElem = JsonParser.parseString(json);
            if (rootElem == null || !rootElem.isJsonObject()) {
                AppLog.append("webdav", "restore failed: bundle not object len="
                        + json.length() + " overwrite=" + overwrite);
                return "备份内容为空";
            }
            JsonObject bundle = rootElem.getAsJsonObject();
            Gson gson = HViewerApplication.getGson();
            boolean hasProxyPrefs = false;

            // Preferences (settings + WARP + VLESS subscriptions/nodes)
            JsonElement prefsElem = bundle.get("prefs");
            if (prefsElem != null && prefsElem.isJsonObject()) {
                Map<String, Map<String, Object>> prefsMap = gson.fromJson(prefsElem,
                        new TypeToken<Map<String, Map<String, Object>>>() {}.getType());
                if (prefsMap != null) {
                    for (Map.Entry<String, Map<String, Object>> fileEntry : prefsMap.entrySet()) {
                        String name = fileEntry.getKey();
                        Map<String, Object> values = fileEntry.getValue();
                        if (name == null || name.isEmpty() || values == null) continue;
                        // Never overwrite active WebDAV credentials from an older backup bundle.
                        if ("webdav_backup".equals(name)) continue;
                        if (!values.isEmpty()
                                && ("warp_account".equals(name) || "vless_nodes".equals(name))) {
                            hasProxyPrefs = true;
                        }
                        SharedPreferences.Editor editor =
                                mContext.getSharedPreferences(name, Context.MODE_PRIVATE).edit();
                        if (overwrite) editor.clear();
                        for (Map.Entry<String, Object> e : values.entrySet()) {
                            String key = e.getKey();
                            if (key == null || key.equals(SettingFragment.KEY_PREF_DOWNLOAD_PATH)) continue;
                            // SearchHistory is merged/restored cleanly by restoreSearchHistory() below.
                            if (!overwrite && SharedPreferencesUtil.FILE_NAME.equals(name) && "SearchHistory".equals(key)) {
                                continue;
                            }
                            if ("warp_account".equals(name)
                                    && ("best_rtt_ms".equals(key) || "best_endpoint_ts".equals(key))) {
                                continue;
                            }
                            Object v = e.getValue();
                            if (v instanceof Boolean) editor.putBoolean(key, (Boolean) v);
                            else if (v instanceof String) editor.putString(key, (String) v);
                            else if (v instanceof Double) {
                                double d = (Double) v;
                                if (d == Math.floor(d) && !Double.isInfinite(d)) {
                                    long l = (long) d;
                                    if (!isLongPrefKey(name, key) && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
                                        editor.putInt(key, (int) l);
                                    } else {
                                        editor.putLong(key, l);
                                    }
                                } else editor.putFloat(key, (float) d);
                            } else if (v instanceof List) {
                                java.util.Set<String> set = new java.util.HashSet<>();
                                for (Object o : (List<?>) v) set.add(String.valueOf(o));
                                editor.putStringSet(key, set);
                            }
                        }
                        editor.commit();
                    }
                }
            }

            // Sites
            JsonElement sitesElem = bundle.get("sites");
            if (sitesElem != null && sitesElem.isJsonArray()) {
                List<Pair<SiteGroup, List<Site>>> groups = gson.fromJson(sitesElem,
                        new TypeToken<List<Pair<SiteGroup, List<Site>>>>() {}.getType());
                SiteHolder holder = new SiteHolder(mContext);
                try {
                    holder.beginTransaction();
                    try {
                        if (overwrite && groups != null) {
                            for (Pair<SiteGroup, List<Site>> pair : holder.getSites()) {
                                if (pair.first != null) holder.deleteSiteGroup(pair.first);
                            }
                        }
                        if (groups != null) {
                            for (Pair<SiteGroup, List<Site>> pair : groups) {
                                if (pair == null || pair.first == null) continue;
                                SiteGroup exist = holder.getGroupByTitle(pair.first.title);
                                pair.first.gid = exist == null ? holder.addSiteGroup(pair.first) : exist.gid;
                                if (pair.second == null) continue;
                                for (Site site : pair.second) {
                                    if (site == null) continue;
                                    site.gid = pair.first.gid;
                                    Site old = holder.getSiteByTitle(site.title);
                                    if (old == null) {
                                        site.sid = holder.addSite(site);
                                    } else if (overwrite) {
                                        site.sid = old.sid;
                                        holder.updateSite(site);
                                    }
                                }
                            }
                        }
                        holder.setTransactionSuccessful();
                    } finally {
                        holder.endTransaction();
                    }
                } finally {
                    holder.onDestroy();
                }
            }

            // Favourites
            JsonElement favsElem = bundle.get("favourites");
            if (favsElem != null && favsElem.isJsonArray()) {
                List<Pair<CollectionGroup, List<LocalCollection>>> groups = gson.fromJson(favsElem,
                        new TypeToken<ArrayList<Pair<CollectionGroup, ArrayList<LocalCollection>>>>() {}.getType());
                FavouriteHolder holder = new FavouriteHolder(mContext);
                try {
                    holder.beginTransaction();
                    try {
                        if (overwrite) {
                            holder.clear();
                            holder.clearGroups();
                        }
                        if (groups != null) {
                            for (Pair<CollectionGroup, List<LocalCollection>> pair : groups) {
                                if (pair == null || pair.first == null) continue;
                                CollectionGroup group = holder.getGroupByTitle(pair.first.title);
                                if (group == null) {
                                    group = pair.first;
                                    group.gid = holder.addFavGroup(group);
                                }
                                if (pair.second == null) continue;
                                for (LocalCollection col : pair.second) {
                                    if (col == null) continue;
                                    col.gid = group.gid;
                                    holder.addFavourite(col);
                                }
                            }
                        }
                        holder.setTransactionSuccessful();
                    } finally {
                        holder.endTransaction();
                    }
                } finally {
                    holder.onDestroy();
                }
            }

            restoreHistory(bundle, gson, overwrite);
            restoreDownloads(bundle, gson, overwrite);
            restoreMarketSources(bundle, gson, overwrite);
            restoreSearchHistory(bundle, gson, overwrite);
            restoreSiteTags(bundle, gson, overwrite);
            restoreCookies(bundle, gson);
            return hasProxyPrefs ? "恢复成功，代理配置重启应用后生效" : "恢复成功";
        } catch (Exception e) {
            AppLog.append("webdav", "restore failed len=" + json.length()
                    + " overwrite=" + overwrite + " "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            return "恢复失败: " + e.getMessage();
        }
    }

    private static void restoreHistory(JsonObject bundle, Gson gson, boolean overwrite) {
        JsonElement elem = bundle.get("history");
        if (elem == null || !elem.isJsonArray()) return;
        List<LocalCollection> history = gson.fromJson(elem,
                new TypeToken<List<LocalCollection>>() {}.getType());
        HistoryHolder holder = new HistoryHolder(mContext);
        try {
            if (overwrite) holder.clear();
            if (history == null) return;
            // Stored newest first; addHistory puts items on top and
            // dedupes by idCode/title/referer, so replay oldest first.
            for (int i = history.size() - 1; i >= 0; i--) {
                LocalCollection item = history.get(i);
                if (item != null) holder.addHistory(item);
            }
        } finally {
            holder.onDestroy();
        }
    }

    private static void restoreDownloads(JsonObject bundle, Gson gson, boolean overwrite) {
        JsonElement elem = bundle.get("downloads");
        if (elem == null || !elem.isJsonObject()) return;
        JsonObject downloads = elem.getAsJsonObject();
        DownloadTaskHolder holder = new DownloadTaskHolder(mContext);
        try {
            if (overwrite) {
                for (Pair<CollectionGroup, List<DownloadTask>> pair
                        : holder.getDownloadedTasksFromDB()) {
                    if (pair != null && pair.first != null) holder.deleteDlGroup(pair.first);
                }
                for (DownloadTask task : holder.getDownloadingTasksFromDB()) {
                    if (task != null) holder.deleteDownloadTask(task);
                }
            }
            JsonElement groupsElem = downloads.get("groups");
            if (groupsElem != null && groupsElem.isJsonArray()) {
                List<Pair<CollectionGroup, List<DownloadTask>>> groups = gson.fromJson(groupsElem,
                        new TypeToken<ArrayList<Pair<CollectionGroup, ArrayList<DownloadTask>>>>() {}
                                .getType());
                if (groups != null) {
                    for (Pair<CollectionGroup, List<DownloadTask>> pair : groups) {
                        if (pair == null || pair.first == null) continue;
                        CollectionGroup group = holder.getGroupByTitle(pair.first.title);
                        int gid = group != null ? group.gid : holder.addDlGroup(pair.first);
                        if (pair.second == null) continue;
                        for (DownloadTask task : pair.second) {
                            if (task == null || task.collection == null) continue;
                            if (!overwrite && holder.isInList(task)) continue;
                            task.collection.gid = gid;
                            holder.addDownloadTask(task);
                        }
                    }
                }
            }
            JsonElement downloadingElem = downloads.get("downloading");
            if (downloadingElem != null && downloadingElem.isJsonArray()) {
                List<DownloadTask> downloading = gson.fromJson(downloadingElem,
                        new TypeToken<List<DownloadTask>>() {}.getType());
                if (downloading != null) {
                    for (DownloadTask task : downloading) {
                        if (task == null || task.collection == null) continue;
                        if (!overwrite && holder.isInList(task)) continue;
                        task.collection.gid = -1;
                        holder.addDownloadTask(task);
                    }
                }
            }
        } finally {
            holder.onDestroy();
        }
    }

    private static void restoreMarketSources(JsonObject bundle, Gson gson, boolean overwrite) {
        JsonElement elem = bundle.get("marketSources");
        if (elem == null || !elem.isJsonArray()) return;
        List<MarketSource> sources = gson.fromJson(elem,
                new TypeToken<List<MarketSource>>() {}.getType());
        MarketSourceHolder holder = new MarketSourceHolder(mContext);
        try {
            if (overwrite) holder.clear();
            if (sources == null) return;
            Set<String> existing = new HashSet<>();
            if (!overwrite) {
                for (MarketSource s : holder.getMarketSources()) {
                    if (s != null && s.jsonUrl != null) existing.add(s.jsonUrl);
                }
            }
            for (MarketSource source : sources) {
                if (source == null || source.jsonUrl == null) continue;
                if (existing.contains(source.jsonUrl)) continue;
                holder.addSource(source);
                existing.add(source.jsonUrl);
            }
        } finally {
            holder.onDestroy();
        }
    }

    private static void restoreSearchHistory(JsonObject bundle, Gson gson, boolean overwrite) {
        JsonElement elem = bundle.get("searchHistory");
        if (elem == null || !elem.isJsonArray()) return;
        List<String> history = gson.fromJson(elem,
                new TypeToken<List<String>>() {}.getType());
        if (history == null) return;
        SearchHistoryHolder holder = new SearchHistoryHolder(mContext);
        if (overwrite) holder.clear();
        // Stored newest first; addSearchHistory puts items on top.
        for (int i = history.size() - 1; i >= 0; i--) {
            String item = history.get(i);
            if (item == null) continue;
            if (!overwrite && holder.searchHistoryExist(item)) continue;
            holder.addSearchHistory(item);
        }
    }

    private static void restoreSiteTags(JsonObject bundle, Gson gson, boolean overwrite) {
        JsonElement elem = bundle.get("siteTags");
        if (elem == null || !elem.isJsonArray()) return;
        List<SiteTags> entries = gson.fromJson(elem,
                new TypeToken<List<SiteTags>>() {}.getType());
        if (entries == null || entries.isEmpty()) return;
        SiteHolder siteHolder = new SiteHolder(mContext);
        SiteTagHolder tagHolder = new SiteTagHolder(mContext);
        try {
            Map<String, Integer> titleToSid = new LinkedHashMap<>();
            List<Pair<SiteGroup, List<Site>>> groups = siteHolder.getSites();
            if (groups != null) {
                for (Pair<SiteGroup, List<Site>> pair : groups) {
                    if (pair == null || pair.second == null) continue;
                    for (Site s : pair.second) {
                        if (s != null && s.title != null && !titleToSid.containsKey(s.title)) {
                            titleToSid.put(s.title, s.sid);
                        }
                    }
                }
            }
            Set<Integer> cleared = new HashSet<>();
            for (SiteTags entry : entries) {
                if (entry == null || entry.tags == null || entry.tags.isEmpty() || entry.siteTitle == null) continue;
                Integer sid = titleToSid.get(entry.siteTitle);
                if (sid == null) continue;
                if (overwrite && cleared.add(sid)) tagHolder.clear(sid);
                tagHolder.addTags(sid, entry.tags);
            }
        } finally {
            tagHolder.onDestroy();
            siteHolder.onDestroy();
        }
    }

    private static void restoreCookies(JsonObject bundle, Gson gson) {
        JsonElement elem = bundle.get("cookies");
        if (elem == null || !elem.isJsonArray()) return;
        List<OriginCookies> cookies = gson.fromJson(elem,
                new TypeToken<List<OriginCookies>>() {}.getType());
        if (cookies == null || cookies.isEmpty()) return;
        CookieManager cm = CookieManager.getInstance();
        // getCookie drops attributes; write back as persistent cookies
        // (1 year) so logins survive app restarts after restore.
        String expires = new java.text.SimpleDateFormat(
                "EEE, dd MMM yyyy HH:mm:ss 'GMT'", java.util.Locale.US)
                .format(new java.util.Date(System.currentTimeMillis() + 365L * 24 * 3600 * 1000));
        for (OriginCookies entry : cookies) {
            if (entry == null || entry.origin == null || entry.cookie == null) continue;
            for (String pair : entry.cookie.split(";")) {
                String p = pair.trim();
                if (!p.contains("=")) continue;
                cm.setCookie(entry.origin + "/", p + "; Path=/; Expires=" + expires);
            }
        }
        cm.flush();
    }

    private static String targetUrl(String base) {
        if (base == null) throw new IllegalArgumentException("WebDAV 地址为空");
        String url = base.trim();
        if (url.isEmpty()) throw new IllegalArgumentException("WebDAV 地址为空");
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new IllegalArgumentException("WebDAV 地址需以 http:// 或 https:// 开头");
        }
        if (url.endsWith(".json")) return url;
        if (!url.endsWith("/")) url += "/";
        return url + FILE_NAME;
    }

    private static HttpURLConnection connect(String url, String user, String pass, String method)
            throws Exception {
        URLConnection raw = new URL(url).openConnection();
        if (!(raw instanceof HttpURLConnection)) {
            throw new IllegalArgumentException("仅支持 HTTP/HTTPS 地址");
        }
        HttpURLConnection conn = (HttpURLConnection) raw;
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        String u = user != null ? user : "";
        String p = pass != null ? pass : "";
        String auth = Base64.encodeToString(
                (u + ":" + p).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        conn.setRequestProperty("Authorization", "Basic " + auth);
        return conn;
    }

    private static void drainQuietly(InputStream in) {
        if (in == null) return;
        try {
            byte[] buf = new byte[1024];
            while (in.read(buf) > 0) {
                // drain
            }
            in.close();
        } catch (Exception ignored) {
        }
    }

    public static String upload(String base, String user, String pass) {
        HttpURLConnection conn = null;
        try {
            byte[] body = bundleJson().getBytes(StandardCharsets.UTF_8);
            conn = connect(targetUrl(base), user, pass, "PUT");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = conn.getOutputStream()) { out.write(body); }
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                drainQuietly(conn.getInputStream());
                return "WebDAV 备份成功";
            }
            drainQuietly(conn.getErrorStream());
            AppLog.append("webdav", "backup upload failed http=" + code
                    + " bytes=" + body.length + " url=" + AppLog.safeUrl(base));
            return "WebDAV 备份失败: HTTP " + code;
        } catch (Exception e) {
            AppLog.append("webdav", "backup upload failed url=" + AppLog.safeUrl(base)
                    + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
            return "WebDAV 备份失败: " + e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static String downloadAndRestore(String base, String user, String pass, boolean overwrite) {
        HttpURLConnection conn = null;
        try {
            conn = connect(targetUrl(base), user, pass, "GET");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                drainQuietly(conn.getErrorStream());
                AppLog.append("webdav", "restore download failed http=" + code
                        + " overwrite=" + overwrite + " url=" + AppLog.safeUrl(base));
                return "WebDAV 恢复失败: HTTP " + code;
            }
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            }
            return restoreBundle(buf.toString("UTF-8"), overwrite);
        } catch (Exception e) {
            AppLog.append("webdav", "restore download failed overwrite=" + overwrite
                    + " url=" + AppLog.safeUrl(base) + " "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            return "WebDAV 恢复失败: " + e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
