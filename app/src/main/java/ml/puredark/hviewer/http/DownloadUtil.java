package ml.puredark.hviewer.http;

import android.os.Environment;
import androidx.annotation.NonNull;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class DownloadUtil {
    private OkHttpClient okHttpClient;

    public DownloadUtil(OkHttpClient okHttpClient) {
        this.okHttpClient = okHttpClient;
    }

    /**
     * @param url 下载连接
     * @param saveDir 储存下载文件的SDCard目录
     * @param listener 下载监听
     */
    public void download(final String url, final String saveDir, final OnDownloadListener listener) {
        if (url == null || !url.startsWith("http")) {
            if (listener != null) {
                listener.onDownloadFailed(new IllegalArgumentException("Invalid download URL"));
            }
            return;
        }
        Request request;
        try {
            request = new Request.Builder().url(url).build();
        } catch (IllegalArgumentException e) {
            if (listener != null) listener.onDownloadFailed(e);
            return;
        }
        okHttpClient.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                if (listener != null) listener.onDownloadFailed(e);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                InputStream is = null;
                byte[] buf = new byte[16 * 1024];
                int len;
                FileOutputStream fos = null;
                File file = null;
                boolean cancelled = false;
                try {
                    if (!response.isSuccessful() || response.body() == null) {
                        if (listener != null) {
                            listener.onDownloadFailed(new IOException("HTTP " + response.code()));
                        }
                        return;
                    }
                    String savePath = isExistDir(saveDir);
                    is = response.body().byteStream();
                    long total = response.body().contentLength();
                    file = new File(savePath, getNameFromUrl(url));
                    fos = new FileOutputStream(file);
                    long sum = 0;
                    while ((len = is.read(buf)) != -1) {
                        fos.write(buf, 0, len);
                        sum += len;
                        int progress = total > 0
                                ? (int) Math.min(100, (sum * 100L) / total)
                                : 0;
                        if (listener != null && !listener.onDownloading(progress, sum, total)) {
                            cancelled = true;
                            break;
                        }
                    }
                    fos.flush();
                    fos.close();
                    fos = null;
                    if (cancelled) {
                        if (file.exists()) {
                            //noinspection ResultOfMethodCallIgnored
                            file.delete();
                        }
                        return;
                    }
                    if (listener != null) listener.onDownloadSuccess(file);
                } catch (Exception e) {
                    if (fos != null) {
                        try { fos.close(); } catch (IOException ignored) {}
                        fos = null;
                    }
                    if (file != null && file.exists()) {
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                    }
                    if (listener != null) listener.onDownloadFailed(e);
                } finally {
                    try {
                        if (is != null) is.close();
                    } catch (IOException ignored) {}
                    try {
                        if (fos != null) fos.close();
                    } catch (IOException ignored) {}
                    try {
                        response.close();
                    } catch (Exception ignored) {}
                }
            }
        });
    }

    /**
     * 判断下载目录是否存在
     */
    private String isExistDir(String saveDir) throws IOException {
        File downloadFile = new File(saveDir);
        if (!downloadFile.exists() && !downloadFile.mkdirs() && !downloadFile.isDirectory()) {
            throw new IOException("Cannot create dir: " + saveDir);
        }
        return downloadFile.getAbsolutePath();
    }

    /**
     * 从下载连接中解析出文件名
     */
    @NonNull
    private String getNameFromUrl(String url) {
        int q = url.indexOf('?');
        String clean = q > 0 ? url.substring(0, q) : url;
        int slash = clean.lastIndexOf('/');
        String name = (slash >= 0 && slash + 1 < clean.length()) ? clean.substring(slash + 1) : "update.apk";
        return name.isEmpty() ? "update.apk" : name;
    }

    public interface OnDownloadListener {
        /**
         * 下载成功
         */
        void onDownloadSuccess(File file);

        /**
         * @param progress
         * 下载进度，返回boolean为是否继续下载，返回false则停止下载
         */
        boolean onDownloading(int progress, long downloadedBytes, long totalBytes);

        /**
         * 下载失败
         */
        void onDownloadFailed(Exception e);
    }
}
