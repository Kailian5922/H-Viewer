package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.ui.compose.FavouriteComposeHost;

public class FavouriteActivity extends BaseActivity {

    private FavouriteHolder favouriteHolder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        reportShortcutUsed(this, "scfavorites");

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

        favouriteHolder = new FavouriteHolder(this);
        FavouriteComposeHost.attach(
                this,
                favouriteHolder.getFavourites(),
                this::onBackPressed,
                collection -> {
                    HViewerApplication.temp = collection.site;
                    HViewerApplication.temp2 = collection;
                    startActivity(new Intent(FavouriteActivity.this, CollectionActivity.class));
                },
                title -> {
                    CollectionGroup group = new CollectionGroup(0, title);
                    int gid = favouriteHolder.addFavGroup(group);
                    group.gid = gid;
                    group.index = gid;
                    favouriteHolder.updateFavGroupIndex(group);
                },
                (group, newName) -> {
                    group.title = newName;
                    favouriteHolder.updateFavGroup(group);
                },
                group -> favouriteHolder.deleteFavGroup(group),
                item -> favouriteHolder.deleteFavourite(item),
                () -> favouriteHolder.clear(),
                () -> favouriteHolder.getFavourites()
        );
    }

    @Override
    public void onDestroy() {
        if (favouriteHolder != null)
            favouriteHolder.onDestroy();
        super.onDestroy();
    }
}
