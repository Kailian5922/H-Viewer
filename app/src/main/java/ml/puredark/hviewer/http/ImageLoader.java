package ml.puredark.hviewer.http;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.provider.MediaStore;
import androidx.documentfile.provider.DocumentFile;
import android.text.TextUtils;
import android.widget.ImageView;

import com.facebook.common.executors.CallerThreadExecutor;
import com.facebook.common.memory.PooledByteBuffer;
import com.facebook.common.references.CloseableReference;
import com.facebook.datasource.BaseDataSubscriber;
import com.facebook.datasource.DataSource;
import com.facebook.drawee.backends.pipeline.Fresco;
import com.facebook.drawee.backends.pipeline.PipelineDraweeControllerBuilder;
import com.facebook.drawee.controller.ControllerListener;
import com.facebook.drawee.interfaces.DraweeController;
import com.facebook.drawee.view.SimpleDraweeView;
import com.facebook.imagepipeline.common.ImageDecodeOptions;
import com.facebook.imagepipeline.common.ImageDecodeOptionsBuilder;
import com.facebook.imagepipeline.common.ResizeOptions;
import com.facebook.imagepipeline.core.ImagePipeline;
import com.facebook.imagepipeline.datasource.BaseBitmapDataSubscriber;
import com.facebook.imagepipeline.image.CloseableImage;
import com.facebook.imagepipeline.request.ImageRequest;
import com.facebook.imagepipeline.request.ImageRequestBuilder;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.configs.ImagePipelineConfigBuilder;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.ui.customs.RetainingDataSourceSupplier;
import ml.puredark.hviewer.utils.DensityUtil;
import ml.puredark.hviewer.utils.MyThumbnailUtils;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import static ml.puredark.hviewer.HViewerApplication.getGson;

/**
 * Created by PureDark on 2016/9/2.
 */

public class ImageLoader {

    public interface ImageBytesCallback {
        void onSuccess(byte[] bytes);

        void onFailure(Throwable error);
    }

    /**
     * Fetch raw image bytes asynchronously using the shared image OkHttpClient
     * (Dispatcher/ConnectionPool/ProxySelector/WarpAwaitInterceptor + per-hop
     * ImageHeaderRegistry/WebView Cookie/cf_clearance UA). Also supports local
     * content:// and file:// URIs on the shared OkHttp dispatcher executor.
     */
    public static void fetchImageBytes(Context context, String url, String cookie, String referer, ImageBytesCallback callback) {
        if (callback == null) return;
        if (TextUtils.isEmpty(url)) {
            callback.onFailure(new IllegalArgumentException("Empty image URL"));
            return;
        }
        final Context appCtx = context != null ? context.getApplicationContext() : HViewerApplication.mContext;
        if (appCtx == null) {
            callback.onFailure(new IllegalStateException("Context unavailable"));
            return;
        }
        final OkHttpClient client = CoilSetup.getImageClient(appCtx);
        if (url.startsWith("http://") || url.startsWith("https://")) {
            final Request request;
            try {
                Request.Builder builder = new Request.Builder().url(url).get();
                if (!TextUtils.isEmpty(cookie)) {
                    builder.header("Cookie", cookie.trim());
                }
                if (!TextUtils.isEmpty(referer)) {
                    builder.header("Referer", referer.trim());
                }
                request = builder.build();
            } catch (IllegalArgumentException e) {
                callback.onFailure(e);
                return;
            }
            client.newCall(request).enqueue(new Callback() {
                @Override
                public void onFailure(Call call, IOException e) {
                    callback.onFailure(e);
                }

                @Override
                public void onResponse(Call call, Response response) {
                    try (Response res = response) {
                        if (!res.isSuccessful()) {
                            callback.onFailure(new IOException("Unexpected HTTP code " + res.code()));
                            return;
                        }
                        ResponseBody body = res.body();
                        if (body == null) {
                            callback.onFailure(new IOException("Empty response body"));
                            return;
                        }
                        byte[] bytes = body.bytes();
                        if (bytes.length == 0) {
                            callback.onFailure(new IOException("Empty image bytes"));
                            return;
                        }
                        callback.onSuccess(bytes);
                    } catch (Throwable t) {
                        callback.onFailure(t);
                    }
                }
            });
            return;
        }

        // Local file:// or content:// URI fallback
        client.dispatcher().executorService().execute(() -> {
            try {
                Uri uri = Uri.parse(url);
                InputStream in = appCtx.getContentResolver().openInputStream(uri);
                if (in == null && "file".equals(uri.getScheme()) && uri.getPath() != null) {
                    in = new FileInputStream(new File(uri.getPath()));
                }
                if (in == null) {
                    callback.onFailure(new IOException("Cannot open URI: " + url));
                    return;
                }
                try (InputStream is = in; ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[16 * 1024];
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        bos.write(buf, 0, n);
                    }
                    byte[] bytes = bos.toByteArray();
                    if (bytes.length == 0) {
                        callback.onFailure(new IOException("Empty local image: " + url));
                    } else {
                        callback.onSuccess(bytes);
                    }
                }
            } catch (Throwable t) {
                callback.onFailure(t);
            }
        });
    }

    private static void ensureFrescoInitialized(Context context) {
        if (!Fresco.hasBeenInitialized()) {
            synchronized (ImageLoader.class) {
                if (!Fresco.hasBeenInitialized()) {
                    Context appCtx = context != null ? context.getApplicationContext() : HViewerApplication.mContext;
                    if (appCtx != null) {
                        Fresco.initialize(appCtx, ImagePipelineConfigBuilder.getDefaultImagePipelineConfig(appCtx));
                    }
                }
            }
        }
    }

    public static void loadImageFromUrl(Context context, ImageView imageView, String url) {
        loadImageFromUrl(context, imageView, url, null, null, null);
    }

    public static void loadImageFromUrl(Context context, ImageView imageView, String url, String cookie) {
        loadImageFromUrl(context, imageView, url, cookie, null, null);
    }

    public static void loadImageFromUrl(Context context, ImageView imageView, String url, String cookie, String referer) {
        loadImageFromUrl(context, imageView, url, cookie, referer, null);
    }

    public static void loadImageFromUrl(Context context, ImageView imageView, String url, String cookie, String referer, boolean noCache) {
        loadImageFromUrl(context, imageView, url, cookie, referer, noCache, null);
    }

    public static void loadImageFromUrl(Context context, ImageView imageView, String url, String cookie, String referer, ControllerListener controllerListener) {
        loadImageFromUrl(context, imageView, url, cookie, referer, false, controllerListener);
    }

    private static void putHeadersIfNeeded(Uri uri, String cookie, String referer) {
        if (uri == null) return;
        String scheme = uri.getScheme();
        if (scheme == null || !scheme.startsWith("http")) return;
        if (TextUtils.isEmpty(cookie) && TextUtils.isEmpty(referer)) return;
        JsonObject header = new JsonObject();
        if (!TextUtils.isEmpty(cookie)) {
            header.addProperty("Cookie", cookie);
        }
        if (!TextUtils.isEmpty(referer)) {
            header.addProperty("Referer", referer);
        }
        MyOkHttpNetworkFetcher.putHeaders(uri, getGson().toJson(header));
    }

    public static void loadImageFromUrl(Context context, ImageView imageView, String url, String cookie, String referer, boolean noCache, ControllerListener controllerListener) {
        if (TextUtils.isEmpty(url)) {
            imageView.setImageURI(null);
            return;
        }
        ensureFrescoInitialized(context);
        Uri uri = Uri.parse(url);
        putHeadersIfNeeded(uri, cookie, referer);
        if (imageView instanceof SimpleDraweeView) {
            SimpleDraweeView draweeView = ((SimpleDraweeView) imageView);
            ImageRequestBuilder requestBuilder = ImageRequestBuilder.newBuilderWithSource(uri)
                    .setResizeOptions(new ResizeOptions(1080, 1920))
                    .setProgressiveRenderingEnabled(true);
            if (noCache)
                requestBuilder.disableDiskCache();
            ImageRequest request = requestBuilder.build();
            DraweeController controller = Fresco.newDraweeControllerBuilder()
                    .setCallerContext(context)
                    .setTapToRetryEnabled(true)
                    .setAutoPlayAnimations(true)
                    .setOldController(draweeView.getController())
                    .setControllerListener(controllerListener)
                    .setImageRequest(request)
                    .build();
            draweeView.setController(controller);
        }
    }

    public static RetainingDataSourceSupplier loadImageFromUrlRetainingImage(Context context, ImageView imageView, String url, String cookie, String referer, boolean noCache, ControllerListener controllerListener) {
        if (TextUtils.isEmpty(url)) {
            imageView.setImageURI(null);
            return null;
        }
        ensureFrescoInitialized(context);
        Uri uri = Uri.parse(url);
        putHeadersIfNeeded(uri, cookie, referer);
        if (imageView instanceof SimpleDraweeView) {
            SimpleDraweeView draweeView = ((SimpleDraweeView) imageView);
            RetainingDataSourceSupplier<CloseableReference<CloseableImage>> retainingSupplier = new RetainingDataSourceSupplier<>();
            PipelineDraweeControllerBuilder draweeControllerBuilder = Fresco.newDraweeControllerBuilder();
            draweeControllerBuilder.setDataSourceSupplier(retainingSupplier);
            DraweeController controller = draweeControllerBuilder
                    .setCallerContext(context)
                    .setTapToRetryEnabled(true)
                    .setAutoPlayAnimations(true)
                    .setOldController(draweeView.getController())
                    .setControllerListener(controllerListener)
                    .build();
            draweeView.setController(controller);
            ImageRequestBuilder requestBuilder = ImageRequestBuilder.newBuilderWithSource(uri)
                    .setResizeOptions(new ResizeOptions(1080, 1920));
            if (noCache)
                requestBuilder.disableDiskCache();
            ImageRequest request = requestBuilder.build();
            retainingSupplier.setSupplier(Fresco.getImagePipeline().getDataSourceSupplier(request, null, ImageRequest.RequestLevel.FULL_FETCH));
            return retainingSupplier;
        }
        return null;
    }

    public static void loadBitmapFromUrl(Context context, String url, String cookie, String referer, BaseBitmapDataSubscriber dataSubscriber) {
        if (TextUtils.isEmpty(url))
            return;
        ensureFrescoInitialized(context);
        Uri uri = Uri.parse(url);
        putHeadersIfNeeded(uri, cookie, referer);
        ImagePipeline imagePipeline = Fresco.getImagePipeline();
        ImageRequestBuilder builder = ImageRequestBuilder.newBuilderWithSource(uri);
        ImageRequest request = builder.build();
        DataSource<CloseableReference<CloseableImage>>
                dataSource = imagePipeline.fetchDecodedImage(request, context);
        dataSource.subscribe(dataSubscriber, CallerThreadExecutor.getInstance());
    }

    public static void loadResourceFromUrl(Context context, String url, String cookie, String referer, BaseDataSubscriber dataSubscriber) {
        if (TextUtils.isEmpty(url))
            return;
        Uri uri = Uri.parse(url);
        loadResourceFromUrl(context, uri, cookie, referer, dataSubscriber);
    }

    public static void loadResourceFromUrl(Context context, Uri uri, String cookie, String referer, BaseDataSubscriber dataSubscriber) {
        if (uri == null)
            return;
        ensureFrescoInitialized(context);
        putHeadersIfNeeded(uri, cookie, referer);
        ImagePipeline imagePipeline = Fresco.getImagePipeline();
        ImageRequestBuilder builder = ImageRequestBuilder.newBuilderWithSource(uri);
        ImageRequest request = builder.build();
        DataSource<CloseableReference<PooledByteBuffer>>
                dataSource = imagePipeline.fetchEncodedImage(request, context);
        dataSource.subscribe(dataSubscriber, CallerThreadExecutor.getInstance());
    }


    public static void loadThumbFromUrl(Context context, ImageView imageView, int resizeWidthDp, int resizeHeightDp, String url) {
        loadThumbFromUrl(context, imageView, resizeWidthDp, resizeHeightDp, url, null, null, null);
    }

    public static void loadThumbFromUrl(Context context, ImageView imageView, int resizeWidthDp, int resizeHeightDp, String url, String cookie) {
        loadThumbFromUrl(context, imageView, resizeWidthDp, resizeHeightDp, url, cookie, null, null);
    }

    public static void loadThumbFromUrl(Context context, ImageView imageView, int resizeWidthDp, int resizeHeightDp, String url, String cookie, String referer) {
        loadThumbFromUrl(context, imageView, resizeWidthDp, resizeHeightDp, url, cookie, referer, null);
    }

    public static void loadThumbFromUrl(Context context, ImageView imageView, int resizeWidthDp, int resizeHeightDp, String url, String cookie, String referer, ControllerListener controllerListener) {
        if (TextUtils.isEmpty(url)) {
            imageView.setImageURI(null);
            return;
        }
        ensureFrescoInitialized(context);
        Uri uri = Uri.parse(url);
        putHeadersIfNeeded(uri, cookie, referer);
        if (imageView instanceof SimpleDraweeView) {
            ImageDecodeOptions imageDecodeOptions = new ImageDecodeOptionsBuilder()
                    .setForceStaticImage(true)
                    .setDecodePreviewFrame(true)
                    .build();
            ImageRequest request = ImageRequestBuilder.newBuilderWithSource(uri)
                    .setResizeOptions(new ResizeOptions(DensityUtil.dp2px(context, resizeWidthDp), DensityUtil.dp2px(context, resizeHeightDp)))
                    .setImageDecodeOptions(imageDecodeOptions)
                    .setProgressiveRenderingEnabled(true)
                    .setLocalThumbnailPreviewsEnabled(true)
                    .build();
            DraweeController controller = Fresco.newDraweeControllerBuilder()
                    .setCallerContext(context)
                    .setTapToRetryEnabled(true)
                    .setAutoPlayAnimations(false)
                    .setOldController(((SimpleDraweeView) imageView).getController())
                    .setControllerListener(controllerListener)
                    .setImageRequest(request)
                    .build();
            ((SimpleDraweeView) imageView).setController(controller);
        }
    }

    public static void loadThumbnailForVideo(Context context, ImageView imageView, int resizeWidthDp, int resizeHeightDp, String filePath) {
        if (TextUtils.isEmpty(filePath)) {
            imageView.setImageURI(null);
            return;
        }

        new Thread(()->{
            DocumentFile thumbnailFile = null;
            try {
                final String decodedPath = Uri.decode(filePath);
                if (TextUtils.isEmpty(decodedPath)) return;
                int lastSlash = decodedPath.lastIndexOf("/");
                int rawLastSlash = filePath.lastIndexOf("/");
                if (lastSlash <= 0 || rawLastSlash < 0) return;
                int last2ndSlash = decodedPath.substring(0, lastSlash).lastIndexOf("/");
                if (last2ndSlash < 0) return;
                int lastDot = decodedPath.lastIndexOf(".");
                if (lastDot <= lastSlash) return;
                final String rootPath = filePath.substring(0, rawLastSlash);
                String dirName = decodedPath.substring(last2ndSlash + 1, lastSlash);
                final String fileName = decodedPath.substring(lastSlash + 1);
                final String thumbnailName = decodedPath.substring(lastSlash + 1, lastDot) + ".jpg";
                DocumentFile videoFile = FileHelper.getDocumentFile(fileName, rootPath, dirName);
                thumbnailFile = FileHelper.getDocumentFile(thumbnailName, rootPath, dirName);
                if ((thumbnailFile == null || !thumbnailFile.exists()) && videoFile != null) {
                    Bitmap bitmap = MyThumbnailUtils.createVideoThumbnail(context, videoFile.getUri(), MediaStore.Images.Thumbnails.MINI_KIND);
                    if (bitmap == null) return;
                    thumbnailFile = FileHelper.createFileIfNotExist(thumbnailName, rootPath, dirName);
                    if (thumbnailFile != null) {
                        FileHelper.saveBitmapToFile(bitmap, thumbnailFile);
                        final String tempPath = thumbnailFile.getUri().toString();
                        new Handler(context.getMainLooper()).post(()->
                                loadThumbFromUrl(context, imageView, resizeWidthDp, resizeHeightDp, tempPath));
                    }
                } else if (thumbnailFile != null) {
                    final String tempPath = thumbnailFile.getUri().toString();
                    new Handler(context.getMainLooper()).post(()->
                            loadThumbFromUrl(context, imageView, resizeWidthDp, resizeHeightDp, tempPath));
                }
            } catch (Exception e) {
                e.printStackTrace();
                if(thumbnailFile!=null)
                    thumbnailFile.delete();
            }
        }).start();

    }

}
