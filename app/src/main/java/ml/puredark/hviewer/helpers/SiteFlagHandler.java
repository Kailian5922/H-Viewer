package ml.puredark.hviewer.helpers;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.ImageView;

import com.facebook.datasource.DataSource;
import com.facebook.imagepipeline.datasource.BaseBitmapDataSubscriber;

import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.SiteTagHolder;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.adapters.PictureVideoAdapter.PictureViewHolder;

/**
 * Created by PureDark on 2016/9/5.
 */

public class SiteFlagHandler {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static void repeatedThumbnail(final Context context, final PictureViewHolder holder, String cookie, final int position, final Picture picture, final List<Picture> pictures) {
        holder.ivPicture.setImageBitmap(null);
        holder.ivPicture.setTag("pid=" + picture.pid);
        ImageLoader.loadBitmapFromUrl(context, picture.thumbnail, cookie, picture.referer, new BaseBitmapDataSubscriber() {
            @Override
            public void onNewResultImpl(@Nullable final Bitmap resource) {
                if (resource == null || resource.isRecycled())
                    return;
                try {
                    int count = 0;
                    if (pictures != null && picture.thumbnail != null) {
                        for (Picture pic : pictures) {
                            if (pic != null && picture.thumbnail.equals(pic.thumbnail))
                                count++;
                        }
                    }
                    if (count <= 0) count = 1;
                    final Bitmap bitmap;
                    int resW = resource.getWidth();
                    int resH = resource.getHeight();
                    if (resW <= 0 || resH <= 0) return;
                    if (resW >= resH) {
                        int width = resW / count;
                        int height = resH;
                        int startX = width * (position % count);
                        int startY = 0;
                        if (width > 0 && width * 2 > height) {
                            if (startX + width > resW)
                                width = resW - startX;
                            bitmap = (width > 0) ? Bitmap.createBitmap(resource, startX, startY, width, height) : null;
                        } else {
                            bitmap = resource.copy(resource.getConfig() != null ? resource.getConfig() : Bitmap.Config.ARGB_8888, false);
                        }
                    } else {
                        int width = resW;
                        int height = resH / count;
                        int startX = 0;
                        int startY = height * (position % count);
                        if (height > 0 && height * 2 > width) {
                            if (startY + height > resH)
                                height = resH - startY;
                            bitmap = (height > 0) ? Bitmap.createBitmap(resource, startX, startY, width, height) : null;
                        } else {
                            bitmap = resource.copy(resource.getConfig() != null ? resource.getConfig() : Bitmap.Config.ARGB_8888, false);
                        }
                    }
                    if (bitmap == null) return;
                    MAIN.post(() -> {
                        if (("pid=" + picture.pid).equals(holder.ivPicture.getTag())) {
                            holder.ivPicture.setImageBitmap(bitmap);
                            holder.ivPicture.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        }
                    });
                } catch (Exception e) {
                    // prevent exception of trying to use a recycled bitmap
                }
            }

            @Override
            public void onFailureImpl(DataSource dataSource) {
            }
        });
    }

    public static void preloadGallery(final Context context, final RecyclerView.Adapter adapter, final int position, final Site site, final Collection collection, final SiteTagHolder siteTagHolder) {
        final String url = site.getGalleryUrl(collection.idCode, 0, null);
        HViewerHttpClient.get(url, site.getHeaders(), new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (!(result instanceof String))
                    return;
                new Thread(() -> {
                    RuleParser.getCollectionDetail(collection, (String) result, site.galleryRule, url);
                    collection.preloaded = true;
                    if (collection.tags != null) {
                        for (Tag tag : collection.tags) {
                            if (tag != null) {
                                HViewerApplication.searchSuggestionHolder.addSearchSuggestion(tag.title);
                            }
                        }
                        if (siteTagHolder != null) {
                            synchronized (siteTagHolder) {
                                siteTagHolder.addTags(site.sid, collection.tags);
                            }
                        }
                    }

                    MAIN.post(() -> adapter.notifyItemChanged(position));
                }).start();
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
            }
        });
    }

}
