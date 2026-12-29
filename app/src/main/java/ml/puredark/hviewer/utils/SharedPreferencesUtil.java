package ml.puredark.hviewer.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;

public class SharedPreferencesUtil {
    //存储的sharedpreferences文件名
    public static final String FILE_NAME = "cached_data";

    private static void putTypedData(Editor editor, String key, Object data) {
        if (data instanceof Integer) {
            editor.putInt(key, (Integer) data);
        } else if (data instanceof Boolean) {
            editor.putBoolean(key, (Boolean) data);
        } else if (data instanceof String) {
            editor.putString(key, (String) data);
        } else if (data instanceof Float) {
            editor.putFloat(key, (Float) data);
        } else if (data instanceof Long) {
            editor.putLong(key, (Long) data);
        }
    }

    /**
     * 保存数据到文件（异步刷盘，避免阻塞主线程）
     *
     * @param context
     * @param key
     * @param data
     */
    public static void saveData(Context context, String key, Object data) {
        if (context == null || key == null || data == null) return;
        SharedPreferences sharedPreferences = context
                .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE);
        Editor editor = sharedPreferences.edit();
        putTypedData(editor, key, data);
        editor.apply();
    }

    /**
     * 同步保存数据到文件（仅用于崩溃退出前等必须立即落盘的场景）
     */
    public static void saveDataSync(Context context, String key, Object data) {
        if (context == null || key == null || data == null) return;
        SharedPreferences sharedPreferences = context
                .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE);
        Editor editor = sharedPreferences.edit();
        putTypedData(editor, key, data);
        editor.commit();
    }

    /**
     * 从文件中删除数据
     *
     * @param context
     * @param key
     */
    public static void deleteData(Context context, String key) {
        if (context == null || key == null) return;
        SharedPreferences sharedPreferences = context
                .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE);
        sharedPreferences.edit().remove(key).apply();
    }

    /**
     * 从文件中读取数据
     *
     * @param context
     * @param key
     * @param defValue
     * @return
     */
    public static Object getData(Context context, String key, Object defValue) {
        if (defValue == null) return null;
        if (context == null || key == null) return defValue;
        SharedPreferences sharedPreferences = context.getSharedPreferences
                (FILE_NAME, Context.MODE_PRIVATE);

        //defValue为为默认值，如果当前获取不到数据就返回它
        if (defValue instanceof Integer) {
            return sharedPreferences.getInt(key, (Integer) defValue);
        } else if (defValue instanceof Boolean) {
            return sharedPreferences.getBoolean(key, (Boolean) defValue);
        } else if (defValue instanceof String) {
            return sharedPreferences.getString(key, (String) defValue);
        } else if (defValue instanceof Float) {
            return sharedPreferences.getFloat(key, (Float) defValue);
        } else if (defValue instanceof Long) {
            return sharedPreferences.getLong(key, (Long) defValue);
        }

        return null;
    }

    /**
     * 清空文件
     *
     * @param context
     */
    public static void clearData(Context context) {
        if (context == null) return;
        SharedPreferences sharedPreferences = context
                .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE);
        sharedPreferences.edit().clear().apply();
    }


}