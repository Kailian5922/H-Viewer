package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallClient;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.compose.SiteEditorComposeHost;

public class AddSiteActivity extends BaseActivity {

    private SiteEditorComposeHost.Controller composeController;
    private SiteHolder siteHolder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        siteHolder = new SiteHolder(this);
        composeController = new SiteEditorComposeHost.Controller(this, false, "添加站点");
        composeController.setGroups(siteHolder.getGroups());
        composeController.attach(new SiteEditorComposeHost.Callbacks() {
            @Override
            public void onBack() {
                onBackPressed();
            }

            @Override
            public void onSubmit(Site site) {
                submit(site);
            }

            @Override
            public void onParseJson(String json) {
                Site newSite = parseSite(json);
                if (newSite == null) return;
                composeController.fillFromSite(newSite);
                composeController.getMode().setValue(SiteEditorComposeHost.MODE_FORM);
            }

            @Override
            public void onScanQr() {
                scan();
            }

            @Override
            public void onGenerateQr(Site site) {
            }

            @Override
            public void onCopyJson(String json) {
            }

            @Override
            public void onSaveQr(Bitmap bitmap) {
            }
        });
    }

    private void scan() {
        // Google Code Scanner (ML Kit via Play services): system UI, no camera permission.
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build();
        GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this, options);
        ModuleInstallClient moduleInstallClient = ModuleInstall.getClient(this);
        moduleInstallClient.areModulesAvailable(scanner)
                .addOnSuccessListener(response -> {
                    if (response.areModulesAvailable()) {
                        startGoogleScan(scanner);
                    } else {
                        showSnackBar("正在下载 Google 扫码组件，请稍候再试");
                        ModuleInstallRequest request = ModuleInstallRequest.newBuilder()
                                .addApi(scanner)
                                .build();
                        moduleInstallClient.installModules(request)
                                .addOnSuccessListener(r -> startGoogleScan(scanner))
                                .addOnFailureListener(e ->
                                        showSnackBar("扫码组件下载失败，请检查 Google Play 服务"));
                    }
                })
                .addOnFailureListener(e -> startGoogleScan(scanner));
    }

    private void startGoogleScan(GmsBarcodeScanner scanner) {
        scanner.startScan()
                .addOnSuccessListener(barcode -> {
                    String contents = barcode.getRawValue();
                    if (contents == null || contents.isEmpty()) {
                        showSnackBar("未识别到二维码内容");
                        return;
                    }
                    Log.d("AddSiteActivity", "scanned: " + contents);
                    handleScannedContent(contents.trim());
                })
                .addOnCanceledListener(() -> {
                    // user backed out of the Google scanner UI
                })
                .addOnFailureListener(e ->
                        showSnackBar("扫码失败：" + e.getMessage()));
    }

    private void handleScannedContent(String contents) {
        if (contents.startsWith("{")) {
            Site newSite = parseSite(contents);
            if (newSite == null) return;
            composeController.fillFromSite(newSite);
            composeController.getMode().setValue(SiteEditorComposeHost.MODE_FORM);
            return;
        }
        HViewerHttpClient.get(contents, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                final Site newSite = parseSite((String) result);
                if (newSite == null) return;
                runOnUiThread(() -> {
                    composeController.fillFromSite(newSite);
                    composeController.getMode().setValue(SiteEditorComposeHost.MODE_FORM);
                });
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                showSnackBar(error.getErrorString());
            }
        });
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

        Site existing = siteHolder.getSiteByTitle(newSite.title);
        if (existing != null) {
            String oldCookie = existing.cookie;
            String oldHeader = existing.header;
            existing.replace(newSite);
            if (existing.cookie == null || existing.cookie.isEmpty())
                existing.cookie = oldCookie;
            if (existing.header == null || existing.header.isEmpty())
                existing.header = oldHeader;
            siteHolder.updateSite(existing);
            siteHolder.deleteDuplicateSites(existing.title, existing.sid);
            newSite = existing;
        } else {
            int sid = siteHolder.addSite(newSite);
            if (sid < 0) {
                showSnackBar("插入数据库失败");
                return;
            }
            newSite.sid = sid;
            newSite.index = sid;
            siteHolder.updateSiteIndex(newSite);
        }

        HViewerApplication.temp = newSite;
        setResult(RESULT_OK, new Intent());
        finish();
    }

    private Site parseSite(String json) {
        try {
            Site site = new Gson().fromJson(json, Site.class);
            if (site == null || site.indexUrl == null || site.indexRule == null ||
                    site.indexRule.item == null || site.indexRule.idCode == null) {
                showSnackBar("输入的规则缺少信息");
            }
            return site;
        } catch (JsonSyntaxException e) {
            e.printStackTrace();
            Logger.d("AddSiteActivity", json);
            showSnackBar("输入规则格式错误");
            return null;
        }
    }
}
