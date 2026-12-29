package ml.puredark.hviewer.download;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.IBinder;
import androidx.documentfile.provider.DocumentFile;
import androidx.core.util.Pair;

import com.umeng.analytics.MobclickAgent;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.configs.Names;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.utils.SimpleFileUtil;

import static android.content.Context.BIND_AUTO_CREATE;
import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_DOWNLOADING;
import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_WAITING;

/**
 * Created by PureDark on 2016/8/15.
 */

public class DownloadManager {
    public final static String DEFAULT_PATH = Uri.encode(getAlbumStorageDir().getAbsolutePath());
    private static final Object TASKS_LOCK = new Object();
    private DownloadTaskHolder holder;
    private volatile DownloadService.DownloadBinder binder;
    private static List<DownloadTask> downloadingTasks;

    private ServiceConnection conn = new ServiceConnection() {
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (service instanceof DownloadService.DownloadBinder)
                binder = (DownloadService.DownloadBinder) service;
        }

        public void onServiceDisconnected(ComponentName name) {
            binder = null;
        }
    };

    public DownloadManager(Context context) {
        holder = new DownloadTaskHolder(context);
        context.bindService(new Intent(context, DownloadService.class), conn, BIND_AUTO_CREATE);
        new Thread(() -> {
            checkDownloadedTask();
            checkNoMediaFile();
        }).start();
    }

    public static File getAlbumStorageDir() {
        File file = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), Names.appdirname);
        return file;
    }

    private static String fallbackPath;

    // 分区存储下默认的 Pictures/H-Viewer 裸路径写不了（targetSdk 25，WRITE_EXTERNAL_STORAGE 已无法授权），
    // 回退到应用专属外部目录，无需权限即可写；用户用系统文档选的 content:// 目录不受影响
    private static String getFallbackPath() {
        if (fallbackPath == null) {
            File dir = HViewerApplication.mContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
            if (dir == null)
                dir = HViewerApplication.mContext.getFilesDir();
            File album = new File(dir, Names.appdirname);
            album.mkdirs();
            fallbackPath = Uri.encode(album.getAbsolutePath());
        }
        return fallbackPath;
    }

    public static String getDownloadPath() {
        String downloadPath = (String) SharedPreferencesUtil.getData(HViewerApplication.mContext, SettingFragment.KEY_PREF_DOWNLOAD_PATH, DEFAULT_PATH);
        if (downloadPath == null)
            downloadPath = DEFAULT_PATH;
        if (downloadPath.startsWith("content://"))
            return downloadPath;
        File dir = new File(Uri.decode(downloadPath));
        if (dir.isDirectory() && dir.canWrite())
            return downloadPath;
        if (!dir.exists() && dir.mkdirs())
            return downloadPath;
        return getFallbackPath();
    }

    public static String generateDirName(LocalCollection collection, int i) {
        final int limit = 255;
        String posfix = (i == 0) ? "" : "_" + i;
        String dirName = FileHelper.filenameFilter(collection.title + "_" + collection.site.title + "_" + collection.idCode + posfix);
        if (dirName.length() > limit) {
            dirName = FileHelper.filenameFilter(collection.title + posfix);
            if (dirName.length() > limit)
                dirName = dirName.substring(0, limit - 3 - posfix.length()) + "..." + posfix;
        }
        return dirName;
    }

    private List<DownloadTask> ensureTasksLoadedLocked() {
        if (downloadingTasks == null) {
            downloadingTasks = holder.getDownloadingTasksFromDB();
        }
        return downloadingTasks;
    }

    public synchronized void checkDownloadedTask() {
        synchronized (TASKS_LOCK) {
            List<DownloadTask> tasks = ensureTasksLoadedLocked();
            for (int i = 0; i < tasks.size(); i++) {
                DownloadTask task = tasks.get(i);
                if (task.status == DownloadTask.STATUS_COMPLETED) {
                    if (task.collection != null && task.collection.gid == -1) {
                        task.collection.gid = 0;
                        holder.updateDownloadTasks(task);
                    }
                    tasks.remove(i--);
                }
            }
        }
        holder.checkNoGroupDLItems();
    }

    private synchronized void checkNoMediaFile() {
        boolean nomedia = (boolean) SharedPreferencesUtil.getData(HViewerApplication.mContext, SettingFragment.KEY_PREF_DOWNLOAD_NOMEDIA, true);
        String path = Uri.decode(getDownloadPath());
        if (nomedia) {
            try {
                FileHelper.createFileIfNotExist(".nomedia", getDownloadPath());
            } catch (Exception e) {
                SimpleFileUtil.createIfNotExist(path + "/.nomedia");
            }
        } else {
            DocumentFile file = FileHelper.createDirIfNotExist(getDownloadPath());
            Logger.d("DownloadManager", "file:" + file + " file.getName:" + ((file != null) ? file.getName() : "null"));
            if (file == null || !file.exists()) {
                SimpleFileUtil.createDirIfNotExist(path);
            } else {
                Logger.d("DownloadManager", "file.exists():" + file.exists());
            }
        }
    }

    public boolean isDownloading() {
        DownloadService.DownloadBinder b = binder;
        return b != null && b.getCurrTask() != null && b.getCurrTask().status == DownloadTask.STATUS_GETTING;
    }

    public List<DownloadTask> getDownloadingTasks() {
        synchronized (TASKS_LOCK) {
            return new ArrayList<>(ensureTasksLoadedLocked());
        }
    }

    public List<Pair<CollectionGroup, List<DownloadTask>>> getDownloadedTasks() {
        return holder.getDownloadedTasksFromDB();
    }

    public boolean createDownloadTask(LocalCollection collection) {
        return createDownloadTask(collection, DownloadTask.DOWNLOAD_ALL);
    }

    public boolean createDownloadTask(LocalCollection collection, int downloadMode) {
        if (collection == null || binder == null) {
            return false;
        }
        String dirName = generateDirName(collection, 0);
        String path = getDownloadPath() + "/" + Uri.encode(dirName);
        Calendar calendar = Calendar.getInstance();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US);
        collection.datetime = dateFormat.format(calendar.getTime());
        // -1 标明为下载中item
        collection.gid = -1;
        int nextId;
        synchronized (TASKS_LOCK) {
            nextId = ensureTasksLoadedLocked().size() + 1;
        }
        DownloadTask task = new DownloadTask(nextId, collection, path);
        task.downloadMode = downloadMode;
        int i = 2;
        while (FileHelper.isFileExist(dirName, getDownloadPath())) {
            dirName = generateDirName(collection, i++);
        }
        DocumentFile dir = FileHelper.createDirIfNotExist(getDownloadPath(), dirName);
        if (dir == null) {
            holder.deleteDownloadTask(task);
            return false;
        }
        dirName = dir.getName();
        path = getDownloadPath() + "/" + Uri.encode(dirName);
        task.path = path;
        holder.addDownloadTask(task);
        synchronized (TASKS_LOCK) {
            ensureTasksLoadedLocked().add(task);
        }
        // 统计添加下载次数
        MobclickAgent.onEvent(HViewerApplication.mContext, "DownloadTaskCreated");
        if (!isDownloading())
            startDownload(task);
        return true;
    }

    public void saveDownloadingTasks() {
        List<DownloadTask> snapshot;
        synchronized (TASKS_LOCK) {
            if (downloadingTasks == null)
                return;
            snapshot = new ArrayList<>(downloadingTasks);
        }
        for (DownloadTask item : snapshot) {
            holder.updateDownloadTasks(item);
        }
    }

    public void setAllPaused() {
        synchronized (TASKS_LOCK) {
            if (downloadingTasks == null)
                return;
            for (DownloadTask task : downloadingTasks) {
                if (task.status == DownloadTask.STATUS_GETTING) {
                    task.status = DownloadTask.STATUS_PAUSED;
                }
                if (task.collection != null && task.collection.pictures != null) {
                    for (Picture picture : task.collection.pictures) {
                        if (picture.status == STATUS_DOWNLOADING) {
                            picture.status = STATUS_WAITING;
                        }
                    }
                }
                if (task.collection != null && task.collection.videos != null) {
                    for (Video video : task.collection.videos) {
                        if (video.status == STATUS_DOWNLOADING) {
                            video.status = STATUS_WAITING;
                        }
                    }
                }
            }
        }
    }

    public void startDownload(DownloadTask task) {
        DownloadService.DownloadBinder b = binder;
        if (b != null) b.start(task);
    }

    public void restartDownload(DownloadTask task) {
        DownloadService.DownloadBinder b = binder;
        if (b != null) b.restart(task);
    }

    public void pauseDownload() {
        DownloadService.DownloadBinder b = binder;
        if (b != null) b.pause();
    }

    public void deleteDownloadTask(DownloadTask downloadTask) {
        if (downloadTask == null) return;
        holder.deleteDownloadTask(downloadTask);
        synchronized (TASKS_LOCK) {
            if (downloadingTasks != null) {
                downloadingTasks.remove(downloadTask);
            }
        }
        DownloadService.DownloadBinder b = binder;
        if (b != null && b.getCurrTask() == downloadTask)
            b.stop();
    }

    public void unbindService(Context context) {
        try {
            context.unbindService(conn);
        } catch (Exception e) {
        }
    }

}
