package ml.puredark.hviewer.ui.activities;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.zxing.integration.android.IntentIntegrator;
import com.google.zxing.integration.android.IntentResult;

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

    private boolean scanInProgress = false;
    private boolean googleScanLaunched = false;
    private boolean googlePhase = false;
    private boolean resumed = false;
    private final Handler scanHandler = new Handler(Looper.getMainLooper());
    private Runnable scanWatchdog;

    private void scan() {
        if (scanInProgress) {
            Toast.makeText(this, "扫码正在打开，请稍候…", Toast.LENGTH_SHORT).show();
            return;
        }
        scanInProgress = true;
        // Immediate visible feedback: the module check/download below can
        // otherwise look like the tap did nothing.
        Toast.makeText(this, "正在打开扫码…", Toast.LENGTH_SHORT).show();

        int playStatus = GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(this);
        if (playStatus != ConnectionResult.SUCCESS) {
            Log.w("AddSiteActivity", "Play services unavailable: " + playStatus);
            fallbackScan("Google Play 服务不可用，改用内置扫码");
            return;
        }

        // Google Code Scanner (ML Kit via Play services): system UI, no camera permission.
        // Sideloaded builds don't get the barcode_ui module pre-downloaded, and the
        // download goes through Play services (not the in-app WARP/VLESS proxy), so it
        // can hang or fail on some networks: guard every step with a watchdog and
        // fall back to the bundled ZXing scanner instead of doing nothing.
        GmsBarcodeScannerOptions options = new GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build();
        googlePhase = true;
        GmsBarcodeScanner scanner = GmsBarcodeScanning.getClient(this, options);
        ModuleInstallClient moduleInstallClient = ModuleInstall.getClient(this);

        armScanWatchdog(5000, "Google 扫码组件响应超时，改用内置扫码");
        moduleInstallClient.areModulesAvailable(scanner)
                .addOnSuccessListener(response -> {
                    if (!googlePhase) return;
                    if (response.areModulesAvailable()) {
                        startGoogleScan(scanner);
                    } else {
                        // Don't wait on the download: Play services fetches the
                        // module over the system network (not the in-app proxy),
                        // which hangs on networks where Play is unreachable, and
                        // installModules() "success" only means the request was
                        // accepted, not that the module arrived. Kick the
                        // download off in the background for next time and use
                        // the bundled scanner right away.
                        ModuleInstallRequest request = ModuleInstallRequest.newBuilder()
                                .addApi(scanner)
                                .build();
                        moduleInstallClient.installModules(request)
                                .addOnFailureListener(e ->
                                        Log.w("AddSiteActivity", "module install failed", e));
                        fallbackScan("Google 扫码组件未下载，改用内置扫码");
                    }
                })
                .addOnFailureListener(e -> {
                    Log.w("AddSiteActivity", "areModulesAvailable failed", e);
                    if (googlePhase) startGoogleScan(scanner);
                });
    }

    private void armScanWatchdog(long delayMs, String fallbackMessage) {
        if (scanWatchdog != null) scanHandler.removeCallbacks(scanWatchdog);
        scanWatchdog = () -> fallbackScan(fallbackMessage);
        scanHandler.postDelayed(scanWatchdog, delayMs);
    }

    private void disarmScanWatchdog() {
        if (scanWatchdog != null) scanHandler.removeCallbacks(scanWatchdog);
        scanWatchdog = null;
    }

    private void startGoogleScan(GmsBarcodeScanner scanner) {
        googleScanLaunched = true;
        // If startScan neither opens UI nor calls back, fall back instead of
        // hanging forever. Deliberately NOT disarmed in onPause: Play services
        // can foreground a transparent activity that never shows scanner UI,
        // and disarming there left scanInProgress stuck true so every later
        // tap did nothing. If the real scanner UI is up when this fires,
        // fallbackScan sees !resumed and only resets state; the success/cancel
        // callbacks below still handle the result.
        armScanWatchdog(30000, "Google 扫码无响应，改用内置扫码");
        scanner.startScan()
                .addOnSuccessListener(barcode -> {
                    disarmScanWatchdog();
                    googleScanLaunched = false;
                    scanInProgress = false;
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
                    disarmScanWatchdog();
                    googleScanLaunched = false;
                    scanInProgress = false;
                })
                .addOnFailureListener(e -> {
                    Log.w("AddSiteActivity", "Google scan failed", e);
                    fallbackScan("Google 扫码失败，改用内置扫码");
                });
    }

    private void fallbackScan(String message) {
        if (!scanInProgress) return;
        disarmScanWatchdog();
        googleScanLaunched = false;
        googlePhase = false;
        if (isFinishing() || isDestroyed() || !resumed) {
            // Don't launch a scanner from the background; user can tap again.
            scanInProgress = false;
            return;
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        IntentIntegrator integrator = new IntentIntegrator(this);
        integrator.setCaptureActivity(MyCaptureActivity.class);
        integrator.setOrientationLocked(true);
        integrator.setPrompt("请扫描二维码");
        integrator.setBeepEnabled(false);
        integrator.initiateScan(java.util.Collections.singletonList(IntentIntegrator.QR_CODE));
        // scanInProgress is cleared in onActivityResult.
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, intent);
        if (result != null) {
            scanInProgress = false;
            if (result.getContents() != null && !result.getContents().isEmpty()) {
                Log.d("AddSiteActivity", "fallback scanned: " + result.getContents());
                handleScannedContent(result.getContents().trim());
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        resumed = true;
    }

    @Override
    public void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    public void onDestroy() {
        disarmScanWatchdog();
        super.onDestroy();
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
