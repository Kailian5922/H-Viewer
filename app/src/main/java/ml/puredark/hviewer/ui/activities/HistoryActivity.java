package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.dataholders.HistoryHolder;
import ml.puredark.hviewer.ui.compose.HistoryComposeHost;

public class HistoryActivity extends BaseActivity {

    private HistoryHolder historyHolder;
    private HistoryComposeHost.Controller composeController;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        composeController = new HistoryComposeHost.Controller();

        HistoryComposeHost.attachController(
                this,
                composeController,
                this::onBackPressed,
                collection -> {
                    if (collection instanceof LocalCollection) {
                        LocalCollection col = (LocalCollection) collection;
                        HViewerApplication.temp = col.site;
                        HViewerApplication.temp2 = collection;
                        startActivity(new Intent(HistoryActivity.this, CollectionActivity.class));
                    } else {
                        android.widget.Toast.makeText(this, "该历史数据有误，请删除重新添加", android.widget.Toast.LENGTH_SHORT).show();
                    }
                },
                collection -> runDbAndReload(() -> historyHolder.deleteHistory(collection)),
                () -> runDbAndReload(() -> historyHolder.clear())
        );

        runDbAndReload(null);
    }

    private void runDbAndReload(Runnable mutation) {
        if (dbExecutor.isShutdown() || isFinishing() || isDestroyed()) return;
        dbExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (historyHolder == null) {
                historyHolder = new HistoryHolder(getApplicationContext());
            }
            if (mutation != null) {
                mutation.run();
            }
            final List<Collection> histories = historyHolder.getHistories();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null) {
                    composeController.updateItems(histories);
                }
            });
        });
    }

    @Override
    public void onDestroy() {
        if (!dbExecutor.isShutdown()) {
            dbExecutor.execute(() -> {
                if (historyHolder != null) {
                    historyHolder.onDestroy();
                    historyHolder = null;
                }
            });
            dbExecutor.shutdown();
        }
        super.onDestroy();
    }
}
