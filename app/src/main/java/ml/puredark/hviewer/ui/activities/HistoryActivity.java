package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Bundle;

import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.dataholders.HistoryHolder;
import ml.puredark.hviewer.ui.compose.HistoryComposeHost;

public class HistoryActivity extends BaseActivity {

    private HistoryHolder historyHolder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        historyHolder = new HistoryHolder(this);
        List<Collection> collections = historyHolder.getHistories();

        HistoryComposeHost.attach(
                this,
                collections,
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
                collection -> historyHolder.deleteHistory(collection),
                () -> historyHolder.clear(),
                () -> historyHolder.getHistories()
        );
    }

    @Override
    public void onDestroy() {
        if (historyHolder != null)
            historyHolder.onDestroy();
        super.onDestroy();
    }
}
