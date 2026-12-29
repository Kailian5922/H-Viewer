package ml.puredark.hviewer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.core.util.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private boolean skipNextResumeReload = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        receiver = new MyDownloadReceiver();
        setDownloadReceiver(receiver);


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
                    dbExecutor.execute(() -> {
                        if (holder != null) holder.updateDownloadTasks(task);
                    });
                } else if (task.status == DownloadTask.STATUS_PAUSED) {
                    task.status = DownloadTask.STATUS_IN_QUEUE;
                    try {
                        if (!manager.isDownloading())
                            startNextTaskInQueue();
                    } catch (Throwable ignored) {
                        startNextTaskInQueue();
                    }
                }
                composeController.bumpImmediate();
            }

            @Override
            public void onDownloadingRestart(DownloadTask task) {
                manager.restartDownload(task);
                composeController.bumpImmediate();
            }

            @Override
            public void onDeleteTask(DownloadTask task, boolean deleteLocalFiles) {
                dbExecutor.execute(() -> {
                    manager.deleteDownloadTask(task);
                    if (deleteLocalFiles && task.path != null && task.path.contains("/")) {
                        int slash = task.path.lastIndexOf("/");
                        String rootPath = task.path.substring(0, slash);
                        String dirName = task.path.substring(slash + 1);
                        FileHelper.deleteFile(dirName, rootPath);
                    }
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onOpenTask(DownloadTask task) {
                HViewerApplication.temp = task;
                startActivity(new Intent(DownloadActivity.this, DownloadTaskActivity.class));
            }

            @Override
            public void onAddGroup(String title) {
                dbExecutor.execute(() -> {
                    if (holder == null) return;
                    CollectionGroup group = new CollectionGroup(0, title);
                    int gid = holder.addDlGroup(group);
                    group.gid = gid;
                    group.index = gid;
                    holder.updateDlGroupIndex(group);
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onRenameGroup(CollectionGroup group, String newTitle) {
                dbExecutor.execute(() -> {
                    if (holder == null) return;
                    group.title = newTitle;
                    holder.updateDlGroup(group);
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onDeleteGroup(CollectionGroup group) {
                dbExecutor.execute(() -> {
                    if (holder == null) return;
                    holder.deleteDlGroup(group);
                    distinguishDownloadTasks();
                });
            }
        });

        skipNextResumeReload = true;
        dbExecutor.execute(this::distinguishDownloadTasks);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (skipNextResumeReload) {
            skipNextResumeReload = false;
            return;
        }
        if (manager != null && !dbExecutor.isShutdown()) {
            dbExecutor.execute(this::distinguishDownloadTasks);
        }
    }

    @Override
    public void onDestroy() {
        if (composeController != null) {
            composeController.destroy();
        }
        try {
            if (manager != null) {
                manager.unbindService(this);
            }
        } catch (Exception ignored) {
        }
        if (!dbExecutor.isShutdown()) {
            final DownloadTaskHolder holderToClose = holder;
            holder = null;
            dbExecutor.execute(() -> {
                if (holderToClose != null) {
                    holderToClose.onDestroy();
                }
            });
            dbExecutor.shutdown();
        }
        super.onDestroy();
    }

    private synchronized void distinguishDownloadTasks() {
        if (isFinishing() || isDestroyed() || manager == null) return;
        manager.checkDownloadedTask();
        final List<DownloadTask> downloadingTasks = new ArrayList<>(manager.getDownloadingTasks());
        final List<Pair<CollectionGroup, List<DownloadTask>>> rawDownloaded = manager.getDownloadedTasks();
        final List<Pair<CollectionGroup, List<DownloadTask>>> downloadedTasks = new ArrayList<>(rawDownloaded.size());
        for (Pair<CollectionGroup, List<DownloadTask>> p : rawDownloaded) {
            if (p == null) continue;
            downloadedTasks.add(new Pair<>(p.first, p.second != null ? new ArrayList<>(p.second) : new ArrayList<>()));
        }
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || composeController == null) return;
            composeController.updateDownloading(downloadingTasks);
            composeController.updateDownloaded(downloadedTasks);
        });
    }

    private void startNextTaskInQueue() {
        if (manager == null) return;
        List<DownloadTask> downloadingTasks = new ArrayList<>(manager.getDownloadingTasks());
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
            if (intent == null) return;
            String action = intent.getAction();
            if (DownloadService.ON_START.equals(action)) {
                if (composeController != null) composeController.bumpImmediate();
            } else if (DownloadService.ON_PROGRESS.equals(action)) {
                if (composeController != null) composeController.bumpProgress();
            } else if (DownloadService.ON_PAUSE.equals(action)) {
                startNextTaskInQueue();
            } else if (DownloadService.ON_FAILURE.equals(action)) {
                String message = intent.getStringExtra("message");
                message = ("".equals(message) || message == null) ? "下载失败，请重试" : message;
                showSnackBar(message);
                if (composeController != null) composeController.bumpImmediate();
            } else if (DownloadService.ON_COMPLETE.equals(action)) {
                showSnackBar("任务下载成功");
                if (!dbExecutor.isShutdown()) {
                    dbExecutor.execute(DownloadActivity.this::distinguishDownloadTasks);
                }
                startNextTaskInQueue();
            }
            Log.d("MyDownloadReceiver", String.valueOf(action));
        }
    }
}
