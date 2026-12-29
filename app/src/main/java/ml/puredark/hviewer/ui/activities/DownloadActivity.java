package ml.puredark.hviewer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import androidx.core.util.Pair;

import java.util.ArrayList;
import java.util.Collections;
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
                    if (!dbExecutor.isShutdown()) {
                        dbExecutor.execute(() -> {
                            if (holder != null) holder.updateDownloadTasks(task);
                        });
                    }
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
                if (dbExecutor.isShutdown()) return;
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
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null) return;
                    addDlGroupNormalized(title);
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onRenameGroup(CollectionGroup group, String newTitle) {
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null || group == null || newTitle == null) return;
                    List<Pair<CollectionGroup, List<DownloadTask>>> existing = holder.getDownloadedTasksFromDB();
                    boolean updated = false;
                    for (int i = 0; i < existing.size(); i++) {
                        Pair<CollectionGroup, List<DownloadTask>> pair = existing.get(i);
                        CollectionGroup g = pair != null ? pair.first : null;
                        if (g == null) continue;
                        g.index = i + 1;
                        if (g.gid == group.gid) {
                            g.title = newTitle;
                            holder.updateDlGroup(g);
                            updated = true;
                        } else {
                            holder.updateDlGroupIndex(g);
                        }
                    }
                    if (!updated) {
                        group.title = newTitle;
                        holder.updateDlGroup(group);
                    }
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onDeleteGroup(CollectionGroup group) {
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null) return;
                    holder.deleteDlGroup(group);
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onMoveTaskToGroup(DownloadTask task, CollectionGroup targetGroup) {
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null || task == null || task.collection == null || targetGroup == null) return;
                    if (task.collection.gid == targetGroup.gid) {
                        distinguishDownloadTasks(targetGroup.gid);
                        return;
                    }
                    List<Pair<CollectionGroup, List<DownloadTask>>> all = holder.getDownloadedTasksFromDB();
                    int nextIndex = 1;
                    for (Pair<CollectionGroup, List<DownloadTask>> pair : all) {
                        if (pair != null && pair.first != null && pair.first.gid == targetGroup.gid && pair.second != null) {
                            for (DownloadTask existingTask : pair.second) {
                                if (existingTask == null || existingTask.collection == null || existingTask.did == task.did) continue;
                                existingTask.collection.gid = targetGroup.gid;
                                existingTask.collection.index = nextIndex++;
                                holder.updateDownloadItemIndex(existingTask);
                            }
                            break;
                        }
                    }
                    task.collection.gid = targetGroup.gid;
                    task.collection.index = nextIndex;
                    holder.updateDownloadItemIndex(task);
                    distinguishDownloadTasks(targetGroup.gid);
                });
            }

            @Override
            public void onCreateGroupAndMoveTask(DownloadTask task, String newGroupTitle) {
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null || task == null || task.collection == null) return;
                    int gid = addDlGroupNormalized(newGroupTitle);
                    if (gid <= 0) {
                        distinguishDownloadTasks();
                        return;
                    }
                    task.collection.gid = gid;
                    task.collection.index = 1;
                    holder.updateDownloadItemIndex(task);
                    distinguishDownloadTasks(gid);
                });
            }

            @Override
            public void onReorderTask(CollectionGroup group, DownloadTask task, boolean moveUp) {
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null || group == null || task == null) return;
                    List<Pair<CollectionGroup, List<DownloadTask>>> all = holder.getDownloadedTasksFromDB();
                    List<DownloadTask> items = null;
                    for (Pair<CollectionGroup, List<DownloadTask>> pair : all) {
                        if (pair != null && pair.first != null && pair.first.gid == group.gid && pair.second != null) {
                            items = new ArrayList<>(pair.second);
                            break;
                        }
                    }
                    if (items == null || items.size() < 2) return;
                    int pos = -1;
                    for (int i = 0; i < items.size(); i++) {
                        if (items.get(i) != null && items.get(i).did == task.did) {
                            pos = i;
                            break;
                        }
                    }
                    int targetPos = moveUp ? pos - 1 : pos + 1;
                    if (pos < 0 || targetPos < 0 || targetPos >= items.size()) return;
                    Collections.swap(items, pos, targetPos);
                    for (int i = 0; i < items.size(); i++) {
                        DownloadTask t = items.get(i);
                        if (t != null && t.collection != null) {
                            t.collection.gid = group.gid;
                            t.collection.index = i + 1;
                            holder.updateDownloadItemIndex(t);
                        }
                    }
                    distinguishDownloadTasks();
                });
            }

            @Override
            public void onReorderGroup(CollectionGroup group, boolean moveUp) {
                if (dbExecutor.isShutdown()) return;
                dbExecutor.execute(() -> {
                    if (holder == null || group == null) return;
                    List<Pair<CollectionGroup, List<DownloadTask>>> all = holder.getDownloadedTasksFromDB();
                    List<CollectionGroup> groups = new ArrayList<>(all.size());
                    for (Pair<CollectionGroup, List<DownloadTask>> pair : all) {
                        if (pair != null && pair.first != null) {
                            groups.add(pair.first);
                        }
                    }
                    int pos = -1;
                    for (int i = 0; i < groups.size(); i++) {
                        if (groups.get(i).gid == group.gid) {
                            pos = i;
                            break;
                        }
                    }
                    int targetPos = moveUp ? pos - 1 : pos + 1;
                    if (pos < 0 || targetPos < 0 || targetPos >= groups.size()) return;
                    Collections.swap(groups, pos, targetPos);
                    for (int i = 0; i < groups.size(); i++) {
                        CollectionGroup g = groups.get(i);
                        g.index = i + 1;
                        holder.updateDlGroupIndex(g);
                    }
                    distinguishDownloadTasks();
                });
            }
        });

        skipNextResumeReload = true;
        dbExecutor.execute(this::distinguishDownloadTasks);
    }

    private int addDlGroupNormalized(String title) {
        if (holder == null || title == null) return -1;
        String trimmed = title.trim();
        if (trimmed.isEmpty()) return -1;
        List<Pair<CollectionGroup, List<DownloadTask>>> existing = holder.getDownloadedTasksFromDB();
        CollectionGroup group = new CollectionGroup(0, trimmed);
        int gid = holder.addDlGroup(group);
        if (gid <= 0) return -1;
        group.gid = gid;
        int nextIndex = 1;
        for (Pair<CollectionGroup, List<DownloadTask>> pair : existing) {
            CollectionGroup g = pair != null ? pair.first : null;
            if (g != null) {
                g.index = nextIndex++;
                holder.updateDlGroupIndex(g);
            }
        }
        group.index = nextIndex;
        holder.updateDlGroupIndex(group);
        return gid;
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
        distinguishDownloadTasks(-1);
    }

    private synchronized void distinguishDownloadTasks(int expandGroupGid) {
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
            if (expandGroupGid > 0) {
                composeController.expandGroup(expandGroupGid);
            }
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
