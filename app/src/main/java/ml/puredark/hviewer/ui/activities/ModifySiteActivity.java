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

import java.io.IOException;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.configs.PasteEEConfig;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.SiteEditorComposeHost;
import ml.puredark.hviewer.utils.QRCodeUtil;
import okhttp3.FormBody;
import okhttp3.RequestBody;

public class ModifySiteActivity extends BaseActivity {

    private SiteEditorComposeHost.Controller composeController;
    private Site site;
    private boolean isPosting = false;
    private SiteHolder siteHolder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (HViewerApplication.temp instanceof Site)
            site = (Site) HViewerApplication.temp;

        if (site == null) {
            finish();
            return;
        }

        siteHolder = new SiteHolder(this);
        composeController = new SiteEditorComposeHost.Controller(this, true, "编辑站点");
        composeController.setGroups(siteHolder.getGroups());
        composeController.fillFromSite(site);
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
                    showSnackBar("已复制到剪贴板");
                }
            }

            @Override
            public void onSaveQr(Bitmap bitmap) {
                saveQrCode(bitmap);
            }
        });
    }

    private void generateQrCode(Site newSite) {
        if (isPosting) return;
        newSite.cookie = null;
        final String jsonStr = new Gson().toJson(newSite);

        RequestBody requestBody = new FormBody.Builder()
                .add("key", PasteEEConfig.appkey)
                .add("description", "")
                .add("paste", jsonStr)
                .add("format", "json")
                .build();

        showSnackBar("正在生成二维码，请稍候");
        isPosting = true;
        HViewerHttpClient.get(PasteEEConfig.apiUrl, false, null, true, requestBody, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                isPosting = false;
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
                    e.printStackTrace();
                    onFailure(null);
                    return;
                }

                if (url == null) return;
                new Thread(() -> {
                    FileHelper.createFileIfNotExist("temp", DownloadManager.getDownloadPath());
                    final boolean success = QRCodeUtil.createQRImage(url, 300, 300,
                            BitmapFactory.decodeResource(getResources(), R.mipmap.ic_launcher),
                            FileHelper.getFileOutputSteam("temp", DownloadManager.getDownloadPath()));
                    if (success) {
                        final Bitmap bmp = BitmapFactory.decodeStream(
                                FileHelper.getFileInputSteam("temp", DownloadManager.getDownloadPath()));
                        runOnUiThread(() -> {
                            if (bmp != null) composeController.showQr(bmp);
                            else onFailure(null);
                        });
                    } else {
                        runOnUiThread(() -> onFailure(null));
                    }
                }).start();
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                isPosting = false;
                showSnackBar("规则上传失败，无法生成二维码");
            }
        });
    }

    private void saveQrCode(Bitmap bitmap) {
        try {
            String fileName = FileHelper.filenameFilter(site.title) + ".jpg";
            DocumentFile documentFile = FileHelper.createFileIfNotExist(fileName, DownloadManager.getDownloadPath(), "QrCodes");
            FileHelper.saveBitmapToFile(bitmap, documentFile);
            showSnackBar("二维码已成功保存到下载目录中");
        } catch (IOException e) {
            e.printStackTrace();
            showSnackBar("二维码保存失败");
        }
    }

    private void submit(Site newSite) {
        if (newSite == null || newSite.indexUrl == null || newSite.indexUrl.isEmpty()
                || newSite.indexRule == null) {
            showSnackBar("规则缺少必要参数，请检查");
            return;
        }
        if (newSite.gid == 0) {
            showSnackBar("请选择一个分类，如无请先创建分类");
            return;
        }

        newSite.sid = site.sid;
        newSite.index = site.index;
        HViewerApplication.temp = newSite;
        siteHolder.updateSite(newSite);

        setResult(RESULT_OK, new Intent());
        finish();
    }
}
