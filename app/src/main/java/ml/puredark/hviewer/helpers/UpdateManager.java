package ml.puredark.hviewer.helpers;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Message;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.configs.ImagePipelineConfigBuilder;
import ml.puredark.hviewer.configs.UrlConfig;
import ml.puredark.hviewer.http.DownloadUtil;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.compose.UpdateDialogHost;

public class UpdateManager {

    private Context mContext;
    private String title = "新版本";
    private String updateMsg = "应用更新了哦，亲快下载吧~";
    private String apkUrl = null;
    private Dialog noticeDialog;
    private Dialog downloadDialog;
    private final UpdateDialogHost.ProgressState progressState = new UpdateDialogHost.ProgressState();
    private boolean interceptFlag = false;

    private String getCacheDirPath() {
        return ImagePipelineConfigBuilder.getDiskCacheDir(mContext).getAbsolutePath();
    }

    public UpdateManager(Context context, String apkUrl, String title, String updateMsg) {
        this.mContext = context;
        this.apkUrl = apkUrl;
        this.title = title;
        this.updateMsg = updateMsg;
    }

    public static void checkUpdate(final Context context) {
        String url = UrlConfig.updateUrl;
        HViewerHttpClient.get(url, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                try {
                    JsonObject version = new JsonParser().parse((String) result).getAsJsonObject();
                    boolean prerelease = version.get("prerelease").getAsBoolean();
                    if (prerelease)
                        return;
                    JsonArray assets = version.get("assets").getAsJsonArray();
                    if (assets.size() > 0) {
                        String oldVersion = HViewerApplication.getVersionName();
                        String newVersion = version.get("tag_name").getAsString().substring(1);
                        String url = assets.get(0).getAsJsonObject().get("browser_download_url").getAsString();
                        String detail = version.get("body").getAsString();
                        String regex = "\\[.*?\\]\\((.*?)\\)";
                        Pattern pattern = Pattern.compile(regex);
                        Matcher matcher = pattern.matcher(detail);
                        Logger.d("UpdateManager", detail);
                        if (matcher.find() && matcher.groupCount() > 0) {
                            url = matcher.group(1);
                            detail = detail.replaceAll(regex, "");
                        }
                        new UpdateManager(context, url, newVersion + "版本更新", detail)
                                .checkUpdateInfo(oldVersion, newVersion);
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
            }
        });
    }

    public static boolean compareVersion(String oldVersion, String newVersion) {
        if (newVersion == null || "".equals(newVersion)) return false;
        String[] l1 = newVersion.split("\\.");
        String[] l2 = oldVersion.split("\\.");
        int len = Math.max(l1.length, l2.length);
        for (int i = 0; i < len; i++) {
            int n1 = (l1.length > i) ? Integer.parseInt(l1[i]) : 0;
            int n2 = (l2.length > i) ? Integer.parseInt(l2[i]) : 0;
            if (n1 > n2) {
                return true;//需要更新
            } else if (n1 < n2) {
                return false;//不需要更新
            }
        }
        return false;
    }

    //外部接口让主Activity调用
    public boolean checkUpdateInfo(String oldVersion, String newVersion) {
        boolean update = compareVersion(oldVersion, newVersion);
        if (update)
            showNoticeDialog();
        return update;
    }

    private void showNoticeDialog() {
        if (!(mContext instanceof Activity)) return;
        noticeDialog = UpdateDialogHost.showNotice(
                (Activity) mContext, title, updateMsg, this::showDownloadDialog);
    }

    private void showDownloadDialog() {
        if (!(mContext instanceof Activity)) return;
        interceptFlag = false;
        progressState.update(0, "");
        downloadDialog = UpdateDialogHost.showDownload(
                (Activity) mContext, progressState, () -> interceptFlag = true);
        downloadApk();
    }

    /**
     * 下载apk
     */

    private void downloadApk() {
        HViewerHttpClient.getDownloadUtil().download(apkUrl, getCacheDirPath(), new DownloadUtil.OnDownloadListener() {
            @Override
            public void onDownloadSuccess(File file) {
                if (downloadDialog != null) downloadDialog.dismiss();
                Logger.d("UpdateManager", "file.getAbsolutePath():" + file.getAbsolutePath());
                installApk(file);
            }

            @Override
            public boolean onDownloading(int progress, long downloadedBytes, long totalBytes) {
                new Handler(mContext.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        String downloadedSize = (downloadedBytes / (1024)) + "KB/" + (totalBytes / (1024)) + "KB";
                        progressState.update(progress, downloadedSize);
                    }
                });
                return !interceptFlag;
            }

            @Override
            public void onDownloadFailed(Exception e) {
                e.printStackTrace();
                if (downloadDialog != null) downloadDialog.dismiss();
                new Handler(mContext.getMainLooper()).post(new Runnable() {
                    @Override
                    public void run() {
                        Logger.d("UpdateManager", "apkUrl: " + apkUrl);
                        if (mContext instanceof BaseActivity)
                            ((BaseActivity) mContext).alert("下载失败", "网络错误");
                    }
                });
            }
        });
    }

    /**
     * 安装apk
     */
    private void installApk(File apkfile) {
        if (!apkfile.exists()) {
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Logger.d("UpdateManager", apkfile.toString());
        intent.setDataAndType(Uri.fromFile(apkfile), "application/vnd.android.package-archive");
        mContext.startActivity(intent);
    }
}
