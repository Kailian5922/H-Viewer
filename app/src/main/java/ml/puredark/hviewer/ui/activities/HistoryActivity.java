package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.support.design.widget.AppBarLayout;
import android.support.design.widget.CoordinatorLayout;
import android.support.v4.view.ViewCompat;
import android.support.v7.widget.RecyclerView;
import android.support.v7.widget.Toolbar;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

import butterknife.BindView;
import butterknife.ButterKnife;
import butterknife.OnClick;
import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.dataholders.HistoryHolder;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.ui.adapters.CollectionAdapter;
import ml.puredark.hviewer.ui.dataproviders.ListDataProvider;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;

public class HistoryActivity extends BaseActivity {

    @BindView(R.id.coordinator_layout)
    CoordinatorLayout coordinatorLayout;
    @BindView(R.id.btn_return)
    ImageView btnReturn;
    @BindView(R.id.tv_title)
    TextView tvTitle;
    @BindView(R.id.app_bar)
    AppBarLayout appbar;
    @BindView(R.id.toolbar)
    Toolbar toolbar;
    @BindView(R.id.rv_collection)
    RecyclerView rvCollection;

    private CollectionAdapter adapter;

    private HistoryHolder historyHolder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_collection_list);
        ButterKnife.bind(this);
        setSupportActionBar(toolbar);
        setContainer(coordinatorLayout);
        setReturnButton(btnReturn);
        btnReturn.setImageResource(R.drawable.ic_arrow_back_dark);
        getSupportActionBar().setDisplayShowTitleEnabled(false);
        MDStatusBarCompat.setSwipeBackToolBar(this, coordinatorLayout, appbar, toolbar);
        OpenUiSheet.applyLightChrome(this, coordinatorLayout);
        ViewCompat.setElevation(appbar, 0f);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            appbar.setStateListAnimator(null);
        }

        tvTitle.setText("历史记录");

        historyHolder = new HistoryHolder(this);
        List<Collection> collections = historyHolder.getHistories();
        ListDataProvider<Collection> dataProvider = new ListDataProvider<>(collections);
        adapter = new CollectionAdapter(this, dataProvider, null);
        rvCollection.setAdapter(adapter);

        adapter.setOnItemClickListener(new CollectionAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(View v, int position) {
                Collection collection = (Collection) adapter.getDataProvider().getItem(position);
                if (collection instanceof LocalCollection) {
                    LocalCollection col = (LocalCollection) collection;
                    HViewerApplication.temp = col.site;
                    HViewerApplication.temp2 = collection;
                    Intent intent = new Intent(HistoryActivity.this, CollectionActivity.class);
                    startActivity(intent);
                } else {
                    showSnackBar("该历史数据有误，请删除重新添加");
                }
            }

            @Override
            public boolean onItemLongClick(View v, int position) {
                final Collection collection = (Collection) adapter.getDataProvider().getItem(position);
                OpenUiSheet.showConfirm(HistoryActivity.this, "删除记录",
                        "删除后将无法恢复，确定删除这条历史记录吗？", "删除", true, () -> {
                            historyHolder.deleteHistory(collection);
                            adapter.getDataProvider().setDataSet(historyHolder.getHistories());
                            adapter.notifyDataSetChanged();
                        });
                return true;
            }
        });
    }

    @OnClick(R.id.btn_return)
    void back() {
        onBackPressed();
    }

    @OnClick(R.id.btn_clear_all)
    void clear() {
        OpenUiSheet.showConfirm(HistoryActivity.this, "清空历史记录",
                "清空后所有浏览历史将无法恢复，确定继续吗？", "清空", true, () -> {
                    historyHolder.clear();
                    adapter.getDataProvider().setDataSet(historyHolder.getHistories());
                    adapter.notifyDataSetChanged();
                });
    }

    @Override
    public void onDestroy() {
        if (historyHolder != null)
            historyHolder.onDestroy();
        super.onDestroy();
    }
}
