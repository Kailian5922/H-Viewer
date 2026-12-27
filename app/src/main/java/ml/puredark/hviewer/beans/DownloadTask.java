package ml.puredark.hviewer.beans;

import ml.puredark.hviewer.libraries.advrecyclerview.common.data.AbstractExpandableDataProvider;
import ml.puredark.hviewer.ui.dataproviders.AbstractDataProvider;

import static ml.puredark.hviewer.beans.DownloadItemStatus.STATUS_DOWNLOADED;

/**
 * Created by PureDark on 2016/8/15.
 */

public class DownloadTask  extends AbstractExpandableDataProvider.ChildData {
    public final static int STATUS_PAUSED = 1;
    public final static int STATUS_IN_QUEUE = 2;
    public final static int STATUS_GETTING = 3;
    public final static int STATUS_COMPLETED = 4;
    // 下载模式：照片+视频（默认，老任务无此字段 Gson 解析为 0）/ 只下照片 / 只下视频
    public final static int DOWNLOAD_ALL = 0;
    public final static int DOWNLOAD_PICTURES_ONLY = 1;
    public final static int DOWNLOAD_VIDEOS_ONLY = 2;
    public int did;
    public String path;
    public LocalCollection collection;
    public int status = STATUS_IN_QUEUE;
    public int downloadMode = DOWNLOAD_ALL;
    // 具体进度（瞬时值，不落盘）：当前阶段已下/总字节（总字节为估算，0=未知）与速度
    public transient long progressDownloadedBytes = 0;
    public transient long progressTotalBytes = 0;
    public transient long progressSpeedBps = 0;
    public transient String progressLabel = null;

    public boolean wantsPictures() {
        return downloadMode != DOWNLOAD_VIDEOS_ONLY;
    }

    public boolean wantsVideos() {
        return downloadMode != DOWNLOAD_PICTURES_ONLY;
    }

    public DownloadTask(int did, LocalCollection collection, String path) {
        this.did = did;
        this.path = path;
        this.collection = collection;
    }

    @Override
    public boolean equals(Object obj) {
        if ((obj instanceof DownloadTask)) {
            DownloadTask item = (DownloadTask) obj;
            return collection.equals(item.collection);
        }
        return false;
    }

    @Override
    public int getId() {
        return did;
    }

    public int getDownloadedPictureCount() {
        if (collection.pictures == null)
            return 0;
        int count = 0;
        for (int i = 0; i < collection.pictures.size(); i++) {
            Picture picture = collection.pictures.get(i);
            if (picture.status == STATUS_DOWNLOADED)
                count++;
        }
        return count;
    }

    public int getDownloadedVideoCount() {
        if (collection.videos == null)
            return 0;
        int count = 0;
        for (int i = 0; i < collection.videos.size(); i++) {
            Video video = collection.videos.get(i);
            if (video.status == STATUS_DOWNLOADED)
                count++;
        }
        return count;
    }

    @Override
    public long getChildId() {
        return did;
    }

    @Override
    public String getText() {
        return (collection!=null)?collection.title:"";
    }
}
