package ml.puredark.hviewer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.core.util.Pair;

import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.download.DownloadService;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.ui.compose.DownloadComposeHost;

public class DownloadActivity extends BaseActivity {

    private DownloadManager manager;
    private DownloadReceiver receiver;
    private DownloadTaskHolder holder;
    private DownloadComposeHost.Controller composeController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        receiver = new MyDownloadReceiver();
        setDownloadReceiver(receiver);

        reportShortcutUsed(this, "scdownload");

        Intent intent = getIntent();
        if (intent != null) {
            Logger.d("ShortcutTest", "DownloadActivity");
            Logger.d("ShortcutTest", intent.toString());
            String action = intent.getAction();
            if (HViewerApplication.INTENT_SHORTCUT.equals(action) && LockActivity.isSetLockMethod(this)) {
                Intent lockIntent = new Intent(DownloadActivity.this, LockActivity.class);
                lockIntent.setAction(HViewerApplication.INTENT_FROM_DOWNLOAD);
                startActivity(lockIntent);
                finish();
                return;
            }
        }

        manager = new DownloadManager(this);
        holder = new DownloadTaskHolder(this);
        composeController = new DownloadComposeHost.Controller(this);
        composeController.attach(new DownloadComposeHost.Callbacks() {
            @Override
            public void onDownloadingClick(DownloadTask task) {
                if (task.status == DownloadTask.STATUS_GETTING) {
                    manager.pauseDownload();
                } else if (task.status == DownloadTask.STATUS_IN_QUEUE) {
                    task.status = DownloadTask.STATUS_PAUSED;
                } else if (task.status == DownloadTask.STATUS_PAUSED) {
                    task.status = DownloadTask.STATUS_IN_QUEUE;
                    if (!manager.isDownloading())
                        startNextTaskInQueue();
                }
                composeController.bumpProgress();
            }

            @Override
            public void onDownloadingRestart(DownloadTask task) {
                manager.restartDownload(task);
                composeController.bumpProgress();
            }

            @Override
            public void onDeleteTask(DownloadTask task, boolean deleteLocalFiles) {
                manager.deleteDownloadTask(task);
                if (deleteLocalFiles && task.path != null && task.path.contains("/")) {
                    String rootPath = task.path.substring(0, task.path.lastIndexOf("/"));
                    String dirName = task.path.substring(task.path.lastIndexOf("/") + 1);
                    FileHelper.deleteFile(dirName, rootPath);
                }
                new Thread(DownloadActivity.this::distinguishDownloadTasks).start();
            }

            @Override
            public void onOpenTask(DownloadTask task) {
                HViewerApplication.temp = task;
                startActivity(new Intent(DownloadActivity.this, DownloadTaskActivity.class));
            }

            @Override
            public void onAddGroup(String title) {
                CollectionGroup group = new CollectionGroup(0, title);
                int gid = holder.addDlGroup(group);
                group.gid = gid;
                group.index = gid;
                holder.updateDlGroupIndex(group);
                new Thread(DownloadActivity.this::distinguishDownloadTasks).start();
            }

            @Override
            public void onRenameGroup(CollectionGroup group, String newTitle) {
                group.title = newTitle;
                holder.updateDlGroup(group);
                new Thread(DownloadActivity.this::distinguishDownloadTasks).start();
            }

            @Override
            public void onDeleteGroup(CollectionGroup group) {
                holder.deleteDlGroup(group);
                new Thread(DownloadActivity.this::distinguishDownloadTasks).start();
            }
        });

        new Thread(this::distinguishDownloadTasks).start();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (manager != null) {
            new Thread(this::distinguishDownloadTasks).start();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            if (manager != null) {
                manager.unbindService(this);
            }
        } catch (Exception ignored) {
        }
    }

    private synchronized void distinguishDownloadTasks() {
        manager.checkDownloadedTask();
        final List<DownloadTask> downloadingTasks = manager.getDownloadingTasks();
        final List<Pair<CollectionGroup, List<DownloadTask>>> downloadedTasks = manager.getDownloadedTasks();
        runOnUiThread(() -> {
            if (composeController != null) {
                composeController.updateDownloading(downloadingTasks);
                composeController.updateDownloaded(downloadedTasks);
            }
        });
    }

    private void startNextTaskInQueue() {
        List<DownloadTask> downloadingTasks = manager.getDownloadingTasks();
        for (DownloadTask task : downloadingTasks) {
            if (task.status == DownloadTask.STATUS_IN_QUEUE) {
                manager.startDownload(task);
                break;
            }
        }
    }

    public class MyDownloadReceiver extends DownloadReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (DownloadService.ON_START.equals(action) || DownloadService.ON_PROGRESS.equals(action)) {
                if (composeController != null) composeController.bumpProgress();
            } else if (DownloadService.ON_PAUSE.equals(action)) {
                startNextTaskInQueue();
            } else if (DownloadService.ON_FAILURE.equals(action)) {
                String message = intent.getStringExtra("message");
                message = ("".equals(message) || message == null) ? "下载失败，请重试" : message;
                showSnackBar(message);
                if (composeController != null) composeController.bumpProgress();
            } else if (DownloadService.ON_COMPLETE.equals(action)) {
                showSnackBar("任务下载成功");
                new Thread(DownloadActivity.this::distinguishDownloadTasks).start();
                startNextTaskInQueue();
            }
            Log.d("MyDownloadReceiver", String.valueOf(action));
        }
    }
}
