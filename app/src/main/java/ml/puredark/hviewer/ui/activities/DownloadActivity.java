package ml.puredark.hviewer.ui.activities;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.NinePatchDrawable;
import android.os.Build;
import android.os.Bundle;
import android.support.design.widget.AppBarLayout;
import android.support.design.widget.CoordinatorLayout;
import android.support.v4.content.ContextCompat;
import android.support.v4.util.Pair;
import android.support.v4.view.ViewCompat;
import android.support.v4.view.ViewPager;
import android.support.v7.widget.AppCompatCheckBox;
import android.support.v7.widget.RecyclerView;
import android.support.v7.widget.Toolbar;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.h6ah4i.android.widget.advrecyclerview.animator.GeneralItemAnimator;
import com.h6ah4i.android.widget.advrecyclerview.animator.SwipeDismissItemAnimator;
import com.h6ah4i.android.widget.advrecyclerview.draggable.RecyclerViewDragDropManager;
import com.h6ah4i.android.widget.advrecyclerview.expandable.RecyclerViewExpandableItemManager;
import com.h6ah4i.android.widget.advrecyclerview.swipeable.RecyclerViewSwipeManager;
import com.h6ah4i.android.widget.advrecyclerview.touchguard.RecyclerViewTouchActionGuardManager;

import java.util.ArrayList;
import java.util.List;

import butterknife.BindView;
import butterknife.ButterKnife;
import butterknife.OnClick;
import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.download.DownloadService;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.ui.adapters.DownloadedTaskAdapter;
import ml.puredark.hviewer.ui.adapters.DownloadingTaskAdapter;
import ml.puredark.hviewer.ui.adapters.ViewPagerAdapter;
import ml.puredark.hviewer.ui.customs.ExViewPager;
import ml.puredark.hviewer.ui.dataproviders.ExpandableDataProvider;
import ml.puredark.hviewer.ui.dataproviders.ListDataProvider;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;

public class DownloadActivity extends BaseActivity {

    @BindView(R.id.btn_return)
    ImageView btnReturn;
    @BindView(R.id.tv_title)
    TextView tvTitle;
    @BindView(R.id.app_bar)
    AppBarLayout appbar;
    @BindView(R.id.toolbar)
    Toolbar toolbar;
    @BindView(R.id.tab_segmented_track)
    View tabSegmentedTrack;
    @BindView(R.id.tab_pill_indicator)
    View tabPillIndicator;
    @BindView(R.id.tab_labels_row)
    View tabLabelsRow;
    @BindView(R.id.tab_downloading)
    View tabDownloading;
    @BindView(R.id.tab_downloaded)
    View tabDownloaded;
    @BindView(R.id.iv_tab_downloading)
    ImageView ivTabDownloading;
    @BindView(R.id.tv_tab_downloading)
    TextView tvTabDownloading;
    @BindView(R.id.iv_tab_downloaded)
    ImageView ivTabDownloaded;
    @BindView(R.id.tv_tab_downloaded)
    TextView tvTabDownloaded;
    @BindView(R.id.view_pager)
    ExViewPager viewPager;
    @BindView(R.id.coordinator_layout)
    CoordinatorLayout coordinatorLayout;

    private RecyclerView rvDownloading, rvDownloaded;
    private View emptyDownloadingView;
    private DownloadingTaskAdapter downloadingTaskAdapter;
    private DownloadedTaskAdapter downloadedTaskAdapter;

    private RecyclerView.Adapter mWrappedAdapter;
    private RecyclerViewExpandableItemManager mRecyclerViewExpandableItemManager;
    private RecyclerViewDragDropManager mRecyclerViewDragDropManager;
    private RecyclerViewSwipeManager mRecyclerViewSwipeManager;
    private RecyclerViewTouchActionGuardManager mRecyclerViewTouchActionGuardManager;

    private DownloadManager manager;
    private DownloadReceiver receiver;
    private DownloadTaskHolder holder;
    private int segmentedTabWidth = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_download_list);
        ButterKnife.bind(this);
        tvTitle.setText("下载管理");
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

        initTabAndViewPager();
        initDownloadedTask();
        new Thread(() -> distinguishDownloadTasks()).start();

    }

    @OnClick(R.id.btn_return)
    void back() {
        onBackPressed();
    }

    @Override
    public void onResume() {
        super.onResume();
        new Thread(() -> distinguishDownloadTasks()).start();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            if (manager != null) {
                manager.unbindService(this);
            }
        } catch (Exception e) {
        }
    }

    private View createEmptyDownloadingView() {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding((int) (32 * d), 0, (int) (32 * d), (int) (64 * d));

        FrameLayout iconBg = new FrameLayout(this);
        iconBg.setBackgroundResource(R.drawable.bg_openui_circle_btn);
        int bgSz = (int) (72 * d);
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_empty_download);
        int iconSz = (int) (34 * d);
        iconBg.addView(iv, new FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER));
        box.addView(iconBg, new LinearLayout.LayoutParams(bgSz, bgSz));

        TextView title = new TextView(this);
        title.setText("暂无下载任务");
        title.setTextSize(16);
        title.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = (int) (16 * d);
        box.addView(title, tlp);

        TextView sub = new TextView(this);
        sub.setText("在画册详情页点击下载后，任务会出现在这里");
        sub.setTextSize(13);
        sub.setTextColor(0xFF7B8984);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = (int) (6 * d);
        box.addView(sub, slp);

        return box;
    }

    private void initSegmentedTabs() {
        float d = getResources().getDisplayMetrics().density;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            tabLabelsRow.setOutlineProvider(null);
        }
        ViewCompat.setTranslationZ(tabLabelsRow, 4f * d);
        updateSegmentedTabStyle(0);

        Runnable syncIndicatorWidth = () -> {
            int innerW = tabSegmentedTrack.getWidth()
                    - tabSegmentedTrack.getPaddingLeft()
                    - tabSegmentedTrack.getPaddingRight();
            if (innerW > 0) {
                int half = innerW / 2;
                if (half != segmentedTabWidth) {
                    segmentedTabWidth = half;
                    ViewGroup.LayoutParams lp = tabPillIndicator.getLayoutParams();
                    lp.width = half;
                    tabPillIndicator.setLayoutParams(lp);
                    tabPillIndicator.setTranslationX(viewPager.getCurrentItem() * half);
                }
            }
        };
        tabSegmentedTrack.post(syncIndicatorWidth);
        tabSegmentedTrack.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> syncIndicatorWidth.run());

        tabDownloading.setOnClickListener(v -> viewPager.setCurrentItem(0, true));
        tabDownloaded.setOnClickListener(v -> viewPager.setCurrentItem(1, true));

        viewPager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
                if (segmentedTabWidth > 0) {
                    tabPillIndicator.setTranslationX((position + positionOffset) * segmentedTabWidth);
                }
            }

            @Override
            public void onPageSelected(int position) {
                updateSegmentedTabStyle(position);
            }
        });
    }

    private void updateSegmentedTabStyle(int selectedIndex) {
        int activeColor = ContextCompat.getColor(this, R.color.m3e_on_primary_container);
        int inactiveColor = ContextCompat.getColor(this, R.color.m3e_on_surface_variant);
        boolean first = (selectedIndex == 0);

        tvTabDownloading.setTextColor(first ? activeColor : inactiveColor);
        tvTabDownloaded.setTextColor(first ? inactiveColor : activeColor);
        if (ivTabDownloading.getDrawable() != null) {
            ivTabDownloading.getDrawable().mutate().setColorFilter(
                    first ? activeColor : inactiveColor, PorterDuff.Mode.SRC_IN);
        }
        if (ivTabDownloaded.getDrawable() != null) {
            ivTabDownloaded.getDrawable().mutate().setColorFilter(
                    first ? inactiveColor : activeColor, PorterDuff.Mode.SRC_IN);
        }
    }

    private void showDeleteTaskSheet(final DownloadTask task, final String cancelText,
                                     final Runnable onCancel, final Runnable onDeleted) {
        final Dialog[] holderDialog = new Dialog[1];
        float d = getResources().getDisplayMetrics().density;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (20 * d));

        TextView titleTv = new TextView(this);
        titleTv.setText("删除下载任务");
        titleTv.setTextSize(19);
        titleTv.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = (int) (14 * d);
        root.addView(titleTv, tlp);

        LinearLayout checkRow = new LinearLayout(this);
        checkRow.setOrientation(LinearLayout.HORIZONTAL);
        checkRow.setGravity(Gravity.CENTER_VERTICAL);
        checkRow.setBackgroundResource(R.drawable.bg_openui_input);
        checkRow.setPadding((int) (14 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));

        final AppCompatCheckBox checkBox = new AppCompatCheckBox(this);
        checkBox.setText("同时删除本地文件");
        checkBox.setTextSize(14.5f);
        checkBox.setTextColor(ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        checkRow.addView(checkBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(checkRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = (int) (16 * d);
        int h = (int) (48 * d);

        TextView cancelBtn = new TextView(this);
        cancelBtn.setText(cancelText);
        cancelBtn.setTextSize(15);
        cancelBtn.setTextColor(0xFF3E4B46);
        cancelBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        cancelBtn.setGravity(Gravity.CENTER);
        cancelBtn.setBackgroundResource(R.drawable.bg_openui_btn_secondary);
        PreferenceCardHelper.attachPressFeedback(cancelBtn);
        cancelBtn.setOnClickListener(v -> {
            if (holderDialog[0] != null) holderDialog[0].dismiss();
            if (onCancel != null) onCancel.run();
        });
        LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(0, h, 1f);
        lpL.rightMargin = (int) (6 * d);
        btnRow.addView(cancelBtn, lpL);

        TextView delBtn = new TextView(this);
        delBtn.setText("删除");
        delBtn.setTextSize(15);
        delBtn.setTextColor(0xFFFFFFFF);
        delBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        delBtn.setGravity(Gravity.CENTER);
        delBtn.setBackgroundResource(R.drawable.bg_openui_btn_danger);
        PreferenceCardHelper.attachPressFeedback(delBtn);
        delBtn.setOnClickListener(v -> {
            if (holderDialog[0] != null) holderDialog[0].dismiss();
            manager.deleteDownloadTask(task);
            new Thread(() -> distinguishDownloadTasks()).start();
            if (checkBox.isChecked() && task.path != null && task.path.contains("/")) {
                String rootPath = task.path.substring(0, task.path.lastIndexOf("/"));
                String dirName = task.path.substring(task.path.lastIndexOf("/") + 1);
                FileHelper.deleteFile(dirName, rootPath);
            }
            if (onDeleted != null) onDeleted.run();
        });
        LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(0, h, 1f);
        lpR.leftMargin = (int) (6 * d);
        btnRow.addView(delBtn, lpR);

        root.addView(btnRow, blp);

        holderDialog[0] = OpenUiSheet.createFloatingDialog(this, root);
        if (onCancel != null) {
            holderDialog[0].setOnCancelListener(dInterface -> onCancel.run());
        }
        holderDialog[0].show();
    }

    private void initTabAndViewPager() {
        List<View> views = new ArrayList<>();
        FrameLayout downloadingContainer = new FrameLayout(this);
        View viewDownloadingList = getLayoutInflater().inflate(R.layout.view_collection_list, downloadingContainer, false);
        downloadingContainer.addView(viewDownloadingList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyDownloadingView = createEmptyDownloadingView();
        downloadingContainer.addView(emptyDownloadingView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View viewDownloaded = getLayoutInflater().inflate(R.layout.view_collection_list, null);

        views.add(downloadingContainer);
        views.add(viewDownloaded);
        List<String> titles = new ArrayList<>();
        titles.add("当前任务");
        titles.add("已完成");

        ViewPagerAdapter viewPagerAdapter = new ViewPagerAdapter(views, titles);
        viewPager.setAdapter(viewPagerAdapter);
        initSegmentedTabs();

        rvDownloading = (RecyclerView) viewDownloadingList.findViewById(R.id.rv_collection);
        rvDownloaded = (RecyclerView) viewDownloaded.findViewById(R.id.rv_collection);

        downloadingTaskAdapter = new DownloadingTaskAdapter(this, new ListDataProvider(new ArrayList<DownloadTask>()));
        rvDownloading.setAdapter(downloadingTaskAdapter);

        downloadingTaskAdapter.setOnItemClickListener(new DownloadingTaskAdapter.OnItemClickListener() {
            @Override
            public void onItemClick(View v, int position) {
                DownloadTask task = (DownloadTask) downloadingTaskAdapter.getDataProvider().getItem(position);
                if (task.status == DownloadTask.STATUS_GETTING) {
                    manager.pauseDownload();
                } else if (task.status == DownloadTask.STATUS_IN_QUEUE) {
                    task.status = DownloadTask.STATUS_PAUSED;
                } else if (task.status == DownloadTask.STATUS_PAUSED) {
                    task.status = DownloadTask.STATUS_IN_QUEUE;
                    if (!manager.isDownloading())
                        startNextTaskInQueue();
                }
                downloadingTaskAdapter.notifyDataSetChanged();
            }

            @Override
            public boolean onItemLongClick(View v, int position) {
                final DownloadTask task = (DownloadTask) downloadingTaskAdapter.getDataProvider().getItem(position);
                boolean isVideo = task.collection.videos != null && task.collection.videos.size() > 0;
                CharSequence[] options = isVideo
                        ? new CharSequence[]{"重新下载", "删除任务"}
                        : new CharSequence[]{"浏览内容", "删除任务"};
                OpenUiSheet.showOptions(DownloadActivity.this, "任务操作", options, -1, i -> {
                    if (i == 0) {
                        if (isVideo) {
                            manager.restartDownload(task);
                        } else {
                            HViewerApplication.temp = task;
                            Intent intent = new Intent(DownloadActivity.this, DownloadTaskActivity.class);
                            startActivity(intent);
                        }
                    } else if (i == 1) {
                        showDeleteTaskSheet(task, getString(R.string.cancel), null, null);
                    }
                });
                return true;
            }
        });
    }

    private void initDownloadedTask() {
        ExpandableDataProvider dataProvider = new ExpandableDataProvider(new ArrayList<>());
        mRecyclerViewExpandableItemManager = new RecyclerViewExpandableItemManager(null);

        // touch guard manager  (this class is required to suppress scrolling while swipe-dismiss animation is running)
        mRecyclerViewTouchActionGuardManager = new RecyclerViewTouchActionGuardManager();
        mRecyclerViewTouchActionGuardManager.setInterceptVerticalScrollingWhileAnimationRunning(true);
        mRecyclerViewTouchActionGuardManager.setEnabled(true);

        // drag & drop manager
        mRecyclerViewDragDropManager = new RecyclerViewDragDropManager();
        mRecyclerViewDragDropManager.setInitiateOnMove(false);
        mRecyclerViewDragDropManager.setInitiateOnTouch(false);
        mRecyclerViewDragDropManager.setInitiateOnLongPress(true);

        // 拖拽时的阴影
        mRecyclerViewDragDropManager.setDraggingItemShadowDrawable(
                (NinePatchDrawable) ContextCompat.getDrawable(this, R.drawable.material_shadow_z3));

        // swipe manager
        mRecyclerViewSwipeManager = new RecyclerViewSwipeManager();

        downloadedTaskAdapter = new DownloadedTaskAdapter(this, dataProvider);

        // wrap for expanding
        mWrappedAdapter = mRecyclerViewExpandableItemManager.createWrappedAdapter(downloadedTaskAdapter);
        // wrap for dragging
        mWrappedAdapter = mRecyclerViewDragDropManager.createWrappedAdapter(mWrappedAdapter);
        // wrap for swiping
        mWrappedAdapter = mRecyclerViewSwipeManager.createWrappedAdapter(mWrappedAdapter);

        rvDownloaded.setAdapter(mWrappedAdapter);
        rvDownloaded.setHasFixedSize(false);

        final GeneralItemAnimator animator = new SwipeDismissItemAnimator();

        // Change animations are enabled by default since support-v7-recyclerview v22.
        // Disable the change animation in order to make turning back animation of swiped item works properly.
        animator.setSupportsChangeAnimations(false);

        rvDownloaded.setItemAnimator(animator);

        downloadedTaskAdapter.setExpandableItemManager(mRecyclerViewExpandableItemManager);

        // NOTE:
        // The initialization order is very important! This order determines the priority of touch event handling.
        //
        // priority: TouchActionGuard > Swipe > DragAndDrop
        mRecyclerViewTouchActionGuardManager.attachRecyclerView(rvDownloaded);
        mRecyclerViewSwipeManager.attachRecyclerView(rvDownloaded);
        mRecyclerViewDragDropManager.attachRecyclerView(rvDownloaded);
        mRecyclerViewExpandableItemManager.attachRecyclerView(rvDownloaded);

        downloadedTaskAdapter.setOnItemClickListener(new DownloadedTaskAdapter.OnItemClickListener() {
            @Override
            public void onGroupClick(View v, int groupPosition) {
                // 点击分类（如果是新建按钮则创建，否则展开）
                if (groupPosition == downloadedTaskAdapter.getGroupCount() - 1) {
                    OpenUiSheet.showInput(DownloadActivity.this, "新建分组", null,
                            "输入分组名称", "", false, "创建", title -> {
                                CollectionGroup group = new CollectionGroup(0, title);
                                int gid = holder.addDlGroup(group);
                                group.gid = gid;
                                group.index = gid;
                                holder.updateDlGroupIndex(group);
                                downloadedTaskAdapter.getDataProvider().setDataSet(holder.getDownloadedTasksFromDB());
                                downloadedTaskAdapter.notifyDataSetChanged();
                            });
                } else {
                    mRecyclerViewExpandableItemManager.notifyGroupItemChanged(groupPosition);
                }
            }

            @Override
            public boolean onGroupLongClick(View v, final int groupPosition) {
                if (mRecyclerViewDragDropManager.isDragging())
                    return true;
                // 分类上长按，选择操作
                ExpandableDataProvider<CollectionGroup, DownloadTask> provider = downloadedTaskAdapter.getDataProvider();
                final CollectionGroup group = provider.getGroupItem(groupPosition);
                OpenUiSheet.showOptions(DownloadActivity.this, "分组操作",
                        new CharSequence[]{"重命名分组", "删除分组"}, -1, i -> {
                            if (i == 0) {
                                OpenUiSheet.showInput(DownloadActivity.this, "重命名分组", null,
                                        "输入新的分组名称", group.title, false, "保存", title -> {
                                            group.title = title;
                                            holder.updateDlGroup(group);
                                            downloadedTaskAdapter.notifyDataSetChanged();
                                        });
                            } else if (i == 1) {
                                OpenUiSheet.showConfirm(DownloadActivity.this, "删除分组",
                                        "删除后将无法恢复，确定要继续吗？", "删除", true, () -> {
                                            holder.deleteDlGroup(group);
                                            downloadedTaskAdapter.getDataProvider().removeGroupItem(groupPosition);
                                            downloadedTaskAdapter.notifyDataSetChanged();
                                        });
                            }
                        });
                return true;
            }

            @Override
            public void onItemClick(View v, int groupPosition, int childPosition) {
                try {
                    ExpandableDataProvider<CollectionGroup, DownloadTask> provider = downloadedTaskAdapter.getDataProvider();
                    DownloadTask task = provider.getChildItem(groupPosition, childPosition);
                    HViewerApplication.temp = task;
                    Intent intent = new Intent(DownloadActivity.this, DownloadTaskActivity.class);
                    startActivity(intent);
                } catch (IndexOutOfBoundsException e) {
                    e.printStackTrace();
                }
            }

            @Override
            public boolean onItemLongClick(View v, final int groupPosition, final int childPosition) {
                return false;
            }

        });

        downloadedTaskAdapter.setOnItemEventListener(new DownloadedTaskAdapter.OnItemEventListener() {
            @Override
            public void onGroupMove(int fromGroupPosition, int toGroupPosition) {
                ExpandableDataProvider<CollectionGroup, DownloadTask> provider = downloadedTaskAdapter.getDataProvider();
                int groupCount = downloadedTaskAdapter.getGroupCount() - 1;
                for (int m = 0; m < groupCount; m++) {
                    CollectionGroup group = provider.getGroupItem(m);
                    group.index = m + 1;
                    holder.updateDlGroupIndex(group);
                }
            }

            @Override
            public void onItemMove(int fromGroupPosition, int fromChildPosition, int toGroupPosition, int toChildPosition) {
                ExpandableDataProvider<CollectionGroup, DownloadTask> provider = downloadedTaskAdapter.getDataProvider();
                CollectionGroup group = provider.getGroupItem(toGroupPosition);
                DownloadTask task = provider.getChildItem(toGroupPosition, toChildPosition);
                task.collection.gid = group.gid;
                holder.updateDownloadItemIndex(task);
                updateGroupItemIndex(fromGroupPosition);
                if (fromGroupPosition != toGroupPosition)
                    updateGroupItemIndex(toGroupPosition);
            }

            @Override
            public void onItemRemoved(int groupPosition, int childPosition) {
                final ExpandableDataProvider<CollectionGroup, DownloadTask> provider = downloadedTaskAdapter.getDataProvider();
                final DownloadTask task = provider.getChildItem(groupPosition, childPosition);
                holder.deleteDownloadTask(task);
                downloadedTaskAdapter.getDataProvider().removeChildItem(groupPosition, childPosition);
                mRecyclerViewExpandableItemManager.notifyChildItemRemoved(groupPosition, childPosition);
                showDeleteTaskSheet(task, "撤销", () -> {
                    DownloadTask recoveredItem = provider.undoLastRemoval();
                    mRecyclerViewExpandableItemManager.notifyChildItemInserted(groupPosition, childPosition);
                    holder.addDownloadTask(recoveredItem);
                }, null);
            }

            private void updateGroupItemIndex(int groupPosition) {
                ExpandableDataProvider<CollectionGroup, DownloadTask> provider = downloadedTaskAdapter.getDataProvider();
                int childCount = downloadedTaskAdapter.getChildCount(groupPosition);
                for (int i = 0; i < childCount; i++) {
                    DownloadTask task = provider.getChildItem(groupPosition, i);
                    task.collection.index = i + 1;
                    holder.updateDownloadItemIndex(task);
                }
            }
        });
    }

    private synchronized void distinguishDownloadTasks() {
        manager.checkDownloadedTask();
        List<DownloadTask> downloadingTasks = manager.getDownloadingTasks();
        List<Pair<CollectionGroup, List<DownloadTask>>> downloadedTasks = manager.getDownloadedTasks();
        downloadingTaskAdapter.getDataProvider().setDataSet(downloadingTasks);
        downloadedTaskAdapter.getDataProvider().setDataSet(downloadedTasks);
        final boolean isDownloadingEmpty = downloadingTasks == null || downloadingTasks.isEmpty();
        runOnUiThread(() -> {
            downloadingTaskAdapter.notifyDataSetChanged();
            downloadedTaskAdapter.notifyDataSetChanged();
            if (emptyDownloadingView != null) {
                emptyDownloadingView.setVisibility(isDownloadingEmpty ? View.VISIBLE : View.GONE);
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
            if (intent.getAction().equals(DownloadService.ON_START) ||
                    intent.getAction().equals(DownloadService.ON_PROGRESS)) {
                downloadingTaskAdapter.notifyDataSetChanged();
            } else if (intent.getAction().equals(DownloadService.ON_PAUSE)) {
                startNextTaskInQueue();
            } else if (intent.getAction().equals(DownloadService.ON_FAILURE)) {
                String message = intent.getStringExtra("message");
                message = ("".equals(message)) ? "下载失败，请重试" : message;
                showSnackBar(message);
                downloadingTaskAdapter.notifyDataSetChanged();
            } else if (intent.getAction().equals(DownloadService.ON_COMPLETE)) {
                showSnackBar("任务下载成功");
                new Thread(() -> distinguishDownloadTasks()).start();
                startNextTaskInQueue();
            }
            Log.d("MyDownloadReceiver", intent.getAction());
        }

    }

}
