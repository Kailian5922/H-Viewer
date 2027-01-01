package ml.puredark.hviewer.dataholders;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import androidx.core.util.Pair;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Created by PureDark on 2016/8/12.
 */

public class FavouriteHolder {
    private final static String dbName = "favourites";
    private final static String groupDbName = "favGroups";
    private DBHelper dbHelper;

    public FavouriteHolder(Context context) {
        dbHelper = new DBHelper();
        dbHelper.open(context);
        checkNoGroupFavs();
    }

    private static Gson gson() {
        return HViewerApplication.getGson();
    }

    public void beginTransaction() {
        dbHelper.beginTransaction();
    }

    public void setTransactionSuccessful() {
        dbHelper.setTransactionSuccessful();
    }

    public void endTransaction() {
        dbHelper.endTransaction();
    }

    private static String buildKeyWhere(Collection item, List<String> args) {
        StringBuilder where = new StringBuilder();
        if (item.idCode == null) {
            where.append("`idCode` IS NULL");
        } else {
            where.append("`idCode` = ?");
            args.add(item.idCode);
        }
        where.append(" AND ");
        if (item.title == null) {
            where.append("`title` IS NULL");
        } else {
            where.append("`title` = ?");
            args.add(item.title);
        }
        // Only require referer match when idCode is missing; cloud-pulled and
        // index/search items carry different referers for the same collection.
        if (item.idCode == null || item.idCode.isEmpty()) {
            where.append(" AND ");
            if (item.referer == null) {
                where.append("`referer` IS NULL");
            } else {
                where.append("`referer` = ?");
                args.add(item.referer);
            }
        }
        return where.toString();
    }

    public synchronized int addFavGroup(CollectionGroup item) {
        if (item == null) return 0;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`index`", item.index);
        return (int) dbHelper.insert(groupDbName, contentValues);
    }

    public synchronized int addFavourite(LocalCollection item) {
        if (item == null || isFavourite(item)) return -1;
        ContentValues contentValues = new ContentValues();
        contentValues.put("idCode", item.idCode);
        contentValues.put("title", item.title);
        contentValues.put("referer", item.referer);
        contentValues.put("`index`", item.index);
        contentValues.put("`gid`", item.gid);
        contentValues.put("json", gson().toJson(item));
        return (int) dbHelper.insert(dbName, contentValues);
    }

    public synchronized void deleteFavGroup(CollectionGroup item) {
        if (item == null) return;
        dbHelper.delete(groupDbName, "`gid` = ?",
                new String[]{item.gid + ""});
        dbHelper.delete(dbName, "`gid` = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void deleteFavourite(Collection item) {
        if (item == null) return;
        dbHelper.delete(dbName, "`fid` = ?",
                new String[]{item.cid + ""});
    }

    /** Delete by the same key isFavourite matches on (cid of a parsed
     *  collection is its list index, not the favourites row id). */
    public synchronized void removeFavourite(Collection item) {
        if (item == null) return;
        List<String> args = new ArrayList<>(3);
        String where = buildKeyWhere(item, args);
        dbHelper.delete(dbName, where, args.toArray(new String[0]));
    }

    public synchronized void updateFavGroup(CollectionGroup item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`index`", item.index);
        dbHelper.update(groupDbName, contentValues, "gid = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void updateFavGroupIndex(CollectionGroup item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`index`", item.index);
        dbHelper.update(groupDbName, contentValues, "gid = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void updateFavouriteIndex(LocalCollection item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`gid`", item.gid);
        contentValues.put("`index`", item.index);
        dbHelper.update(dbName, contentValues, "fid = ?",
                new String[]{item.cid + ""});
    }

    public List<Pair<CollectionGroup, List<LocalCollection>>> getFavourites() {
        List<Pair<CollectionGroup, List<LocalCollection>>> favGroups = new ArrayList<>();

        Cursor groupCursor = dbHelper.query("SELECT * FROM " + groupDbName + " ORDER BY `index` ASC");
        if (groupCursor == null) return favGroups;

        try {
            Gson gson = gson();
            int i = groupCursor.getColumnIndex("title");
            int groupIdxCol = groupCursor.getColumnIndex("index");
            while (groupCursor.moveToNext()) {
                if (i >= 0) {
                    int gid = groupCursor.getInt(0);
                    String title = groupCursor.getString(i);
                    CollectionGroup group = new CollectionGroup(gid, title);
                    if (groupIdxCol >= 0) group.index = groupCursor.getInt(groupIdxCol);
                    List<LocalCollection> favourites = new ArrayList<>();
                    Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " WHERE `gid` = ? ORDER BY `index` ASC",
                            String.valueOf(group.gid));
                    if (cursor != null) {
                        try {
                            int j = cursor.getColumnIndex("json");
                            int itemIdxCol = cursor.getColumnIndex("index");
                            while (cursor.moveToNext()) {
                                int id = cursor.getInt(0);
                                if (j >= 0) {
                                    String json = cursor.getString(j);
                                    LocalCollection collection = (json != null) ? gson.fromJson(json, LocalCollection.class) : null;
                                    if (collection != null) {
                                        collection.cid = id;
                                        collection.gid = group.gid;
                                        if (itemIdxCol >= 0) collection.index = cursor.getInt(itemIdxCol);
                                        favourites.add(collection);
                                    }
                                }
                            }
                        } finally {
                            cursor.close();
                        }
                    }
                    favGroups.add(new Pair<>(group, favourites));
                }
            }
        } finally {
            groupCursor.close();
        }

        return favGroups;
    }

    public List<CollectionGroup> getGroups() {
        List<CollectionGroup> collectionGroups = new ArrayList<>();

        Cursor groupCursor = dbHelper.query("SELECT * FROM " + groupDbName + " ORDER BY `index` ASC");
        if (groupCursor == null) return collectionGroups;

        try {
            int i = groupCursor.getColumnIndex("title");
            int idxCol = groupCursor.getColumnIndex("index");
            while (groupCursor.moveToNext()) {
                if (i >= 0) {
                    int gid = groupCursor.getInt(0);
                    String title = groupCursor.getString(i);
                    CollectionGroup group = new CollectionGroup(gid, title);
                    if (idxCol >= 0) group.index = groupCursor.getInt(idxCol);
                    collectionGroups.add(group);
                }
            }
        } finally {
            groupCursor.close();
        }

        return collectionGroups;
    }

    public void checkNoGroupFavs() {
        // 检测是否有gid为0，无法显示的收藏，如有则全部添加到新建的“未分类”组别中
        Cursor cursor = dbHelper.query("SELECT 1 FROM " + dbName + " WHERE `gid` = 0");
        if (cursor == null) return;
        try {
            if (cursor.moveToNext()) {
                CollectionGroup group = getGroupByTitle("未分类");
                int gid = (group != null) ? group.gid : addFavGroup(new CollectionGroup(0, "未分类"));
                dbHelper.nonQuery("UPDATE " + dbName + " SET `gid` = ? WHERE `gid` = 0", String.valueOf(gid));
            }
        } finally {
            cursor.close();
        }
    }

    public CollectionGroup getGroupByTitle(String title) {
        if (title == null) return null;
        Cursor cursor = dbHelper.query("SELECT * FROM " + groupDbName + " WHERE `title` = ? ORDER BY `index` ASC LIMIT 1", title);
        if (cursor == null) return null;
        try {
            if (cursor.moveToNext()) {
                int gid = cursor.getInt(0);
                return new CollectionGroup(gid, title);
            }
            return null;
        } finally {
            cursor.close();
        }
    }

    /**
     * Whether favourites auto-classify by site category (settings switch,
     * default on). When off, favouriting asks for a group as before and
     * old favourites are not migrated.
     */
    public static boolean isAutoClassifyEnabled(Context context) {
        if (context == null) return true;
        Object value = SharedPreferencesUtil.getData(context,
                SettingFragment.KEY_PREF_FAVOURITE_AUTO_CLASSIFY, true);
        return !(value instanceof Boolean) || (Boolean) value;
    }

    /** Favourite group named after a site category, created on first use. */
    public synchronized CollectionGroup getOrCreateGroupByTitle(String title) {
        if (title == null || title.trim().isEmpty()) return null;
        String trimmed = title.trim();
        CollectionGroup group = getGroupByTitle(trimmed);
        if (group != null) return group;
        int gid = addFavGroup(new CollectionGroup(0, trimmed));
        if (gid <= 0) return null;
        group = new CollectionGroup(gid, trimmed);
        group.index = getGroups().size();
        updateFavGroupIndex(group);
        return group;
    }

    /**
     * Category title (site group) a site belongs to, e.g. the market
     * category it was installed under. Falls back to "其他".
     */
    public static String siteCategoryTitle(Context context, Site site) {
        if (context == null || site == null) return "其他";
        SiteHolder siteHolder = new SiteHolder(context);
        try {
            for (SiteGroup group : siteHolder.getGroups()) {
                if (group != null && group.gid == site.gid
                        && group.title != null && !group.title.trim().isEmpty()
                        && !"未分类".equals(group.title.trim())) {
                    return group.title.trim();
                }
            }
            // Site snapshot may carry a stale gid; match by title instead.
            for (Pair<SiteGroup, List<Site>> pair : siteHolder.getSites()) {
                if (pair == null || pair.first == null || pair.second == null) continue;
                for (Site s : pair.second) {
                    if (s != null && s.title != null && s.title.equals(site.title)
                            && pair.first.title != null && !pair.first.title.trim().isEmpty()
                            && !"未分类".equals(pair.first.title.trim())) {
                        return pair.first.title.trim();
                    }
                }
            }
        } finally {
            siteHolder.onDestroy();
        }
        return "其他";
    }

    /**
     * Backfill: favourites still sitting in "未分类" move into a group named
     * after their site's category ("其他" when the site is gone). Manually
     * created groups are left untouched.
     */
    public synchronized void autoClassifyUncategorized(Context context) {
        if (context == null) return;
        CollectionGroup uncategorized = getGroupByTitle("未分类");
        if (uncategorized == null) return;
        List<LocalCollection> pending = null;
        Map<Integer, Integer> nextIndexByGid = new HashMap<>();
        Map<String, CollectionGroup> favGroupCache = new HashMap<>();
        for (Pair<CollectionGroup, List<LocalCollection>> pair : getFavourites()) {
            if (pair == null || pair.first == null || pair.second == null) continue;
            nextIndexByGid.put(pair.first.gid, pair.second.size() + 1);
            if (pair.first.title != null) favGroupCache.put(pair.first.title.trim(), pair.first);
            if (pair.first.gid == uncategorized.gid) pending = pair.second;
        }
        if (pending == null || pending.isEmpty()) return;

        // Preload site group maps once instead of opening SiteHolder + deserializing all sites per item.
        Map<Integer, String> gidToCategory = new HashMap<>();
        Map<String, String> titleToCategory = new HashMap<>();
        SiteHolder siteHolder = new SiteHolder(context);
        try {
            for (Pair<SiteGroup, List<Site>> pair : siteHolder.getSites()) {
                if (pair == null || pair.first == null) continue;
                String gTitle = pair.first.title != null ? pair.first.title.trim() : "";
                if (gTitle.isEmpty() || "未分类".equals(gTitle)) continue;
                gidToCategory.put(pair.first.gid, gTitle);
                if (pair.second != null) {
                    for (Site s : pair.second) {
                        if (s != null && s.title != null && !titleToCategory.containsKey(s.title)) {
                            titleToCategory.put(s.title, gTitle);
                        }
                    }
                }
            }
        } finally {
            siteHolder.onDestroy();
        }

        beginTransaction();
        try {
            for (LocalCollection item : pending) {
                if (item == null) continue;
                String category = "其他";
                if (item.site != null) {
                    String byGid = gidToCategory.get(item.site.gid);
                    if (byGid != null) {
                        category = byGid;
                    } else if (item.site.title != null && titleToCategory.containsKey(item.site.title)) {
                        category = titleToCategory.get(item.site.title);
                    }
                }
                CollectionGroup target = favGroupCache.get(category);
                if (target == null) {
                    target = getOrCreateGroupByTitle(category);
                    if (target != null) favGroupCache.put(category, target);
                }
                if (target == null || target.gid == uncategorized.gid) continue;
                int next = nextIndexByGid.containsKey(target.gid)
                        ? nextIndexByGid.get(target.gid) : 1;
                item.gid = target.gid;
                item.index = next;
                nextIndexByGid.put(target.gid, next + 1);
                updateFavouriteIndex(item);
            }
            setTransactionSuccessful();
        } finally {
            endTransaction();
        }
    }

    public synchronized void clear() {
        dbHelper.delete(dbName, "", null);
    }

    public synchronized void clearGroups() {
        dbHelper.delete(groupDbName, "", null);
    }

    public boolean isFavourite(Collection item) {
        if (item == null) return false;
        List<String> args = new ArrayList<>(3);
        String where = buildKeyWhere(item, args);
        Cursor cursor = dbHelper.query("SELECT 1 FROM " + dbName + " WHERE " + where,
                args.toArray(new String[0]));
        if (cursor == null) return false;
        try {
            return cursor.moveToNext();
        } finally {
            cursor.close();
        }
    }

    public void onDestroy() {
        if (dbHelper != null) {
            dbHelper.close();
        }
    }

}
