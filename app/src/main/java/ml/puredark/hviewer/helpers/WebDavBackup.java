package ml.puredark.hviewer.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import androidx.core.util.Pair;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Single-file backup bundle (sites, favourites, preferences incl.
 * WARP account/settings and VLESS nodes/subscriptions) synced over WebDAV.
 */
public class WebDavBackup {
    public static final String FILE_NAME = "hviewer-backup.json";
    private static final String[] PREF_FILES = {
            SharedPreferencesUtil.FILE_NAME, "warp_account", "vless_nodes"
    };

    public static String bundleJson() {
        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("version", 1);
        bundle.put("time", System.currentTimeMillis());
        SiteHolder siteHolder = new SiteHolder(mContext);
        bundle.put("sites", siteHolder.getSites());
        siteHolder.onDestroy();
        FavouriteHolder favHolder = new FavouriteHolder(mContext);
        bundle.put("favourites", favHolder.getFavourites());
        favHolder.onDestroy();
        Map<String, Object> prefs = new LinkedHashMap<>();
        for (String name : PREF_FILES) {
            prefs.put(name, mContext.getSharedPreferences(name, Context.MODE_PRIVATE).getAll());
        }
        bundle.put("prefs", prefs);
        return new Gson().toJson(bundle);
    }

    public static String restoreBundle(String json, boolean overwrite) {
        try {
            Map<String, Object> bundle = new Gson().fromJson(json,
                    new TypeToken<Map<String, Object>>() {}.getType());
            if (bundle == null) return "备份内容为空";
            Gson gson = new Gson();
            // Preferences (settings + WARP + VLESS subscriptions/nodes)
            Object prefsObj = bundle.get("prefs");
            if (prefsObj instanceof Map) {
                for (Map.Entry<?, ?> fileEntry : ((Map<?, ?>) prefsObj).entrySet()) {
                    String name = String.valueOf(fileEntry.getKey());
                    if (!(fileEntry.getValue() instanceof Map)) continue;
                    SharedPreferences.Editor editor =
                            mContext.getSharedPreferences(name, Context.MODE_PRIVATE).edit();
                    if (overwrite) editor.clear();
                    for (Map.Entry<?, ?> e : ((Map<?, ?>) fileEntry.getValue()).entrySet()) {
                        String key = String.valueOf(e.getKey());
                        if (key.equals(SettingFragment.KEY_PREF_DOWNLOAD_PATH)) continue;
                        Object v = e.getValue();
                        if (v instanceof Boolean) editor.putBoolean(key, (Boolean) v);
                        else if (v instanceof String) editor.putString(key, (String) v);
                        else if (v instanceof Double) {
                            double d = (Double) v;
                            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                                long l = (long) d;
                                if (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) editor.putInt(key, (int) l);
                                else editor.putLong(key, l);
                            } else editor.putFloat(key, (float) d);
                        } else if (v instanceof List) {
                            java.util.Set<String> set = new java.util.HashSet<>();
                            for (Object o : (List<?>) v) set.add(String.valueOf(o));
                            editor.putStringSet(key, set);
                        }
                    }
                    editor.apply();
                }
            }
            // Sites
            if (bundle.get("sites") != null) {
                List<Pair<SiteGroup, List<Site>>> groups = gson.fromJson(gson.toJson(bundle.get("sites")),
                        new TypeToken<List<Pair<SiteGroup, List<Site>>>>() {}.getType());
                SiteHolder holder = new SiteHolder(mContext);
                if (overwrite && groups != null) {
                    for (Pair<SiteGroup, List<Site>> pair : holder.getSites()) {
                        if (pair.second != null) for (Site s : pair.second) holder.deleteSite(s);
                        if (pair.first != null) holder.deleteSiteGroup(pair.first);
                    }
                }
                if (groups != null) for (Pair<SiteGroup, List<Site>> pair : groups) {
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
                            holder.updateSiteIndex(site);
                        } else if (overwrite) {
                            site.sid = old.sid;
                            holder.updateSite(site);
                        }
                    }
                }
                holder.onDestroy();
            }
            // Favourites
            if (bundle.get("favourites") != null) {
                List<Pair<CollectionGroup, List<LocalCollection>>> groups = gson.fromJson(
                        gson.toJson(bundle.get("favourites")),
                        new TypeToken<ArrayList<Pair<CollectionGroup, ArrayList<LocalCollection>>>>() {}.getType());
                FavouriteHolder holder = new FavouriteHolder(mContext);
                if (overwrite) holder.clear();
                if (groups != null) for (Pair<CollectionGroup, List<LocalCollection>> pair : groups) {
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
                holder.onDestroy();
            }
            return "恢复成功";
        } catch (Exception e) {
            e.printStackTrace();
            return "恢复失败: " + e.getMessage();
        }
    }

    private static String targetUrl(String base) {
        String url = base.trim();
        if (url.endsWith(".json")) return url;
        if (!url.endsWith("/")) url += "/";
        return url + FILE_NAME;
    }

    private static HttpURLConnection connect(String url, String user, String pass, String method)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        String auth = Base64.encodeToString(
                (user + ":" + pass).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        conn.setRequestProperty("Authorization", "Basic " + auth);
        return conn;
    }

    public static String upload(String base, String user, String pass) {
        try {
            byte[] body = bundleJson().getBytes(StandardCharsets.UTF_8);
            HttpURLConnection conn = connect(targetUrl(base), user, pass, "PUT");
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = conn.getOutputStream()) { out.write(body); }
            int code = conn.getResponseCode();
            return (code >= 200 && code < 300) ? "WebDAV 备份成功" : "WebDAV 备份失败: HTTP " + code;
        } catch (Exception e) {
            return "WebDAV 备份失败: " + e.getMessage();
        }
    }

    public static String downloadAndRestore(String base, String user, String pass, boolean overwrite) {
        try {
            HttpURLConnection conn = connect(targetUrl(base), user, pass, "GET");
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) return "WebDAV 恢复失败: HTTP " + code;
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            }
            return restoreBundle(buf.toString("UTF-8"), overwrite);
        } catch (Exception e) {
            return "WebDAV 恢复失败: " + e.getMessage();
        }
    }
}
