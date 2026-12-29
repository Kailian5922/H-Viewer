package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;

import androidx.core.util.Pair;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.ui.compose.FavouriteComposeHost;

public class FavouriteActivity extends BaseActivity {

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
                title -> runDbAndReload(() -> {
                    CollectionGroup group = new CollectionGroup(0, title);
                    int gid = favouriteHolder.addFavGroup(group);
                    group.gid = gid;
                    group.index = gid;
                    favouriteHolder.updateFavGroupIndex(group);
                }),
                (group, newName) -> runDbAndReload(() -> {
                    group.title = newName;
                    favouriteHolder.updateFavGroup(group);
                }),
                group -> runDbAndReload(() -> favouriteHolder.deleteFavGroup(group)),
                item -> runDbAndReload(() -> favouriteHolder.deleteFavourite(item)),
                () -> runDbAndReload(() -> favouriteHolder.clear())
        );

        skipNextResumeReload = true;
        runDbAndReload(null);
    }

    private void runDbAndReload(Runnable mutation) {
        if (dbExecutor.isShutdown() || isFinishing() || isDestroyed()) return;
        dbExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (favouriteHolder == null) {
                favouriteHolder = new FavouriteHolder(getApplicationContext());
            }
            if (mutation != null) {
                mutation.run();
            }
            final List<Pair<CollectionGroup, List<LocalCollection>>> groups = favouriteHolder.getFavourites();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null) {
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
