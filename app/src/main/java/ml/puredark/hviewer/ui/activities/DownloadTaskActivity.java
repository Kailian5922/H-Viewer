package ml.puredark.hviewer.ui.activities;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.support.design.widget.AppBarLayout;
import android.support.design.widget.CoordinatorLayout;
import android.support.v4.provider.DocumentFile;
import android.support.v7.widget.GridLayoutManager;
import android.support.v7.widget.OrientationHelper;
import android.support.v7.widget.RecyclerView;
import android.support.v7.widget.StaggeredGridLayoutManager;
import android.support.v7.widget.Toolbar;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.util.Linkify;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RatingBar;
import android.widget.TextView;

import com.github.clans.fab.FloatingActionButton;
import com.github.clans.fab.FloatingActionMenu;
import com.umeng.analytics.MobclickAgent;
import com.wuxiaolong.pullloadmorerecyclerview.PullLoadMoreRecyclerView;

import java.util.ArrayList;
import java.util.List;

import butterknife.BindView;
import butterknife.ButterKnife;
import butterknife.OnClick;
import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Comment;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.core.HtmlContentParser;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.adapters.CollectionTagAdapter;
import ml.puredark.hviewer.ui.adapters.CommentAdapter;
import ml.puredark.hviewer.ui.adapters.PictureVideoAdapter;
import ml.puredark.hviewer.ui.adapters.ViewPagerAdapter;
import ml.puredark.hviewer.ui.customs.AutoFitStaggeredGridLayoutManager;
import ml.puredark.hviewer.ui.customs.ExTabLayout;
import ml.puredark.hviewer.ui.customs.ExViewPager;
import ml.puredark.hviewer.ui.customs.WrappedGridLayoutManager;
import ml.puredark.hviewer.ui.dataproviders.ListDataProvider;
import ml.puredark.hviewer.ui.listeners.SwipeBackOnPageChangeListener;
import ml.puredark.hviewer.utils.DensityUtil;

public class DownloadTaskActivity extends BaseActivity {

    @BindView(R.id.coordinator_layout)
    CoordinatorLayout coordinatorLayout;
    @BindView(R.id.backdrop)
    ImageView backdrop;
    @BindView(R.id.toolbar)
    Toolbar toolbar;
    @BindView(R.id.tab_layout)
    ExTabLayout tabLayout;
    @BindView(R.id.view_pager)
    ExViewPager viewPager;
    @BindView(R.id.btn_return)
    ImageView btnReturn;
    @BindView(R.id.app_bar)
    AppBarLayout appBar;
    @BindView(R.id.fab_menu)
    FloatingActionMenu fabMenu;
    @BindView(R.id.fab_download)
    FloatingActionButton fabDownload;

    private DownloadTask task;

    private PullLoadMoreRecyclerView rvIndex;
    private RecyclerView rvComment;

    private PictureVideoAdapter pictureVideoAdapter;
    private CommentAdapter commentAdapter;

    // 动态 tab：embedVideo 站点有视频时插入「视频」tab（与在线图册一致）
    private List<View> pagerViews;
    private List<String> pagerTitles;
    private PictureVideoAdapter videoTabAdapter;
    private boolean videoTabAdded = false;
    private boolean reparsingVideos = false;
    private int pendingVideoIndex = -1;

    private CollectionViewHolder holder;
    private FavouriteHolder favouriteHolder;

    private int startPage;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_collection);
        ButterKnife.bind(this);
        MDStatusBarCompat.setCollapsingToolbar(this, coordinatorLayout, appBar, backdrop, toolbar);

        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.KITKAT) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) toolbar.getLayoutParams();
            lp.height = (int) (getResources().getDimension(R.dimen.tool_bar_height));
            lp.topMargin = MDStatusBarCompat.getStatusBarHeight(this);
            toolbar.setLayoutParams(lp);
        }

        setContainer(coordinatorLayout);

        /* 为返回按钮加载图标 */
        setReturnButton(btnReturn);
        setAppBar(appBar);
        setFabMenu(fabMenu);

        //获取传递过来的Collection实例
        if (HViewerApplication.temp instanceof DownloadTask)
            task = (DownloadTask) HViewerApplication.temp;

        //获取失败则结束此界面
        if (task == null || task.collection == null) {
            finish();
            return;
        }

        favouriteHolder = new FavouriteHolder(this);

        //解析URL模板
        parseUrl(task.collection.site.galleryUrl);

        toolbar.setTitle(task.collection.title);
        setSupportActionBar(toolbar);

        setCover(task.collection);

        initCover(task.collection.cover);
        initTabAndViewPager();
        refreshDescription();
        fabDownload.setVisibility(View.GONE);
    }

    private void parseUrl(String url) {
        String pageStr = RuleParser.parseUrl(url).get("page");
        try {
            if (pageStr == null) {
                startPage = 0;
            } else {
                String[] pageStrs = pageStr.split(":");
                if (pageStrs.length > 1) {
                    startPage = Integer.parseInt(pageStrs[0]);
                } else {
                    startPage = Integer.parseInt(pageStr);
                }
            }
        } catch (NumberFormatException e) {
            startPage = 0;
        }
    }

    private void initCover(String cover) {
        if (cover != null) {
            ImageLoader.loadImageFromUrl(this, backdrop, cover);
        }
    }

    private void setCover(LocalCollection collection) {
        if (collection == null)
            return;
        if (collection.pictures != null) {
            if (collection.pictures.size() > 0)
                collection.cover = collection.pictures.get(0).thumbnail;
        }
    }

    private void initTabAndViewPager() {
        //初始化Tab和ViewPager
        List<View> views = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        pagerViews = views;
        pagerTitles = titles;
        titles.add("目录");
        View viewIndex = getLayoutInflater().inflate(R.layout.view_collection_index, null);
        views.add(viewIndex);
        titles.add("详情");
        View viewDescription = getLayoutInflater().inflate(R.layout.view_collection_desciption, null);
        views.add(viewDescription);
        View viewComment = null;
        if (commentEnabled()) {
            titles.add("评论");
            viewComment = getLayoutInflater().inflate(R.layout.view_collection_comment, null);
            views.add(viewComment);
        }

        holder = new CollectionViewHolder(viewDescription);

        ViewPagerAdapter viewPagerAdapter = new ViewPagerAdapter(views, titles);
        viewPager.setAdapter(viewPagerAdapter);
        tabLayout.setupWithViewPager(viewPager);
        viewPager.addOnPageChangeListener(new SwipeBackOnPageChangeListener(this));

        //初始化相册目录
        rvIndex = (PullLoadMoreRecyclerView) viewIndex.findViewById(R.id.rv_index);
        if (task.collection.pictures == null)
            task.collection.pictures = new ArrayList<>();
        if (task.collection.videos == null)
            task.collection.videos = new ArrayList<>();
        pictureVideoAdapter = new PictureVideoAdapter(this, new ListDataProvider(task.collection.pictures), new ListDataProvider(task.collection.videos));
        pictureVideoAdapter.setCookie(task.collection.site.cookie);
        rvIndex.setAdapter(pictureVideoAdapter);

        rvIndex.getRecyclerView().addOnScrollListener(new PictureVideoAdapter.ScrollDetector() {
            @Override
            public void onScrollUp() {
                fabMenu.hideMenu(true);
            }

            @Override
            public void onScrollDown() {
                fabMenu.showMenu(true);
            }
        });

        rvIndex.getRecyclerView().setClipToPadding(false);
        rvIndex.getRecyclerView().setPadding(
                DensityUtil.dp2px(this, 8),
                DensityUtil.dp2px(this, 16),
                DensityUtil.dp2px(this, 8),
                DensityUtil.dp2px(this, 16));

        pictureVideoAdapter.setOnItemClickListener((v, position) -> {
            if (position < pictureVideoAdapter.getPictureSize())
                openPictureViewerActivity(position);
            else
                openVideoViewerActivity(position);
        });

        // embedVideo：下载时视频条目（embed URL）已随任务 JSON 落盘，直接加视频 tab；
        // 老下载若没存视频/地址为空，从详情页重新解析补回
        if (isEmbedVideoSite()) {
            if (pictureVideoAdapter.getVideoSize() > 0)
                addVideoTab();
            if (needsVideoReparse())
                reparseVideos();
        }

        //根据item宽度自动设置spanCount
        GridLayoutManager layoutManager = new WrappedGridLayoutManager(this, 6);
        rvIndex.getRecyclerView().setLayoutManager(layoutManager);
        pictureVideoAdapter.setLayoutManager(layoutManager);
        rvIndex.setPullRefreshEnable(false);
        rvIndex.setPushRefreshEnable(false);

        if (viewComment != null) {
            //初始化评论列表
            rvComment = (RecyclerView) viewComment.findViewById(R.id.rv_comment);
            List<Comment> comments = new ArrayList<>();
            commentAdapter = new CommentAdapter(this, new ListDataProvider(comments));
            commentAdapter.setCookie(task.collection.site.cookie);
            rvComment.setAdapter(commentAdapter);

            //禁用下拉刷新和加载更多（暂时）
//            rvComment.setPullRefreshEnable(false);
//            rvComment.setPushRefreshEnable(false);
        }
    }

    private void openPictureViewerActivity(int position) {
        HViewerApplication.temp = this;
        HViewerApplication.temp2 = task.collection.site;
        HViewerApplication.temp3 = task.collection;
        HViewerApplication.temp4 = task.collection.pictures;
        Intent intent = new Intent(this, PictureViewerActivity.class);
        intent.putExtra("position", position);
        startActivity(intent);
    }

    private boolean isEmbedVideoSite() {
        return task.collection.site != null
                && task.collection.site.hasFlag(Site.FLAG_EMBED_VIDEO);
    }

    private boolean needsVideoReparse() {
        if (task.collection.videos == null || task.collection.videos.size() == 0)
            return true;
        for (Video video : task.collection.videos) {
            if (video == null || TextUtils.isEmpty(video.content)
                    || !video.content.startsWith("http"))
                return true;
        }
        return false;
    }

    // embedVideo 站点且有视频时，在目录与详情之间插入独立「视频」tab（与在线图册一致）
    private void addVideoTab() {
        if (videoTabAdded || pagerViews == null || pictureVideoAdapter == null)
            return;
        videoTabAdded = true;
        View viewVideo = getLayoutInflater().inflate(R.layout.view_collection_index, null);
        PullLoadMoreRecyclerView rvVideo = (PullLoadMoreRecyclerView) viewVideo.findViewById(R.id.rv_index);
        // 与目录共用同一视频数据源，重新解析补回后只需 notify
        videoTabAdapter = new PictureVideoAdapter(this,
                new ListDataProvider(new ArrayList<Picture>()),
                pictureVideoAdapter.getVideoDataProvider());
        videoTabAdapter.setCookie(task.collection.site.cookie);
        rvVideo.setAdapter(videoTabAdapter);
        rvVideo.getRecyclerView().setClipToPadding(false);
        rvVideo.getRecyclerView().setPadding(
                DensityUtil.dp2px(this, 8),
                DensityUtil.dp2px(this, 16),
                DensityUtil.dp2px(this, 8),
                DensityUtil.dp2px(this, 16));
        GridLayoutManager layoutManager = new WrappedGridLayoutManager(this, 6);
        rvVideo.getRecyclerView().setLayoutManager(layoutManager);
        videoTabAdapter.setLayoutManager(layoutManager);
        rvVideo.setPullRefreshEnable(false);
        rvVideo.setPushRefreshEnable(false);
        videoTabAdapter.setOnItemClickListener((v, position) -> openVideoViewerByIndex(position));

        int curr = viewPager.getCurrentItem();
        pagerViews.add(1, viewVideo);
        pagerTitles.add(1, "视频");
        viewPager.setAdapter(new ViewPagerAdapter(pagerViews, pagerTitles));
        tabLayout.setupWithViewPager(viewPager);
        fixTabIcons();
        viewPager.setOffscreenPageLimit(3);
        viewPager.setCurrentItem(curr >= 1 ? curr + 1 : curr, false);
    }

    // ExTabLayout 按位置取图标，插入视频 tab 后位置错位，按标题重新设置
    private void fixTabIcons() {
        for (int i = 0; i < tabLayout.getTabCount(); i++) {
            android.support.design.widget.TabLayout.Tab tab = tabLayout.getTabAt(i);
            if (tab == null || tab.getText() == null)
                continue;
            String title = tab.getText().toString();
            if ("目录".equals(title))
                tab.setIcon(R.drawable.selector_gallery);
            else if ("视频".equals(title))
                tab.setIcon(R.drawable.ic_play_arrow_primary_dark);
            else if ("详情".equals(title))
                tab.setIcon(R.drawable.selector_description);
            else if ("评论".equals(title))
                tab.setIcon(R.drawable.selector_comment);
        }
    }

    private String galleryUrl() {
        Site site = task.collection.site;
        try {
            return site.getGalleryUrl(task.collection.idCode, startPage, task.collection.pictures);
        } catch (Exception e) {
            return site.indexUrl;
        }
    }

    // 老下载没存 embed 视频地址时，从详情页重新解析补回并落盘，下次打开直接可用
    private void reparseVideos() {
        if (reparsingVideos || !isEmbedVideoSite()
                || task.collection.site.galleryRule == null)
            return;
        reparsingVideos = true;
        final Site site = task.collection.site;
        final String url = galleryUrl();
        HViewerHttpClient.get(url, site.disableHProxy, site.getHeaders(),
                site.hasFlag(Site.FLAG_POST_GALLERY), new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        reparsingVideos = false;
                        if (result == null || isFinishing()) {
                            onReparseFailed();
                            return;
                        }
                        // 解析进临时对象，只取 videos，避免覆盖本地图片路径等已下载数据
                        Collection temp = new Collection(task.collection.cid);
                        temp.idCode = task.collection.idCode;
                        temp.title = task.collection.title;
                        RuleParser.getCollectionDetail(temp, (String) result, site.galleryRule, url);
                        if (temp.videos == null || temp.videos.size() == 0) {
                            onReparseFailed();
                            return;
                        }
                        task.collection.videos.clear();
                        task.collection.videos.addAll(temp.videos);
                        pictureVideoAdapter.notifyDataSetChanged();
                        if (!videoTabAdded)
                            addVideoTab();
                        else if (videoTabAdapter != null)
                            videoTabAdapter.notifyDataSetChanged();
                        persistTask();
                        if (pendingVideoIndex >= 0) {
                            int index = pendingVideoIndex;
                            pendingVideoIndex = -1;
                            openVideoViewerByIndex(index);
                        }
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        reparsingVideos = false;
                        onReparseFailed();
                    }
                });
    }

    private void onReparseFailed() {
        if (pendingVideoIndex >= 0) {
            pendingVideoIndex = -1;
            if (!isFinishing())
                showSnackBar("视频地址获取失败，请检查网络后重试");
        }
    }

    private void persistTask() {
        try {
            if (task.did > 0)
                new DownloadTaskHolder(this).updateDownloadTasks(task);
            if (!TextUtils.isEmpty(task.path) && task.path.contains("/")) {
                String rootPath = task.path.substring(0, task.path.lastIndexOf("/"));
                String dirName = task.path.substring(task.path.lastIndexOf("/") + 1);
                FileHelper.createFileIfNotExist("detail.txt", rootPath, dirName);
                FileHelper.writeString(HViewerApplication.getGson().toJson(task),
                        "detail.txt", rootPath, dirName);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void openVideoViewerActivity(int position) {
        openVideoViewerByIndex(position - pictureVideoAdapter.getPictureSize());
    }

    private void openVideoViewerByIndex(int videoIndex) {
        if (videoIndex < 0 || videoIndex >= pictureVideoAdapter.getVideoSize())
            return;
        Video video = (Video) pictureVideoAdapter.getVideoDataProvider().getItem(videoIndex);
        if (isEmbedVideoSite() && video != null && video.vlink != null
                && (video.vlink.startsWith("file://") || video.vlink.startsWith("content://"))) {
            // 已真下载到本地：本地播放
            if (video.vlink.startsWith("file://")) {
                HViewerApplication.temp = video;
                Intent intent = new Intent(this, VideoViewerActivity.class);
                intent.putExtra("localVideo", video.vlink);
                startActivity(intent);
            } else {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.setDataAndType(Uri.parse(video.vlink), "video/*");
                    intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(Intent.createChooser(intent, "选择播放器"));
                } catch (Exception e) {
                    showSnackBar("无法打开本地视频");
                }
            }
            return;
        }
        if (isEmbedVideoSite()) {
            // 未下载本地文件：走在线 embed 播放（Referer iframe 壳）
            if (video != null && !TextUtils.isEmpty(video.content)
                    && video.content.startsWith("http")) {
                HViewerApplication.temp = video;
                Intent intent = new Intent(this, VideoViewerActivity.class);
                intent.putExtra("embedVideo", true);
                intent.putExtra("embedReferer", galleryUrl());
                startActivity(intent);
            } else {
                pendingVideoIndex = videoIndex;
                showSnackBar("正在重新获取视频地址…");
                reparseVideos();
                if (!reparsingVideos)
                    onReparseFailed();
            }
            return;
        }
        if (video.vlink == null) {
            showSnackBar("视频为空，可能下载失败");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            Uri uri = Uri.parse(video.vlink);
            DocumentFile docFile = DocumentFile.fromSingleUri(this, uri);
            intent.setDataAndType(docFile.getUri(), "video/mp4");
            intent.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "选择播放器"));
        } catch (Exception e) {
            showSnackBar("无法打开，下载路径需要设置为content://协议");
        }
    }

    private boolean commentEnabled() {
        if (task.collection.site.galleryRule == null)
            return false;
        else
            return (task.collection.site.galleryRule.commentRule != null &&
                    task.collection.site.galleryRule.commentRule.item != null &&
                    task.collection.site.galleryRule.commentRule.author != null &&
                    task.collection.site.galleryRule.commentRule.content != null)
                    || (task.collection.site.galleryRule.commentItem != null &&
                    task.collection.site.galleryRule.commentAuthor != null &&
                    task.collection.site.galleryRule.commentContent != null);
    }

    private void refreshDescription() {
        toolbar.setTitle(task.collection.title);
        holder.tvTitle.setText(task.collection.title);
        holder.tvUploader.setText(task.collection.uploader);
        holder.tvCategory.setText(task.collection.category);
        CollectionTagAdapter adapter = (CollectionTagAdapter) holder.rvTags.getAdapter();
        if (task.collection.tags != null) {
            adapter.getDataProvider().clear();
            adapter.getDataProvider().addAll(task.collection.tags);
        }
        adapter.setOnItemClickListener((v, position) -> {
            if (task.collection.tags != null) {
                Tag tag = adapter.getDataProvider().getItem(position);
                Intent intent = new Intent(DownloadTaskActivity.this, MainActivity.class);
                intent.setAction("search");
                intent.putExtra("tag", tag);
                startActivity(intent);
                this.finish();
            }
        });
        adapter.notifyDataSetChanged();
        holder.rbRating.setRating(task.collection.rating);
        holder.tvSubmittime.setText(task.collection.datetime);
        String url = task.collection.site.getGalleryUrl(task.collection.idCode, 0, task.collection.pictures);
        if (task.collection.description != null)
            holder.tvDescription.setText(HtmlContentParser.getClickableHtml(this, task.collection.description, url, source -> new BitmapDrawable()));
    }

    @OnClick(R.id.btn_return)
    void back() {
        onBackPressed();
    }

    @OnClick(R.id.fab_browser)
    void fab_browser() {
        final String url = task.collection.site.getGalleryUrl(task.collection.idCode, startPage, pictureVideoAdapter.getPictureDataProvider().getItems());
        Intent intent = new Intent();
        intent.setAction("android.intent.action.VIEW");
        Uri content_url = Uri.parse(url);
        intent.setData(content_url);
        try {
            startActivity(intent);
        }catch (ActivityNotFoundException e){
            ClipboardManager myClipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            myClipboard.setPrimaryClip(ClipData.newPlainText("url", url));
            showSnackBar("没有可调用的浏览器，网址已复制到剪贴板");
        }
        // 统计打开浏览器访问次数
        MobclickAgent.onEvent(HViewerApplication.mContext, "SwitchToBrowser");
    }

    @OnClick(R.id.fab_favor)
    void favor() {
        int cid = favouriteHolder.addFavourite(task.collection);
        if(cid>=0) {
            task.collection.cid = cid;
            showSnackBar("收藏成功！");
        }else{
            showSnackBar("图册已收藏！");
        }
        // 统计收藏次数
        MobclickAgent.onEvent(HViewerApplication.mContext, "FavorCollection");
    }

    @Override
    public void onResume() {
        super.onResume();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (favouriteHolder != null)
            favouriteHolder.onDestroy();
    }

    public class CollectionViewHolder {
        @BindView(R.id.tv_title)
        TextView tvTitle;
        @BindView(R.id.tv_uploader)
        TextView tvUploader;
        @BindView(R.id.tv_category)
        TextView tvCategory;
        @BindView(R.id.rv_tags)
        RecyclerView rvTags;
        @BindView(R.id.rb_rating)
        RatingBar rbRating;
        @BindView(R.id.tv_submittime)
        TextView tvSubmittime;
        @BindView(R.id.tv_description)
        TextView tvDescription;

        public CollectionViewHolder(View view) {
            ButterKnife.bind(this, view);
            rvTags.setAdapter(
                    new CollectionTagAdapter(
                            new ListDataProvider<>(
                                    new ArrayList<>()
                            )
                    )
            );
            StaggeredGridLayoutManager layoutManager =
                    new AutoFitStaggeredGridLayoutManager(getApplicationContext(), OrientationHelper.HORIZONTAL);
            rvTags.setLayoutManager(layoutManager);
            tvDescription.setAutoLinkMask(Linkify.EMAIL_ADDRESSES | Linkify.WEB_URLS);
            tvDescription.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }
}
