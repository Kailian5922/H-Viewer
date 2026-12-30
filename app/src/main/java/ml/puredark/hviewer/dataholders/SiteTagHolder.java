package ml.puredark.hviewer.dataholders;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.List;

import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.helpers.AppLog;

/**
 * Created by PureDark on 2016/10/12.
 */

public class SiteTagHolder extends AbstractTagHolder {
    private final static String dbName = "siteTags";
    private DBHelper dbHelper;

    public SiteTagHolder(Context context) {
        dbHelper = new DBHelper();
        dbHelper.open(context);
    }

    @Override
    public synchronized void addTag(int sid, Tag item) {
        if (item == null || TextUtils.isEmpty(item.title)) return;
        ContentValues contentValues = new ContentValues();
        contentValues.put("sid", sid);
        contentValues.put("title", item.title);
        contentValues.put("url", item.url);
        dbHelper.insertWithOnConflict(dbName, contentValues, SQLiteDatabase.CONFLICT_IGNORE);
    }

    public synchronized void addTags(int sid, List<Tag> tags) {
        if (tags == null || tags.isEmpty()) return;
        dbHelper.beginTransaction();
        try {
            ContentValues contentValues = new ContentValues();
            for (Tag item : tags) {
                if (item == null || TextUtils.isEmpty(item.title)) continue;
                contentValues.clear();
                contentValues.put("sid", sid);
                contentValues.put("title", item.title);
                contentValues.put("url", item.url);
                dbHelper.insertWithOnConflict(dbName, contentValues, SQLiteDatabase.CONFLICT_IGNORE);
            }
            dbHelper.setTransactionSuccessful();
        } finally {
            dbHelper.endTransaction();
        }
    }

    @Override
    public synchronized void clear(int sid) {
        dbHelper.delete(dbName, "`sid` = ?", new String[]{String.valueOf(sid)});
    }

    @Override
    public synchronized void deleteTag(int sid, Tag item) {
        if (item == null || item.title == null) return;
        dbHelper.delete(dbName, "`sid` = ? AND `title` = ?",
                new String[]{String.valueOf(sid), item.title});
    }

    @Override
    public List<Tag> getTags(int sid) {
        return getRandomTags(sid, 30);
    }

    public List<Tag> getRandomTags(int sid, int limit) {
        List<Tag> tags = new ArrayList<>();

        Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " WHERE `sid` = ? ORDER BY RANDOM() LIMIT ?",
                String.valueOf(sid), String.valueOf(limit));
        if (cursor == null) return tags;
        try {
            while (cursor.moveToNext()) {
                String title = cursor.getString(1);
                String url = cursor.getString(2);
                Tag tag = new Tag(tags.size() + 1, title);
                tag.url = TextUtils.isEmpty(url) ? null : url;
                tags.add(tag);
            }
        } finally {
            cursor.close();
        }

        return tags;
    }

    @Override
    public boolean tagExist(int sid, Tag item) {
        if (item == null || item.title == null) return false;
        Cursor cursor = null;
        try {
            cursor = dbHelper.query("SELECT 1 FROM " + dbName + " WHERE `sid` = ? AND `title` = ?",
                    String.valueOf(sid), item.title);
            return cursor != null && cursor.moveToNext();
        } catch (Exception e) {
            AppLog.error("SiteTagHolder", "tagExist", e);
            return true;
        } finally {
            if (cursor != null)
                cursor.close();
        }
    }

    public void onDestroy() {
        if (dbHelper != null) {
            dbHelper.close();
        }
    }

}
