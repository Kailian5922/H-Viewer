package ml.puredark.hviewer.ui.activities;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;

import androidx.documentfile.provider.DocumentFile;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.configs.PasteEEConfig;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.SiteEditorComposeHost;
import ml.puredark.hviewer.utils.QRCodeUtil;
import ml.puredark.hviewer.helpers.AppLog;
import okhttp3.FormBody;
import okhttp3.RequestBody;

public class ModifySiteActivity extends BaseActivity {

    private SiteEditorComposeHost.Controller composeController;
    private Site site;
    private boolean isPosting = false;
    private boolean submitting = false;
    private SiteHolder siteHolder;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (HViewerApplication.temp instanceof Site)
            site = (Site) HViewerApplication.temp;

        if (site == null) {
            finish();
            return;
        }

        composeController = new SiteEditorComposeHost.Controller(this, true, "编辑站点");
        composeController.attach(new SiteEditorComposeHost.Callbacks() {
            @Override
            public void onBack() {
                onBackPressed();
            }

            @Override
            public void onSubmit(Site newSite) {
                submit(newSite);
            }

            @Override
            public void onParseJson(String json) {
            }

            @Override
            public void onScanQr() {
            }

            @Override
            public void onGenerateQr(Site newSite) {
                generateQrCode(newSite);
            }

            @Override
            public void onCopyJson(String json) {
                ClipboardManager myClipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (myClipboard != null) {
                    myClipboard.setPrimaryClip(ClipData.newPlainText("json", json));
                    showEditorMessage("已复制到剪贴板");
                }
            }

            @Override
            public void onSaveQr(Bitmap bitmap) {
                saveQrCode(bitmap);
            }
        });

        ioExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            siteHolder = new SiteHolder(getApplicationContext());
            final List<SiteGroup> groups = siteHolder.getGroups();
            final SiteEditorComposeHost.SiteJsonFields fields = composeController.prepareSiteJson(site);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null) {
                    if (groups != null) composeController.setGroups(groups);
                    composeController.applyPreparedSite(site, fields);
                }
            });
        });
    }

    private void showEditorMessage(final String message) {
        if (message == null || isFinishing() || isDestroyed()) return;
        Runnable action = () -> {
            if (isFinishing() || isDestroyed()) return;
            if (composeController != null) {
                composeController.showSnackbar(message);
            } else {
                showSnackBar(message);
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(action);
        }
    }

    private void showEditorError(final String message) {
        if (message == null || isFinishing() || isDestroyed()) return;
        Runnable action = () -> {
            if (isFinishing() || isDestroyed()) return;
            if (composeController != null) {
                composeController.showError(message);
            } else {
                showSnackBar(message);
            }
        };
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(action);
        }
    }

    private void generateQrCode(Site newSite) {
        if (isPosting || ioExecutor.isShutdown()) return;
        newSite.cookie = null;
        showEditorMessage("正在生成二维码，请稍候");
        isPosting = true;
        ioExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) {
                runOnUiThread(() -> isPosting = false);
                return;
            }
            final String jsonStr = new Gson().toJson(newSite);
            final RequestBody requestBody = new FormBody.Builder()
                    .add("key", PasteEEConfig.appkey)
                    .add("description", "")
                    .add("paste", jsonStr)
                    .add("format", "json")
                    .build();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    isPosting = false;
                    return;
                }
                HViewerHttpClient.get(PasteEEConfig.apiUrl, null, true, requestBody, new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        isPosting = false;
                        if (isFinishing() || isDestroyed()) return;
                        if (!(result instanceof String)) {
                            onFailure(null);
                            return;
                        }
                        final String url;
                        try {
                            JsonObject jsonObject = JsonParser.parseString((String) result).getAsJsonObject();
                            if (jsonObject.has("status") && "success".equals(jsonObject.get("status").getAsString())) {
                                url = jsonObject.get("paste").getAsJsonObject().get("raw").getAsString();
                            } else {
                                onFailure(null);
                                return;
                            }
                        } catch (Exception e) {
                            AppLog.error("ModifySiteActivity", "onSuccess", e);
                            onFailure(null);
                            return;
                        }

                        if (url == null || ioExecutor.isShutdown()) return;
                        ioExecutor.execute(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            Bitmap logo = null;
                            Bitmap bmp = null;
                            try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                                logo = BitmapFactory.decodeResource(getResources(), R.drawable.ic_app_logo);
                                boolean success = QRCodeUtil.createQRImage(url, 300, 300, logo, baos);
                                if (success) {
                                    byte[] bytes = baos.toByteArray();
                                    bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                                }
                            } catch (Exception e) {
                                AppLog.error("ModifySiteActivity", "createQRImage", e);
                            } finally {
                                if (logo != null && !logo.isRecycled()) {
                                    logo.recycle();
                                }
                            }
                            final Bitmap finalBmp = bmp;
                            runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (finalBmp != null && composeController != null) {
                                    composeController.showQr(finalBmp);
                                } else {
                                    onFailure(null);
                                }
                            });
                        });
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        isPosting = false;
                        if (!isFinishing() && !isDestroyed()) {
                            showEditorError("规则上传失败，无法生成二维码");
                        }
                    }
                });
            });
        });
    }

    private void saveQrCode(final Bitmap bitmap) {
        if (bitmap == null || ioExecutor.isShutdown()) return;
        final String rawEditedTitle = (composeController != null)
                ? composeController.getSiteTitle().getValue()
                : null;
        final String editedTitle = (rawEditedTitle != null) ? rawEditedTitle.trim() : "";
        final String titleForFile = !editedTitle.isEmpty()
                ? editedTitle
                : (site != null && site.title != null ? site.title : "site");
        ioExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            boolean ok = false;
            try {
                String fileName = FileHelper.filenameFilter(titleForFile) + ".jpg";
                DocumentFile documentFile = FileHelper.createFileIfNotExist(fileName, DownloadManager.getDownloadPath(), "QrCodes");
                if (documentFile != null) {
                    FileHelper.saveBitmapToFile(bitmap, documentFile);
                    ok = true;
                }
            } catch (IOException e) {
                AppLog.error("ModifySiteActivity", "saveQrCode", e);
            }
            final boolean saved = ok;
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    if (saved) {
                        showEditorMessage("二维码已成功保存到下载目录中");
                    } else {
                        showEditorError("二维码保存失败");
                    }
                }
            });
        });
    }

    private void submit(final Site newSite) {
        if (submitting) return;
        if (newSite == null || newSite.indexUrl == null || newSite.indexUrl.isEmpty()
                || newSite.indexRule == null) {
            showEditorError("规则缺少必要参数，请检查");
            return;
        }
        if (newSite.gid == 0) {
            showEditorError("请选择一个分类，如无请先创建分类");
            return;
        }

        submitting = true;
        ioExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (siteHolder == null) {
                siteHolder = new SiteHolder(getApplicationContext());
            }
            newSite.sid = site.sid;
            newSite.index = site.index;
            siteHolder.updateSite(newSite);
            runOnUiThread(() -> {
                submitting = false;
                if (isFinishing() || isDestroyed()) return;
                HViewerApplication.temp = newSite;
                setResult(RESULT_OK, new Intent());
                finish();
            });
        });
    }

    @Override
    public void onDestroy() {
        if (!ioExecutor.isShutdown()) {
            ioExecutor.execute(() -> {
                if (siteHolder != null) {
                    siteHolder.onDestroy();
                    siteHolder = null;
                }
            });
            ioExecutor.shutdown();
        }
        super.onDestroy();
    }
}
