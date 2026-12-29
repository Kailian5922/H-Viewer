package ml.puredark.hviewer.dataholders;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import androidx.documentfile.provider.DocumentFile;
import androidx.core.util.Pair;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.helpers.FileHelper;

import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_DOWNLOADING;
import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_WAITING;

/**
 * Created by PureDark on 2016/8/12.
 */

public class DownloadTaskHolder {
    private final static String dbName = "downloads";
    private final static String groupDbName = "dlGroups";
    private DBHelper dbHelper;

    public DownloadTaskHolder(Context context) {
        dbHelper = new DBHelper();
        dbHelper.open(context);
        checkNoGroupDLItems();
    }

    private static Gson gson() {
        return HViewerApplication.getGson();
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
        where.append(" AND ");
        if (item.referer == null) {
            where.append("`referer` IS NULL");
        } else {
            where.append("`referer` = ?");
            args.add(item.referer);
        }
        return where.toString();
    }

    public synchronized void updateDownloadTasks(DownloadTask item) {
        if (item == null || item.collection == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("idCode", item.collection.idCode);
        contentValues.put("title", item.collection.title);
        contentValues.put("referer", item.collection.referer);
        contentValues.put("json", gson().toJson(item));
        contentValues.put("gid", item.collection.gid);
        dbHelper.update(dbName, contentValues, "did = ?",
                new String[]{item.did + ""});
    }

    public synchronized int addDlGroup(CollectionGroup item) {
        if (item == null) return 0;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`index`", item.index);
        return (int) dbHelper.insert(groupDbName, contentValues);
    }

    public int addDownloadTask(DownloadTask item) {
        if (item == null || item.collection == null) return -1;
        ContentValues contentValues = new ContentValues();
        contentValues.put("idCode", item.collection.idCode);
        contentValues.put("title", item.collection.title);
        contentValues.put("referer", item.collection.referer);
        contentValues.put("json", gson().toJson(item));
        contentValues.put("`gid`", item.collection.gid);
        int newId = (int) dbHelper.insert(dbName, contentValues);
        item.did = newId;
        return newId;
    }

    public synchronized void deleteDlGroup(CollectionGroup item) {
        if (item == null) return;
        dbHelper.delete(groupDbName, "`gid` = ?",
                new String[]{item.gid + ""});
        dbHelper.delete(dbName, "`gid` = ?",
                new String[]{item.gid + ""});
    }

    public void deleteDownloadTask(DownloadTask item) {
        if (item == null) return;
        dbHelper.delete(dbName, "`did` = ?",
                new String[]{item.did + ""});
    }

    public synchronized void updateDlGroup(CollectionGroup item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`title`", item.title);
        contentValues.put("`index`", item.index);
        dbHelper.update(groupDbName, contentValues, "gid = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void updateDlGroupIndex(CollectionGroup item) {
        if (item == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`index`", item.index);
        dbHelper.update(groupDbName, contentValues, "gid = ?",
                new String[]{item.gid + ""});
    }

    public synchronized void updateDownloadItemIndex(DownloadTask item) {
        if (item == null || item.collection == null) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("`gid`", item.collection.gid);
        contentValues.put("`index`", item.collection.index);
        dbHelper.update(dbName, contentValues, "did = ?",
                new String[]{item.did + ""});
    }

    public synchronized int getMaxTaskId() {
        Cursor cursor = dbHelper.query("SELECT MAX(`did`) AS `maxid` FROM " + dbName);
        if (cursor == null) return 0;
        try {
            return (cursor.moveToNext()) ? cursor.getInt(0) : 0;
        } finally {
            cursor.close();
        }
    }

    public synchronized List<DownloadTask> getDownloadingTasksFromDB() {
        List<DownloadTask> downloadingTasks = new ArrayList<>();
        Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " WHERE `gid` = -1 ORDER BY `did` DESC");
        if (cursor == null) return downloadingTasks;
        try {
            Gson gson = gson();
            int j = cursor.getColumnIndex("json");
            while (cursor.moveToNext()) {
                if (j >= 0) {
                    try {
                        int id = cursor.getInt(0);
                        String json = cursor.getString(j);
                        DownloadTask downloadTask = (json != null) ? gson.fromJson(json, DownloadTask.class) : null;
                        if (downloadTask != null) {
                            downloadTask.did = id;
                            downloadingTasks.add(downloadTask);
                        }
                    } catch (Exception e) {
                        continue;
                    }
                }
            }
        } finally {
            cursor.close();
        }

        return downloadingTasks;
    }

    public synchronized List<Pair<CollectionGroup, List<DownloadTask>>> getDownloadedTasksFromDB() {
        List<Pair<CollectionGroup, List<DownloadTask>>> dlGroups = new ArrayList<>();

        Cursor groupCursor = dbHelper.query("SELECT * FROM " + groupDbName + " ORDER BY `index` ASC");
        if (groupCursor == null) return dlGroups;

        try {
            Gson gson = gson();
            int i = groupCursor.getColumnIndex("title");
            while (groupCursor.moveToNext()) {
                if (i >= 0) {
                    int gid = groupCursor.getInt(0);
                    String title = groupCursor.getString(i);
                    CollectionGroup group = new CollectionGroup(gid, title);
                    List<DownloadTask> downloadTasks = new ArrayList<>();
                    Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " WHERE `gid` = ? ORDER BY `index` ASC",
                            String.valueOf(group.gid));
                    if (cursor != null) {
                        try {
                            int j = cursor.getColumnIndex("json");
                            while (cursor.moveToNext()) {
                                try {
                                    int id = cursor.getInt(0);
                                    if (j >= 0) {
                                        String json = cursor.getString(j);
                                        DownloadTask downloadTask = (json != null) ? gson.fromJson(json, DownloadTask.class) : null;
                                        if (downloadTask != null) {
                                            downloadTask.did = id;
                                            if (downloadTask.collection != null) {
                                                downloadTask.collection.gid = group.gid;
                                            }
                                            downloadTasks.add(downloadTask);
                                        }
                                    }
                                } catch (Exception e) {
                                    continue;
                                }
                            }
                        } finally {
                            cursor.close();
                        }
                    }
                    dlGroups.add(new Pair<>(group, downloadTasks));
                }
            }
        } finally {
            groupCursor.close();
        }

        return dlGroups;
    }

    public synchronized int scanPathForDownloadTask(String rootPath, String... subDirs) {
        try {
            DocumentFile root = FileHelper.getDirDocument(rootPath, subDirs);
            if (root == null) return -1;
            DocumentFile[] dirs = root.listFiles();
            if (dirs == null) return 0;
            int count = 0;
            Gson gson = gson();
            dbHelper.beginTransaction();
            try {
                for (DocumentFile dir : dirs) {
                    if (dir != null && dir.isDirectory()) {
                        DocumentFile file = dir.findFile("detail.txt");
                        if (file != null && file.isFile() && file.exists() && file.canRead()) {
                            String detail = FileHelper.readString(file);
                            DownloadTask task = (detail != null) ? gson.fromJson(detail, DownloadTask.class) : null;
                            if (task != null && task.collection != null) {
                                task.status = DownloadTask.STATUS_COMPLETED;
                                task.collection.gid = 0;
                                if (!isInList(task)) {
                                    count++;
                                    addDownloadTask(task);
                                }
                            }
                        }
                    }
                }
                checkNoGroupDLItems();
                dbHelper.setTransactionSuccessful();
            } finally {
                dbHelper.endTransaction();
            }
            return count;
        } catch (Exception e) {
            e.printStackTrace();
            return -1;
        }
    }

    public boolean isInList(DownloadTask item) {
        if (item == null || item.collection == null) return false;
        List<String> args = new ArrayList<>(3);
        String where = buildKeyWhere(item.collection, args);
        Cursor cursor = dbHelper.query("SELECT 1 FROM " + dbName + " WHERE " + where,
                args.toArray(new String[0]));
        if (cursor == null) return false;
        try {
            return cursor.moveToNext();
        } finally {
            cursor.close();
        }
    }

    public void checkNoGroupDLItems() {
        // 检测是否有gid为0，无法显示的下载记录，如有则全部添加到新建的“未分类”组别中
        Cursor cursor = dbHelper.query("SELECT 1 FROM " + dbName + " WHERE `gid` = 0");
        if (cursor == null) return;
        try {
            if (cursor.moveToNext()) {
                CollectionGroup group = getGroupByTitle("未分类");
                int gid = (group != null) ? group.gid : addDlGroup(new CollectionGroup(0, "未分类"));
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

    public void onDestroy() {
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
