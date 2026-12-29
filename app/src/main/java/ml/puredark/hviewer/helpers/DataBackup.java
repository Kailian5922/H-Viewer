package ml.puredark.hviewer.helpers;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.documentfile.provider.DocumentFile;
import androidx.core.util.Pair;

import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.configs.Names;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Created by GKF on 2016/12/1.
 */

public class DataBackup {

    public String DoBackup() {
        try {
            String settingBackup = SettingBackup();
            String siteBackup = SiteBackup();
            String favouriteBackup = FavouriteBackup();
            return settingBackup + " " + siteBackup + " " + favouriteBackup;
        } catch (Exception e) {
            e.printStackTrace();
            return "备份失败，请检查下载目录是否正确设置";
        }
    }

    public String SiteBackup() {
        DocumentFile file = FileHelper.createFileIfNotExist(Names.sitename, DownloadManager.getDownloadPath(), Names.backupdirname);
        if (file == null) {
            return "站点备份失败";
        }
        SiteHolder siteHolder = new SiteHolder(mContext);
        try {
            final List<Pair<SiteGroup, List<Site>>> siteGroups = siteHolder.getSites();
            String json = HViewerApplication.getGson().toJson(siteGroups);
            return FileHelper.writeString(json, file) ? "站点备份成功" : "站点备份失败";
        } finally {
            siteHolder.onDestroy();
        }
    }

    public String FavouriteBackup() {
        DocumentFile file = FileHelper.createFileIfNotExist(Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname);
        if (file == null) {
            return "收藏夹备份失败";
        }
        FavouriteHolder holder = new FavouriteHolder(mContext);
        try {
            String json = HViewerApplication.getGson().toJson(holder.getFavourites());
            return FileHelper.writeString(json, file) ? "收藏夹备份成功" : "收藏夹备份失败";
        } finally {
            holder.onDestroy();
        }
    }

    public String SettingBackup() {
        DocumentFile file = FileHelper.createFileIfNotExist(Names.settingname, DownloadManager.getDownloadPath(), Names.backupdirname);
        if (file == null) {
            return "设置备份失败";
        }

        SharedPreferences pref = mContext.getSharedPreferences(SharedPreferencesUtil.FILE_NAME, Context.MODE_PRIVATE);
        String json = HViewerApplication.getGson().toJson(pref.getAll());
        return FileHelper.writeString(json, file) ? "设置备份成功" : "设置备份失败";
    }

}
