package ml.puredark.hviewer.dataholders;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import androidx.core.util.Pair;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;

/**
 * Created by PureDark on 2016/8/12.
 */

public class SiteHolder {
    private final static String dbName = "sites";
    private final static String groupDbName = "siteGroups";
    private DBHelper dbHelper;

    public SiteHolder(Context context) {
        dbHelper = new DBHelper();
        dbHelper.open(context);
        checkNoGroupSites();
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

    public synchronized int addSiteGroup(SiteGroup item) {
        if (item == null) return 0;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`index`", item.index);
        return (int) dbHelper.insert(groupDbName, contentValues);
    }

    public synchronized int addSite(Site item) {
        if (item == null) return -1;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`indexUrl`", item.indexUrl);
        contentValues.put("`galleryUrl`", item.galleryUrl);
        contentValues.put("`index`", item.index);
        contentValues.put("`gid`", item.gid);
        contentValues.put("`json`", gson().toJson(item));
        return (int) dbHelper.insert(dbName, contentValues);
    }

    public synchronized void deleteSiteGroup(SiteGroup item) {
        if (item == null) return;
        dbHelper.delete(groupDbName, "`gid` = ?",
                new String[]{item.gid + ""});
        dbHelper.delete(dbName, "`gid` = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void deleteSite(Site item) {
        if (item == null) return;
        dbHelper.delete(dbName, "`sid` = ?",
                new String[]{item.sid + ""});
    }

    public synchronized void updateSiteGroup(SiteGroup item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`index`", item.index);
        dbHelper.update(groupDbName, contentValues, "gid = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void updateSite(Site item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`indexUrl`", item.indexUrl);
        contentValues.put("`galleryUrl`", item.galleryUrl);
        contentValues.put("`index`", item.index);
        contentValues.put("`gid`", item.gid);
        contentValues.put("`json`", gson().toJson(item));
        dbHelper.update(dbName, contentValues, "sid = ?",
                new String[]{item.sid + ""});
    }

    public synchronized void updateSiteGroupIndex(SiteGroup item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`index`", item.index);
        dbHelper.update(groupDbName, contentValues, "gid = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void updateSiteIndex(Site item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`index`", item.index);
        if (item.gid > 0) {
            contentValues.put("`gid`", item.gid);
        }
        dbHelper.update(dbName, contentValues, "sid = ?",
                new String[]{item.sid + ""});
    }

    public int getMaxGroupId() {
        Cursor cursor = dbHelper.query("SELECT MAX(`gid`) AS `maxid` FROM " + groupDbName);
        if (cursor == null) return 0;
        try {
            return (cursor.moveToNext()) ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    public int getMaxSiteId() {
        Cursor cursor = dbHelper.query("SELECT MAX(`sid`) AS `maxid` FROM " + dbName);
        if (cursor == null) return 0;
        try {
            return (cursor.moveToNext()) ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    public List<Pair<SiteGroup, List<Site>>> getSites() {
        List<Pair<SiteGroup, List<Site>>> siteGroups = new ArrayList<>();

        Cursor groupCursor = dbHelper.query("SELECT * FROM " + groupDbName + " ORDER BY `index` ASC, `gid` ASC");
        if (groupCursor == null) return siteGroups;

        try {
            Gson gson = gson();
            int groupTitleCol = groupCursor.getColumnIndex("title");
            int groupIdxCol = groupCursor.getColumnIndex("index");
            while (groupCursor.moveToNext()) {
                int gid = groupCursor.getInt(0);
                if (groupTitleCol >= 0) {
                    String title = groupCursor.getString(groupTitleCol);
                    SiteGroup group = new SiteGroup(gid, title);
                    if (groupIdxCol >= 0) {
                        group.index = groupCursor.getInt(groupIdxCol);
                    }

                    List<Site> sites = new ArrayList<>();
                    Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " WHERE `gid` = ? ORDER BY `index` ASC, `sid` ASC",
                            String.valueOf(gid));
                    if (cursor != null) {
                        try {
                            int j = cursor.getColumnIndex("json");
                            int siteIdxCol = cursor.getColumnIndex("index");
                            while (cursor.moveToNext()) {
                                int id = cursor.getInt(0);
                                if (j >= 0) {
                                    String json = cursor.getString(j);
                                    Site site = (json != null) ? gson.fromJson(json, Site.class) : null;
                                    if (site != null) {
                                        site.sid = id;
                                        site.gid = gid;
                                        if (siteIdxCol >= 0) {
                                            site.index = cursor.getInt(siteIdxCol);
                                        }
                                        ml.puredark.hviewer.http.ImageHeaderRegistry.register(site);
                                        sites.add(site);
                                    }
                                }
                            }
                        } finally {
                            cursor.close();
                        }
                    }
                    siteGroups.add(new Pair<>(group, sites));
                }
            }
        } finally {
            groupCursor.close();
        }

        return siteGroups;
    }

    public List<SiteGroup> getGroups() {
        List<SiteGroup> siteGroups = new ArrayList<>();

        Cursor groupCursor = dbHelper.query("SELECT * FROM " + groupDbName + " ORDER BY `index` ASC, `gid` ASC");
        if (groupCursor == null) return siteGroups;

        try {
            int i = groupCursor.getColumnIndex("title");
            int idxCol = groupCursor.getColumnIndex("index");
            while (groupCursor.moveToNext()) {
                int gid = groupCursor.getInt(0);
                if (i >= 0) {
                    String title = groupCursor.getString(i);
                    SiteGroup group = new SiteGroup(gid, title);
                    if (idxCol >= 0) {
                        group.index = groupCursor.getInt(idxCol);
                    }
                    siteGroups.add(group);
                }
            }
        } finally {
            groupCursor.close();
        }

        return siteGroups;
    }

    public void checkNoGroupSites() {
        // 检测是否有gid为0，无法显示的站点，如有则全部添加到新建的“未分类”组别中
        Cursor cursor = dbHelper.query("SELECT 1 FROM " + dbName + " WHERE `gid` = 0");
        if (cursor == null) return;
        try {
            if (cursor.moveToNext()) {
                SiteGroup group = getGroupByTitle("未分类");
                int gid = (group != null) ? group.gid : addSiteGroup(new SiteGroup(0, "未分类"));
                dbHelper.nonQuery("UPDATE " + dbName + " SET `gid` = ? WHERE `gid` = 0", String.valueOf(gid));
            }
        } finally {
            cursor.close();
        }
    }

    public SiteGroup getGroupByTitle(String title) {
        if (title == null) return null;
        Cursor cursor = dbHelper.query("SELECT * FROM " + groupDbName + " WHERE `title` = ? ORDER BY `index` ASC, `gid` ASC LIMIT 1", title);
        if (cursor == null) return null;
        try {
            if (cursor.moveToNext()) {
                int gid = cursor.getInt(0);
                SiteGroup group = new SiteGroup(gid, title);
                int idxCol = cursor.getColumnIndex("index");
                if (idxCol >= 0) {
                    group.index = cursor.getInt(idxCol);
                }
                return group;
            }
            return null;
        } finally {
            cursor.close();
        }
    }

    public SiteGroup getGroupById(int gid) {
        Cursor cursor = dbHelper.query("SELECT * FROM " + groupDbName + " WHERE `gid` = ? ORDER BY `index` ASC, `gid` ASC LIMIT 1",
                String.valueOf(gid));
        if (cursor == null) return null;
        try {
            if (cursor.moveToNext()) {
                String title = cursor.getString(1);
                SiteGroup group = new SiteGroup(gid, title);
                int idxCol = cursor.getColumnIndex("index");
                if (idxCol >= 0) {
                    group.index = cursor.getInt(idxCol);
                }
                return group;
            }
            return null;
        } finally {
            cursor.close();
        }
    }

    // 删除同名的其他副本，只保留 keepSid（导入覆盖时清理历史堆积）
    public synchronized void deleteDuplicateSites(String title, int keepSid) {
        if (title == null) return;
        dbHelper.delete(dbName, "`title` = ? AND `sid` != ?",
                new String[]{title, keepSid + ""});
    }

    public Site getSiteByTitle(String title) {
        if (title == null) return null;
        Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " WHERE `title` = ? ORDER BY `index` ASC, `sid` ASC LIMIT 1", title);
        if (cursor == null) return null;
        try {
            if (cursor.moveToNext()) {
                int j = cursor.getColumnIndex("json");
                int gidCol = cursor.getColumnIndex("gid");
                int idxCol = cursor.getColumnIndex("index");
                int id = cursor.getInt(0);
                if (j >= 0) {
                    String json = cursor.getString(j);
                    Site site = (json != null) ? gson().fromJson(json, Site.class) : null;
                    if (site != null) {
                        site.sid = id;
                        if (gidCol >= 0) site.gid = cursor.getInt(gidCol);
                        if (idxCol >= 0) site.index = cursor.getInt(idxCol);
                    }
                    return site;
                }
            }
            return null;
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
