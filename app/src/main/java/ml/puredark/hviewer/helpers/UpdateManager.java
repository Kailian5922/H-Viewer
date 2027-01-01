package ml.puredark.hviewer.helpers;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.configs.UrlConfig;
import ml.puredark.hviewer.http.CoilSetup;
import ml.puredark.hviewer.http.DownloadUtil;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.compose.UpdateDialogHost;

public class UpdateManager {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // One update notice at a time process-wide: repeated checks (activity
    // recreation, manual + auto) must not stack undismissable dialogs.
    private static final java.util.concurrent.atomic.AtomicBoolean NOTICE_SHOWING =
            new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final java.util.concurrent.atomic.AtomicBoolean DOWNLOADING =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    private Context mContext;
    private String title = "新版本";
    private String updateMsg = "应用更新了哦，亲快下载吧~";
    private String apkUrl = null;
    private Dialog noticeDialog;
    private Dialog downloadDialog;
    private final UpdateDialogHost.ProgressState progressState = new UpdateDialogHost.ProgressState();
    private volatile boolean interceptFlag = false;

    private String getCacheDirPath() {
        return CoilSetup.getDiskCacheDir(mContext.getApplicationContext()).getAbsolutePath();
    }

    public UpdateManager(Context context, String apkUrl, String title, String updateMsg) {
        this.mContext = context;
        this.apkUrl = apkUrl;
        this.title = title;
        this.updateMsg = updateMsg;
    }

    private boolean isActivityDead() {
        if (!(mContext instanceof Activity)) return false;
        Activity a = (Activity) mContext;
        return a.isFinishing() || a.isDestroyed();
    }

    public static void checkUpdate(final Context context) {
        if (context == null) return;
        String url = UrlConfig.updateUrl;
        HViewerHttpClient.get(url, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (!(result instanceof String)) {
                    AppLog.append("update", "check parse failed: non-string result url="
                            + AppLog.safeUrl(url));
                    return;
                }
                if (context instanceof Activity) {
                    Activity a = (Activity) context;
                    if (a.isFinishing() || a.isDestroyed()) return;
                }
                try {
                    JsonElement root = JsonParser.parseString((String) result);
                    if (root == null || !root.isJsonObject()) {
                        AppLog.append("update", "check parse failed: root not object len="
                                + ((String) result).length() + " url=" + AppLog.safeUrl(url));
                        return;
                    }
                    JsonObject version = root.getAsJsonObject();
                    if (version.has("prerelease") && !version.get("prerelease").isJsonNull()
                            && version.get("prerelease").getAsBoolean())
                        return;
                    if (!version.has("assets") || !version.get("assets").isJsonArray()) {
                        AppLog.append("update", "check parse failed: no assets array url="
                                + AppLog.safeUrl(url));
                        return;
                    }
                    JsonArray assets = version.getAsJsonArray("assets");
                    if (assets.size() > 0) {
                        String oldVersion = HViewerApplication.getVersionName();
                        String tagName = (version.has("tag_name") && !version.get("tag_name").isJsonNull())
                                ? version.get("tag_name").getAsString() : "";
                        if (TextUtils.isEmpty(tagName)) {
                            AppLog.append("update", "check parse failed: empty tag_name url="
                                    + AppLog.safeUrl(url));
                            return;
                        }
                        String newVersion = (tagName.startsWith("v") || tagName.startsWith("V"))
                                ? tagName.substring(1) : tagName;
                        // full/lite share one release: pick the matching flavor APK so lite never updates into full.
                        String want = ml.puredark.hviewer.BuildConfig.HAS_PROXY ? "full" : "lite";
                        JsonObject matchedAsset = null;
                        JsonObject singleApkFallback = null;
                        int apkCount = 0;
                        for (int i = 0; i < assets.size(); i++) {
                            if (!assets.get(i).isJsonObject()) continue;
                            JsonObject a = assets.get(i).getAsJsonObject();
                            String name = (a.has("name") && !a.get("name").isJsonNull())
                                    ? a.get("name").getAsString().toLowerCase(java.util.Locale.ROOT) : "";
                            if (name.endsWith(".apk")) {
                                apkCount++;
                                singleApkFallback = a;
                                if (name.contains(want)) {
                                    matchedAsset = a;
                                    break;
                                }
                            }
                        }
                        JsonObject targetAsset = matchedAsset != null ? matchedAsset
                                : (apkCount == 1 ? singleApkFallback : null);
                        if (targetAsset == null
                                || !targetAsset.has("browser_download_url")
                                || targetAsset.get("browser_download_url").isJsonNull()) {
                            AppLog.append("update", "check parse failed: no matching apk asset want="
                                    + want + " tag=" + tagName + " url=" + AppLog.safeUrl(url));
                            return;
                        }
                        String dlUrl = targetAsset.get("browser_download_url").getAsString();
                        String detail = (version.has("body") && !version.get("body").isJsonNull())
                                ? version.get("body").getAsString() : "";
                        new UpdateManager(context, dlUrl, newVersion + "版本更新", detail)
                                .checkUpdateInfo(oldVersion, newVersion);
                    }
                } catch (Exception e) {
                    AppLog.append("update", "check parse failed url=" + AppLog.safeUrl(url)
                            + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
                }
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                AppLog.append("update", "check onFailure url=" + AppLog.safeUrl(url)
                        + " error=" + (error != null
                                ? error.getErrorCode() + " " + error.getErrorString() : "null"));
            }
        });
    }

    private static int parseVersionSegment(String seg) {
        if (TextUtils.isEmpty(seg)) return 0;
        int end = 0;
        while (end < seg.length() && Character.isDigit(seg.charAt(end))) {
            end++;
        }
        if (end == 0) return 0;
        try {
            return Integer.parseInt(seg.substring(0, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static boolean compareVersion(String oldVersion, String newVersion) {
        if (TextUtils.isEmpty(newVersion)) return false;
        if (oldVersion == null) oldVersion = "";
        String cleanNew = (newVersion.startsWith("v") || newVersion.startsWith("V"))
                ? newVersion.substring(1) : newVersion;
        String cleanOld = (oldVersion.startsWith("v") || oldVersion.startsWith("V"))
                ? oldVersion.substring(1) : oldVersion;
        String[] l1 = cleanNew.split("\\.");
        String[] l2 = cleanOld.split("\\.");
        int len = Math.max(l1.length, l2.length);
        for (int i = 0; i < len; i++) {
            int n1 = (l1.length > i) ? parseVersionSegment(l1[i]) : 0;
            int n2 = (l2.length > i) ? parseVersionSegment(l2[i]) : 0;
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
        if (!(mContext instanceof Activity) || isActivityDead()) return;
        if (!NOTICE_SHOWING.compareAndSet(false, true)) return;
        try {
            noticeDialog = UpdateDialogHost.showNotice(
                    (Activity) mContext, title, updateMsg, this::showDownloadDialog);
            noticeDialog.setOnDismissListener(d -> NOTICE_SHOWING.set(false));
            if (!noticeDialog.isShowing()) NOTICE_SHOWING.set(false);
        } catch (Exception e) {
            NOTICE_SHOWING.set(false);
            AppLog.append("update", "show notice dialog failed "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private void showDownloadDialog() {
        if (!(mContext instanceof Activity) || isActivityDead()) return;
        if (!DOWNLOADING.compareAndSet(false, true)) {
            Toast.makeText(mContext.getApplicationContext(), "正在下载更新，请稍候", Toast.LENGTH_SHORT).show();
            return;
        }
        interceptFlag = false;
        progressState.update(0, "");
        downloadDialog = UpdateDialogHost.showDownload(
                (Activity) mContext, progressState, () -> {
                    interceptFlag = true;
                    DOWNLOADING.set(false);
                });
        downloadApk();
    }

    /**
     * 下载apk
     */

    private void downloadApk() {
        final Context appCtx = mContext.getApplicationContext();
        HViewerHttpClient.getDownloadUtil().download(apkUrl, getCacheDirPath(), new DownloadUtil.OnDownloadListener() {
            private int lastProgress = -1;
            private long lastUiUpdateMs = 0L;

            @Override
            public void onDownloadSuccess(File file) {
                DOWNLOADING.set(false);
                if (interceptFlag) return;
                Logger.d("UpdateManager", "file.getAbsolutePath():" + file.getAbsolutePath());
                MAIN.post(() -> {
                    if (downloadDialog != null && downloadDialog.isShowing()) {
                        try { downloadDialog.dismiss(); } catch (Exception ignored) {}
                    }
                    installApk(isActivityDead() ? appCtx : mContext, file);
                });
            }

            @Override
            public boolean onDownloading(int progress, long downloadedBytes, long totalBytes) {
                long now = SystemClock.uptimeMillis();
                if (progress != lastProgress && (progress >= 100 || now - lastUiUpdateMs >= 80)) {
                    lastProgress = progress;
                    lastUiUpdateMs = now;
                    final String downloadedSize = totalBytes > 0
                            ? (downloadedBytes / 1024) + "KB/" + (totalBytes / 1024) + "KB"
                            : (downloadedBytes / 1024) + "KB";
                    MAIN.post(() -> {
                        if (!isActivityDead()) {
                            progressState.update(progress, downloadedSize);
                        }
                    });
                }
                return !interceptFlag;
            }

            @Override
            public void onDownloadFailed(Exception e) {
                DOWNLOADING.set(false);
                if (interceptFlag) return;
                AppLog.append("update", "apk download failed url=" + AppLog.safeUrl(apkUrl)
                        + " " + (e != null
                                ? e.getClass().getSimpleName() + ": " + e.getMessage() : "unknown"));
                MAIN.post(() -> {
                    if (downloadDialog != null && downloadDialog.isShowing()) {
                        try { downloadDialog.dismiss(); } catch (Exception ignored) {}
                    }
                    if (!isActivityDead() && mContext instanceof BaseActivity) {
                        ((BaseActivity) mContext).alert("下载失败", "网络错误");
                    } else {
                        Toast.makeText(appCtx, "更新下载失败", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    /**
     * 安装apk
     */
    private void installApk(Context ctx, File apkfile) {
        if (ctx == null || apkfile == null || !apkfile.exists()) {
            return;
        }
        try {
            Logger.d("UpdateManager", apkfile.toString());
            Uri apkUri = FileProvider.getUriForFile(
                    ctx, ctx.getPackageName() + ".fileprovider", apkfile);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(apkUri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception e) {
            AppLog.append("update", "install apk failed "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            Toast.makeText(ctx.getApplicationContext(),
                    "无法调起安装程序，请手动安装更新包", Toast.LENGTH_LONG).show();
        }
    }
}
