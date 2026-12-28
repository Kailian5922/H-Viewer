package ml.puredark.hviewer.ui.adapters;

import android.content.Context;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.OrientationHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.RatingBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.balysv.materialripple.MaterialRippleLayout;
import com.gc.materialdesign.views.ProgressBarDeterminate;

import java.util.ArrayList;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.DownloadItemStatus;
import ml.puredark.hviewer.beans.DownloadTask;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.dataproviders.ListDataProvider;

public class DownloadingTaskAdapter extends RecyclerView.Adapter<DownloadingTaskAdapter.DownloadTaskViewHolder> {
    private final static int VIEW_TYPE_DOWNLOADING = 1;
    private final static int VIEW_TYPE_DOWNLOADED = 2;
    private Context context;
    private ListDataProvider<DownloadTask> mProvider;
    private OnItemClickListener mItemClickListener;

    public DownloadingTaskAdapter(Context context, ListDataProvider<DownloadTask> mProvider) {
        this.mProvider = mProvider;
        setHasStableIds(false);
        this.context = context;
    }

    @Override
    public DownloadTaskViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        if (viewType == VIEW_TYPE_DOWNLOADING) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_download_task, parent, false);
            return new DownloadingTaskViewHolder(v);
        } else if (viewType == VIEW_TYPE_DOWNLOADED) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_collection, parent, false);
            return new DownloadedTaskViewHolder(v);
        }
        return null;
    }

    @Override
    public void onBindViewHolder(DownloadTaskViewHolder viewHolder, int position) {
        DownloadTask task = mProvider.getItem(position);
        checkSiteFlags(viewHolder, task.collection.site);
        if (viewHolder instanceof DownloadingTaskViewHolder) {
            DownloadingTaskViewHolder holder = (DownloadingTaskViewHolder) viewHolder;
            if(!task.collection.cover.equals(holder.ivCover.getTag())) {
                holder.ivCover.setTag(holder.ivCover);
                ImageLoader.loadImageFromUrl(context, holder.ivCover, task.collection.cover, null);
            }
            holder.tvTitle.setText(task.collection.title);
            holder.tvUploader.setText(task.collection.uploader);
            holder.tvCategory.setText(task.collection.category);
            holder.rbRating.setRating(task.collection.rating);
            holder.tvSubmittime.setText(task.collection.datetime);
            int percent = 0;
            // embedVideo 站点图片+视频都真下载，计数合并；视频下载中按其百分比计入
            boolean embedVideo = task.collection.site != null
                    && task.collection.site.hasFlag(Site.FLAG_EMBED_VIDEO);
            if (!embedVideo && task.wantsVideos() && task.collection.videos != null && task.collection.videos.size() > 0) {
                for (Video video : task.collection.videos) {
                    if (video.status == DownloadItemStatus.STATUS_DOWNLOADING) {
                        percent = video.percent;
                        break;
                    } else if (video.status == DownloadItemStatus.STATUS_WAITING && percent == 0) {
                        percent = video.percent;
                    }
                }
                holder.tvCount.setText(task.getDownloadedVideoCount() + "/" + task.collection.videos.size());
            } else {
                int picSize = (task.wantsPictures() && task.collection.pictures != null)
                        ? task.collection.pictures.size() : 0;
                int videoSize = (embedVideo && task.wantsVideos() && task.collection.videos != null)
                        ? task.collection.videos.size() : 0;
                int size = picSize + videoSize;
                int done = (task.wantsPictures() ? task.getDownloadedPictureCount() : 0)
                        + ((embedVideo && task.wantsVideos()) ? task.getDownloadedVideoCount() : 0);
                float progress = done;
                if (embedVideo && task.wantsVideos() && task.collection.videos != null) {
                    for (Video video : task.collection.videos) {
                        if (video.status == DownloadItemStatus.STATUS_DOWNLOADING)
                            progress += video.percent / 100f;
                    }
                }
                holder.tvCount.setText(done + "/" + size);
                percent = (size > 0) ? Math.round(progress * 100 / size) : 0;
            }
            holder.tvPercentage.setText(percent + "%");
            holder.progressBar.setProgress(percent);
            // 具体进度：已下/总大小 + 速度（总大小为估算）
            if (task.progressDownloadedBytes > 0) {
                StringBuilder detail = new StringBuilder();
                if (task.progressLabel != null)
                    detail.append(task.progressLabel).append(' ');
                detail.append(formatBytes(task.progressDownloadedBytes));
                if (task.progressTotalBytes > task.progressDownloadedBytes)
                    detail.append(" / 约 ").append(formatBytes(task.progressTotalBytes));
                if (task.status == DownloadTask.STATUS_GETTING && task.progressSpeedBps > 0)
                    detail.append(" · ").append(formatBytes(task.progressSpeedBps)).append("/s");
                holder.tvProgressDetail.setText(detail.toString());
                holder.tvProgressDetail.setVisibility(View.VISIBLE);
            } else {
                holder.tvProgressDetail.setVisibility(View.GONE);
            }
            int resID = R.drawable.ic_play_arrow_primary_dark;
            switch (task.status) {
                case DownloadTask.STATUS_PAUSED:
                    resID = R.drawable.ic_play_arrow_primary_dark;
                    break;
                case DownloadTask.STATUS_GETTING:
                    resID = R.drawable.ic_pause_primary_dark;
                    break;
                case DownloadTask.STATUS_IN_QUEUE:
                    resID = R.drawable.ic_next_download_primary_dark;
                    break;
            }
            holder.btnStartPause.setImageResource(resID);
        } else if (viewHolder instanceof DownloadedTaskViewHolder) {
            DownloadedTaskViewHolder holder = (DownloadedTaskViewHolder) viewHolder;
            if(!task.collection.cover.equals(holder.ivCover.getTag())) {
                holder.ivCover.setTag(holder.ivCover);
                ImageLoader.loadImageFromUrl(context, holder.ivCover, task.collection.cover, null);
            }
            holder.tvTitle.setText(task.collection.title);
            holder.tvUploader.setText(task.collection.uploader);
            holder.tvCategory.setText(task.collection.category);
            CollectionTagAdapter adapter = (CollectionTagAdapter) holder.rvTags.getAdapter();
            if (adapter != null) {
                adapter.getDataProvider().clear();
                if (task.collection.tags != null)
                    adapter.getDataProvider().addAll(task.collection.tags);
            }
            holder.rbRating.setRating(task.collection.rating);
            holder.tvSubmittime.setText(task.collection.datetime);
        }
    }

    static String formatBytes(long bytes) {
        if (bytes < 1024)
            return bytes + " B";
        if (bytes < 1024 * 1024)
            return String.format("%.0f KB", bytes / 1024f);
        if (bytes < 1024L * 1024 * 1024)
            return String.format("%.1f MB", bytes / 1024f / 1024f);
        return String.format("%.2f GB", bytes / 1024f / 1024f / 1024f);
    }

    private void checkSiteFlags(DownloadTaskViewHolder holder, Site site) {
        if (site.hasFlag(Site.FLAG_NO_COVER)) {
            holder.layoutCover.setVisibility(View.GONE);
        }
        if (site.hasFlag(Site.FLAG_NO_TITLE)) {
            holder.tvTitle.setVisibility(View.GONE);
            if (holder.rvTags != null) {
                holder.rvTags.setLayoutManager(new StaggeredGridLayoutManager(3, OrientationHelper.HORIZONTAL));
            }
        }
        if (site.hasFlag(Site.FLAG_NO_RATING)) {
            holder.rbRating.setVisibility(View.GONE);
        }
        if (site.hasFlag(Site.FLAG_NO_TAG) && holder.rvTags != null) {
            holder.tvTitle.setMaxLines(2);
            holder.rvTags.setVisibility(View.GONE);
            holder.rvTags.setAdapter(
                    new CollectionTagAdapter(new ListDataProvider<>(new ArrayList()))
            );
        }
    }

    @Override
    public int getItemCount() {
        return (mProvider == null) ? 0 : mProvider.getCount();
    }

    @Override
    public long getItemId(int position) {
        return (mProvider == null) ? 0 : mProvider.getItem(position).getId();
    }

    @Override
    public int getItemViewType(int position) {
        DownloadTask task = mProvider.getItem(position);
        return (task.status == DownloadTask.STATUS_COMPLETED) ? VIEW_TYPE_DOWNLOADED : VIEW_TYPE_DOWNLOADING;
    }

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.mItemClickListener = listener;
    }

    public ListDataProvider getDataProvider() {
        return mProvider;
    }

    public void setDataProvider(ListDataProvider mProvider) {
        this.mProvider = mProvider;
    }

    public interface OnItemClickListener {
        void onItemClick(View v, int position);

        boolean onItemLongClick(View v, int position);
    }

    class DownloadTaskViewHolder extends RecyclerView.ViewHolder {
        MaterialRippleLayout rippleLayout;
        RelativeLayout layoutCover;
        ImageView ivCover;
        TextView tvTitle;
        TextView tvUploader;
        TextView tvCategory;
        @Nullable
        RecyclerView rvTags;
        RatingBar rbRating;
        TextView tvSubmittime;

        DownloadTaskViewHolder(View view) {
            super(view);
            rippleLayout = view.findViewById(R.id.ripple_layout);
            layoutCover = view.findViewById(R.id.layout_cover);
            ivCover = view.findViewById(R.id.iv_cover);
            tvTitle = view.findViewById(R.id.tv_title);
            tvUploader = view.findViewById(R.id.tv_uploader);
            tvCategory = view.findViewById(R.id.tv_category);
            rvTags = view.findViewById(R.id.rv_tags);
            rbRating = view.findViewById(R.id.rb_rating);
            tvSubmittime = view.findViewById(R.id.tv_submittime);
        }
    }

    class DownloadingTaskViewHolder extends DownloadTaskViewHolder {
        TextView tvCount;
        ImageView btnStartPause;
        TextView tvPercentage;
        ProgressBarDeterminate progressBar;
        TextView tvProgressDetail;

        DownloadingTaskViewHolder(View view) {
            super(view);
            tvCount = view.findViewById(R.id.tv_count);
            btnStartPause = view.findViewById(R.id.btn_start_pause);
            tvPercentage = view.findViewById(R.id.tv_percentage);
            progressBar = view.findViewById(R.id.progress_bar);
            tvProgressDetail = view.findViewById(R.id.tv_progress_detail);

            view.setOnClickListener(v -> {
                if (mItemClickListener != null && getAdapterPosition() >= 0 && getAdapterPosition() < getItemCount())
                    mItemClickListener.onItemClick(v, getAdapterPosition());
            });
            view.setOnLongClickListener(v -> mItemClickListener != null && getAdapterPosition() >= 0 && getAdapterPosition() < getItemCount()
                    && mItemClickListener.onItemLongClick(v, getAdapterPosition()));
            rippleLayout.setOnClickListener(v -> {
                if (mItemClickListener != null && getAdapterPosition() >= 0)
                    mItemClickListener.onItemClick(v, getAdapterPosition());
            });
            rippleLayout.setOnLongClickListener(v -> mItemClickListener != null && getAdapterPosition() >= 0 && getAdapterPosition() < getItemCount()
                    && mItemClickListener.onItemLongClick(v, getAdapterPosition()));
        }

    }

    class DownloadedTaskViewHolder extends DownloadTaskViewHolder {

        DownloadedTaskViewHolder(View view) {
            super(view);
            rvTags.setAdapter(
                    new CollectionTagAdapter(
                            new ListDataProvider<>(
                                    new ArrayList<Tag>()
                            )
                    )
            );
            view.setOnClickListener(v -> {
                if (mItemClickListener != null && getAdapterPosition() >= 0 && getAdapterPosition() < getItemCount())
                    mItemClickListener.onItemClick(v, getAdapterPosition());
            });
            view.setOnLongClickListener(v -> mItemClickListener != null && getAdapterPosition() >= 0 && getAdapterPosition() < getItemCount()
                    && mItemClickListener.onItemLongClick(v, getAdapterPosition()));
            rippleLayout.setOnClickListener(v -> {
                if (mItemClickListener != null && getAdapterPosition() >= 0)
                    mItemClickListener.onItemClick(v, getAdapterPosition());
            });
            rippleLayout.setOnLongClickListener(v -> mItemClickListener != null && getAdapterPosition() >= 0 && getAdapterPosition() < getItemCount()
                    && mItemClickListener.onItemLongClick(v, getAdapterPosition()));
        }

    }

}