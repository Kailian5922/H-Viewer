package ml.puredark.hviewer.dataholders;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.LocalCollection;

/**
 * Created by PureDark on 2016/8/12.
 */

public class HistoryHolder {
    private final static String dbName = "histories";
    private DBHelper dbHelper;

    public HistoryHolder(Context context) {
        dbHelper = new DBHelper();
        dbHelper.open(context);
    }

    private static Gson gson() {
        return HViewerApplication.getGson();
    }

    public synchronized void addHistory(LocalCollection item) {
        if (item == null) return;
        deleteHistory(item);
        ContentValues contentValues = new ContentValues();
        contentValues.put("idCode", item.idCode);
        contentValues.put("title", item.title);
        contentValues.put("referer", item.referer);
        contentValues.put("json", gson().toJson(item));
        dbHelper.insert(dbName, contentValues);
        trimHistory();
    }

    public synchronized void clear() {
        dbHelper.delete(dbName, "", null);
    }

    public synchronized void deleteHistory(Collection item) {
        if (item == null) return;
        List<String> args = new ArrayList<>(3);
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
        dbHelper.delete(dbName, where.toString(), args.toArray(new String[0]));
    }

    public synchronized void trimHistory() {
        dbHelper.nonQuery("DELETE FROM " + dbName + " WHERE `hid` NOT IN (SELECT `hid` FROM " + dbName + " ORDER BY `hid` DESC LIMIT 0, 20)");
    }

    public List<Collection> getHistories() {
        List<Collection> histories = new ArrayList<>();

        Cursor cursor = dbHelper.query("SELECT * FROM " + dbName + " ORDER BY `hid` DESC");
        if (cursor == null) return histories;
        try {
            Gson gson = gson();
            int i = cursor.getColumnIndex("json");
            while (cursor.moveToNext()) {
                int id = cursor.getInt(0);
                if (i >= 0) {
                    String json = cursor.getString(i);
                    Collection collection = (json != null) ? gson.fromJson(json, LocalCollection.class) : null;
                    if (collection != null) {
                        collection.cid = id;
                        histories.add(collection);
                    }
                }
            }
        } finally {
            cursor.close();
        }

        return histories;
    }

    public void onDestroy() {
        if (dbHelper != null) {
            dbHelper.close();
        }
    }
}
