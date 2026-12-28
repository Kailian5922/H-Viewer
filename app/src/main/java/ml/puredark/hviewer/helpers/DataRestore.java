package ml.puredark.hviewer.helpers;

import androidx.core.util.Pair;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.configs.Names;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Created by GKF on 2016/12/1.
 */

public class DataRestore {
    int sid;
    private SiteHolder siteHolder;

    public String DoRestore() {
        String settingRestore = SettingRestore();
        String siteRestore = SiteRestore();
        String favouriteRestore = FavouriteRestore();
        return settingRestore + "\n" + siteRestore + "\n" + favouriteRestore;
    }

    public String SettingRestore() {
        String json = FileHelper.readString(Names.settingname, DownloadManager.getDownloadPath(), Names.backupdirname);
        if (json == null || json.isEmpty()) {
            return "未在下载目录中找到设置备份";
        } else {
            try {
                Map<String, ?> entries = new Gson().fromJson(json, new TypeToken<Map<String, ?>>() {
                }.getType());
                if (entries == null) {
                    return "设置备份内容为空";
                }
                for (Map.Entry<String, ?> entry : entries.entrySet()) {
                    Object v = entry.getValue();
                    String key = entry.getKey();
                    if (v == null || key == null || key.equals(SettingFragment.KEY_PREF_DOWNLOAD_PATH)) {
                        continue;
                    }
                    // Gson 将 Map<String, ?> 中的数字解析为 Double，SharedPreferencesUtil 不处理 Double，需转为 Integer/Long
                    if (v instanceof Double) {
                        double d = (Double) v;
                        if (d == Math.floor(d) && !Double.isInfinite(d)) {
                            long l = (long) d;
                            if (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
                                v = (int) l;
                            } else {
                                v = l;
                            }
                        } else {
                            v = (float) d;
                        }
                    }
                    SharedPreferencesUtil.saveData(mContext, key, v);
                }
                return "设置还原成功";
            } catch (Exception e) {
                e.printStackTrace();
                return "设置还原失败: " + e.getMessage();
            }
        }
    }

    public String SiteRestore() {
        String json = FileHelper.readString(Names.sitename, DownloadManager.getDownloadPath(), Names.backupdirname);
        if (json == null || json.isEmpty()) {
            return "未在下载目录中找到站点备份";
        } else {
            siteHolder = new SiteHolder(mContext);
            try {
                List<Pair<SiteGroup, List<Site>>> siteGroups = new Gson().fromJson(
                        json, new TypeToken<List<Pair<SiteGroup, List<Site>>>>() {}.getType());
                if (siteGroups == null) {
                    return "站点备份内容为空";
                }
                for (int i = 0; i < siteGroups.size(); i++) {
                    Pair<SiteGroup, List<Site>> pair = siteGroups.get(i);
                    if (pair == null || pair.first == null) continue;
                    SiteGroup siteGroup = pair.first;
                    List<Site> sites = pair.second;
                    SiteGroup existSiteGroup = siteHolder.getGroupByTitle(siteGroup.title);
                    siteGroup.gid = (existSiteGroup == null)
                            ? siteHolder.addSiteGroup(siteGroup)
                            : existSiteGroup.gid;
                    if (sites == null) continue;
                    for (int j = 0; j < sites.size(); j++) {
                        Site site = sites.get(j);
                        if (site == null) continue;
                        site.gid = siteGroup.gid;
                        if (siteHolder.getSiteByTitle(site.title) == null) {
                            sid = siteHolder.addSite(site);
                            if (sid < 0) {
                                return "插入数据库失败";
                            }
                            site.sid = sid;
                            siteHolder.updateSiteIndex(site);
                        }
                    }
                }
                return "站点还原成功";
            } catch (Exception e) {
                e.printStackTrace();
                return "站点还原失败: " + e.getMessage();
            } finally {
                if (siteHolder != null) {
                    siteHolder.onDestroy();
                    siteHolder = null;
                }
            }
        }
    }

    public String FavouriteRestore() {
        String json = FileHelper.readString(Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname);
        if (json == null || json.isEmpty()) {
            return "未在下载目录中找到收藏夹备份";
        } else {
            FavouriteHolder holder = null;
            try {
                List<Pair<CollectionGroup, List<LocalCollection>>> favGroups =
                        new Gson().fromJson(json, new TypeToken<ArrayList<Pair<CollectionGroup, ArrayList<LocalCollection>>>>() {}.getType());
                if (favGroups == null) {
                    return "收藏夹备份内容为空";
                }
                holder = new FavouriteHolder(mContext);
                for (Pair<CollectionGroup, List<LocalCollection>> pair : favGroups) {
                    if (pair == null || pair.first == null) continue;
                    CollectionGroup group = holder.getGroupByTitle(pair.first.title);
                    if (group == null) {
                        group = pair.first;
                        group.gid = holder.addFavGroup(group);
                    }
                    if (pair.second == null) continue;
                    for (LocalCollection collection : pair.second) {
                        if (collection == null) continue;
                        collection.gid = group.gid;
                        holder.addFavourite(collection);
                    }
                }
                return "收藏夹还原成功";
            } catch (Exception e) {
                e.printStackTrace();
                return "收藏夹还原失败: " + e.getMessage();
            } finally {
                if (holder != null) holder.onDestroy();
            }
        }
    }
}
