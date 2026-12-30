package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;

import androidx.core.util.Pair;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.helpers.FavoriteSync;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.ui.compose.FavouriteComposeHost;

public class FavouriteActivity extends BaseActivity {

    private interface DbMutation {
        int run();
    }

    private FavouriteHolder favouriteHolder;
    private FavouriteComposeHost.Controller composeController;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private boolean skipNextResumeReload = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        if (intent != null) {
            Logger.d("ShortcutTest", "FavouriteActivity");
            String action = intent.getAction();
            if (HViewerApplication.INTENT_SHORTCUT.equals(action) && LockActivity.isSetLockMethod(this)) {
                Intent lockIntent = new Intent(FavouriteActivity.this, LockActivity.class);
                lockIntent.setAction(HViewerApplication.INTENT_FROM_FAVOURITE);
                startActivity(lockIntent);
                finish();
                return;
            }
        }

        composeController = new FavouriteComposeHost.Controller();
        FavouriteComposeHost.attachController(
                this,
                composeController,
                this::onBackPressed,
                collection -> {
                    HViewerApplication.temp = collection.site;
                    HViewerApplication.temp2 = collection;
                    startActivity(new Intent(FavouriteActivity.this, CollectionActivity.class));
                },
                title -> runDbAndReload(() -> addFavGroupNormalized(title)),
                (group, newName) -> runDbAndReload(() -> renameFavGroupPreservingOrder(group, newName)),
                group -> runDbAndReload(() -> favouriteHolder.deleteFavGroup(group)),
                item -> runDbAndReload(() -> favouriteHolder.deleteFavourite(item)),
                () -> runDbAndReload(() -> favouriteHolder.clear()),
                (item, targetGroup) -> runDbAndReloadWithExpand(() -> moveFavouriteToGroup(item, targetGroup)),
                (item, title) -> runDbAndReloadWithExpand(() -> createGroupAndMoveFavourite(item, title)),
                (group, item, moveUp) -> runDbAndReload(() -> reorderFavouriteInGroup(group, item, moveUp)),
                (group, moveUp) -> runDbAndReload(() -> reorderFavGroup(group, moveUp)),
                (items, targetGroup) -> runDbAndReloadWithExpand(() -> moveFavouritesToGroup(items, targetGroup)),
                (items, title) -> runDbAndReloadWithExpand(() -> createGroupAndMoveFavourites(items, title)),
                items -> runDbAndReload(() -> deleteFavourites(items))
        );

        skipNextResumeReload = true;
        runDbAndReload(null);
        pullCloudFavourites();
    }

    /**
     * Merge cloud favourites (sites declaring favoriteAction.listUrl) into
     * the local favourites in the background; the list shows first and
     * refreshes only if something new arrived. Failures stay silent.
     */
    private void pullCloudFavourites() {
        if (dbExecutor.isShutdown()) return;
        dbExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (favouriteHolder == null) {
                favouriteHolder = new FavouriteHolder(getApplicationContext());
            }
            int added = FavoriteSync.pullCloudFavourites(
                    getApplicationContext(), favouriteHolder);
            if (added <= 0 || isFinishing() || isDestroyed()) return;
            final List<Pair<CollectionGroup, List<LocalCollection>>> groups =
                    favouriteHolder.getFavourites();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null) {
                    composeController.updateGroups(groups);
                }
            });
        });
    }

    private int addFavGroupNormalized(String title) {
        if (title == null) return -1;
        String trimmed = title.trim();
        if (trimmed.isEmpty()) return -1;
        List<CollectionGroup> existing = favouriteHolder.getGroups();
        CollectionGroup group = new CollectionGroup(0, trimmed);
        int gid = favouriteHolder.addFavGroup(group);
        if (gid <= 0) return -1;
        group.gid = gid;
        favouriteHolder.beginTransaction();
        try {
            for (int i = 0; i < existing.size(); i++) {
                CollectionGroup g = existing.get(i);
                g.index = i + 1;
                favouriteHolder.updateFavGroupIndex(g);
            }
            group.index = existing.size() + 1;
            favouriteHolder.updateFavGroupIndex(group);
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
        return gid;
    }

    private void renameFavGroupPreservingOrder(CollectionGroup group, String newName) {
        if (group == null || newName == null) return;
        List<CollectionGroup> existing = favouriteHolder.getGroups();
        favouriteHolder.beginTransaction();
        try {
            boolean updated = false;
            for (int i = 0; i < existing.size(); i++) {
                CollectionGroup g = existing.get(i);
                g.index = i + 1;
                if (g.gid == group.gid) {
                    g.title = newName;
                    favouriteHolder.updateFavGroup(g);
                    updated = true;
                } else {
                    favouriteHolder.updateFavGroupIndex(g);
                }
            }
            if (!updated) {
                group.title = newName;
                favouriteHolder.updateFavGroup(group);
            }
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
    }

    private int moveFavouriteToGroup(LocalCollection item, CollectionGroup targetGroup) {
        if (item == null || targetGroup == null) return -1;
        if (item.gid == targetGroup.gid) return targetGroup.gid;
        return moveFavouritesToGroup(Collections.singletonList(item), targetGroup);
    }

    private int createGroupAndMoveFavourite(LocalCollection item, String title) {
        if (item == null || title == null) return -1;
        return createGroupAndMoveFavourites(Collections.singletonList(item), title);
    }

    private int moveFavouritesToGroup(List<? extends LocalCollection> items, CollectionGroup targetGroup) {
        if (items == null || items.isEmpty() || targetGroup == null) return -1;
        Set<Integer> movingCids = new HashSet<>();
        List<LocalCollection> uniqueItems = new ArrayList<>(items.size());
        for (LocalCollection item : items) {
            if (item != null && movingCids.add(item.cid)) {
                uniqueItems.add(item);
            }
        }
        if (uniqueItems.isEmpty()) return targetGroup.gid;
        List<Pair<CollectionGroup, List<LocalCollection>>> all = favouriteHolder.getFavourites();
        favouriteHolder.beginTransaction();
        try {
            int nextIndex = 1;
            for (Pair<CollectionGroup, List<LocalCollection>> pair : all) {
                if (pair != null && pair.first != null && pair.first.gid == targetGroup.gid && pair.second != null) {
                    for (LocalCollection existingItem : pair.second) {
                        if (existingItem == null || movingCids.contains(existingItem.cid)) continue;
                        existingItem.gid = targetGroup.gid;
                        existingItem.index = nextIndex++;
                        favouriteHolder.updateFavouriteIndex(existingItem);
                    }
                    break;
                }
            }
            for (LocalCollection item : uniqueItems) {
                item.gid = targetGroup.gid;
                item.index = nextIndex++;
                favouriteHolder.updateFavouriteIndex(item);
            }
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
        return targetGroup.gid;
    }

    private int createGroupAndMoveFavourites(List<? extends LocalCollection> items, String title) {
        if (items == null || items.isEmpty() || title == null) return -1;
        int gid = addFavGroupNormalized(title);
        if (gid <= 0) return -1;
        Set<Integer> seen = new HashSet<>();
        favouriteHolder.beginTransaction();
        try {
            int nextIndex = 1;
            for (LocalCollection item : items) {
                if (item == null || !seen.add(item.cid)) continue;
                item.gid = gid;
                item.index = nextIndex++;
                favouriteHolder.updateFavouriteIndex(item);
            }
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
        return gid;
    }

    private void deleteFavourites(List<? extends LocalCollection> items) {
        if (items == null || items.isEmpty()) return;
        Set<Integer> seen = new HashSet<>();
        favouriteHolder.beginTransaction();
        try {
            for (LocalCollection item : items) {
                if (item == null || !seen.add(item.cid)) continue;
                favouriteHolder.deleteFavourite(item);
            }
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
    }

    private void reorderFavouriteInGroup(CollectionGroup group, LocalCollection item, boolean moveUp) {
        if (group == null || item == null) return;
        List<Pair<CollectionGroup, List<LocalCollection>>> all = favouriteHolder.getFavourites();
        List<LocalCollection> items = null;
        for (Pair<CollectionGroup, List<LocalCollection>> pair : all) {
            if (pair != null && pair.first != null && pair.first.gid == group.gid && pair.second != null) {
                items = new ArrayList<>(pair.second);
                break;
            }
        }
        if (items == null || items.size() < 2) return;
        int pos = -1;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i) != null && items.get(i).cid == item.cid) {
                pos = i;
                break;
            }
        }
        int targetPos = moveUp ? pos - 1 : pos + 1;
        if (pos < 0 || targetPos < 0 || targetPos >= items.size()) return;
        Collections.swap(items, pos, targetPos);
        favouriteHolder.beginTransaction();
        try {
            for (int i = 0; i < items.size(); i++) {
                LocalCollection col = items.get(i);
                if (col == null) continue;
                col.gid = group.gid;
                col.index = i + 1;
                favouriteHolder.updateFavouriteIndex(col);
            }
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
    }

    private void reorderFavGroup(CollectionGroup group, boolean moveUp) {
        if (group == null) return;
        List<CollectionGroup> groups = new ArrayList<>(favouriteHolder.getGroups());
        int pos = -1;
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i) != null && groups.get(i).gid == group.gid) {
                pos = i;
                break;
            }
        }
        int targetPos = moveUp ? pos - 1 : pos + 1;
        if (pos < 0 || targetPos < 0 || targetPos >= groups.size()) return;
        Collections.swap(groups, pos, targetPos);
        favouriteHolder.beginTransaction();
        try {
            for (int i = 0; i < groups.size(); i++) {
                CollectionGroup g = groups.get(i);
                if (g == null) continue;
                g.index = i + 1;
                favouriteHolder.updateFavGroupIndex(g);
            }
            favouriteHolder.setTransactionSuccessful();
        } finally {
            favouriteHolder.endTransaction();
        }
    }

    private void runDbAndReload(Runnable mutation) {
        runDbAndReloadWithExpand(mutation != null ? () -> {
            mutation.run();
            return -1;
        } : null);
    }

    private void runDbAndReloadWithExpand(DbMutation mutation) {
        if (dbExecutor.isShutdown() || isFinishing() || isDestroyed()) return;
        dbExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (favouriteHolder == null) {
                favouriteHolder = new FavouriteHolder(getApplicationContext());
            }
            int expandGid = -1;
            if (mutation != null) {
                expandGid = mutation.run();
            }
            // Old favourites in "未分类" join their site-category group
            // (only while the auto-classify switch is on).
            if (FavouriteHolder.isAutoClassifyEnabled(getApplicationContext())) {
                favouriteHolder.autoClassifyUncategorized(getApplicationContext());
            }
            final List<Pair<CollectionGroup, List<LocalCollection>>> groups = favouriteHolder.getFavourites();
            final int gidToExpand = expandGid;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null) {
                    if (gidToExpand > 0) {
                        composeController.expandGroup(gidToExpand);
                    }
                    composeController.updateGroups(groups);
                }
            });
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (skipNextResumeReload) {
            skipNextResumeReload = false;
            return;
        }
        runDbAndReload(null);
    }

    @Override
    public void onDestroy() {
        if (!dbExecutor.isShutdown()) {
            dbExecutor.execute(() -> {
                if (favouriteHolder != null) {
                    favouriteHolder.onDestroy();
                    favouriteHolder = null;
                }
            });
            dbExecutor.shutdown();
        }
        super.onDestroy();
    }
}
