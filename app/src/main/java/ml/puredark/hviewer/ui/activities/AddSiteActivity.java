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

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.PrivacyGuard;
import ml.puredark.hviewer.ui.compose.SiteEditorComposeHost;
import ml.puredark.hviewer.warp.WarpManager;

public class AddSiteActivity extends BaseActivity {

    private SiteEditorComposeHost.Controller composeController;
    private SiteHolder siteHolder;
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private boolean submitting = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        composeController = new SiteEditorComposeHost.Controller(this, false, "添加站点");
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
                parseAndFillAsync(json);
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

        ioExecutor.execute(() -> {
            if (isFinishing() || isDestroyed()) return;
            siteHolder = new SiteHolder(getApplicationContext());
            final List<SiteGroup> groups = siteHolder.getGroups();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null && groups != null) {
                    composeController.setGroups(groups);
                }
            });
        });
    }

    private void parseAndFillAsync(final String json) {
        if (ioExecutor.isShutdown()) return;
        ioExecutor.execute(() -> {
            final Site newSite = parseSite(json);
            if (newSite == null || isFinishing() || isDestroyed()) return;
            final SiteEditorComposeHost.SiteJsonFields fields = composeController.prepareSiteJson(newSite);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && composeController != null) {
                    composeController.applyPreparedSite(newSite, fields);
                    composeController.getMode().setValue(SiteEditorComposeHost.MODE_FORM);
                }
            });
        });
    }

    private boolean scanInProgress = false;
    private boolean googleScanLaunched = false;
    private boolean googlePhase = false;
    private boolean googlePausedDuringScan = false;
    private boolean resumed = false;
    private long scanStartedAt = 0;
    private final Handler scanHandler = new Handler(Looper.getMainLooper());
    private Runnable scanWatchdog;
    private Runnable resumeGrace;

    /** Scan diagnostics go to the in-app log (files/warp.log, 设置→日志). */
    private void scanLog(String line) {
        Log.d("AddSiteActivity", "scan: " + line);
        try {
            WarpManager.get(this).appendWarpLog("scan " + line);
        } catch (Throwable ignored) {
        }
    }

    private void scan() {
        if (scanInProgress) {
            // A second tap while Google still hasn't opened anything is the
            // user telling us it's stuck: don't just toast, fall back now.
            if (resumed && System.currentTimeMillis() - scanStartedAt > 4000) {
                scanLog("second tap after " + (System.currentTimeMillis() - scanStartedAt)
                        + "ms still pending, forcing fallback");
                fallbackScan("Google 扫码没打开，改用内置扫码");
            } else {
                Toast.makeText(this, "扫码正在打开，请稍候…", Toast.LENGTH_SHORT).show();
            }
            return;
        }
        scanInProgress = true;
        scanStartedAt = System.currentTimeMillis();
        googlePausedDuringScan = false;
        scanLog("tap");
        // Immediate visible feedback: the module check/download below can
        // otherwise look like the tap did nothing.
        Toast.makeText(this, "正在打开扫码…", Toast.LENGTH_SHORT).show();

        int playStatus = GoogleApiAvailability.getInstance()
                .isGooglePlayServicesAvailable(this);
        scanLog("play services status=" + playStatus);
        if (playStatus != ConnectionResult.SUCCESS) {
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

        armScanWatchdog(3000, "Google 扫码组件响应超时，改用内置扫码");
        moduleInstallClient.areModulesAvailable(scanner)
                .addOnSuccessListener(response -> {
                    scanLog("areModulesAvailable=" + response.areModulesAvailable()
                            + " after " + (System.currentTimeMillis() - scanStartedAt) + "ms");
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
                    scanLog("areModulesAvailable failed: " + e);
                    if (googlePhase) startGoogleScan(scanner);
                });
    }

    private void armScanWatchdog(long delayMs, String fallbackMessage) {
        armScanWatchdog(delayMs, () -> fallbackScan(fallbackMessage));
    }

    private void armScanWatchdog(long delayMs, Runnable action) {
        if (scanWatchdog != null) scanHandler.removeCallbacks(scanWatchdog);
        scanWatchdog = action;
        scanHandler.postDelayed(scanWatchdog, delayMs);
    }

    private void disarmScanWatchdog() {
        if (scanWatchdog != null) scanHandler.removeCallbacks(scanWatchdog);
        scanWatchdog = null;
    }

    private void clearResumeGrace() {
        if (resumeGrace != null) {
            scanHandler.removeCallbacks(resumeGrace);
            resumeGrace = null;
        }
    }

    private void startGoogleScan(GmsBarcodeScanner scanner) {
        googleScanLaunched = true;
        googlePausedDuringScan = false;
        // Returning from the external Google scanner must not trigger the
        // foreground re-lock; that covers the page the result lands on.
        PrivacyGuard.suppressNextRelock();
        scanLog("startScan after " + (System.currentTimeMillis() - scanStartedAt) + "ms");
        armScanWatchdog(4000, () -> {
            if (!googlePhase) return;
            if (resumed) {
                scanLog("startScan no UI after 4s (still resumed), fallback");
                fallbackScan("Google 扫码没打开，改用内置扫码");
            } else {
                scanLog("startScan paused us (UI up?), arming 180s reset");
                armScanWatchdog(180000, () -> {
                    scanLog("180s absolute watchdog, resetting scan state");
                    fallbackScan("Google 扫码无响应，改用内置扫码");
                });
            }
        });
        scanner.startScan()
                .addOnSuccessListener(barcode -> {
                    scanLog("google success");
                    PrivacyGuard.clearRelockSuppression();
                    if (!googlePhase) return; // fallback already took over
                    disarmScanWatchdog();
                    clearResumeGrace();
                    googleScanLaunched = false;
                    googlePhase = false;
                    scanInProgress = false;
                    String contents = barcode.getRawValue();
                    if (contents == null || contents.isEmpty()) {
                        showSnackBar("未识别到二维码内容");
                        return;
                    }
                    handleScannedContent(contents.trim());
                })
                .addOnCanceledListener(() -> {
                    scanLog("google canceled");
                    PrivacyGuard.clearRelockSuppression();
                    if (!googlePhase) return;
                    disarmScanWatchdog();
                    clearResumeGrace();
                    googleScanLaunched = false;
                    googlePhase = false;
                    scanInProgress = false;
                })
                .addOnFailureListener(e -> {
                    scanLog("google failed: " + e);
                    PrivacyGuard.clearRelockSuppression();
                    clearResumeGrace();
                    if (googlePhase) fallbackScan("Google 扫码失败，改用内置扫码");
                });
    }

    private void fallbackScan(String message) {
        PrivacyGuard.clearRelockSuppression();
        if (!scanInProgress) return;
        disarmScanWatchdog();
        clearResumeGrace();
        googleScanLaunched = false;
        googlePhase = false;
        if (isFinishing() || isDestroyed() || !resumed) {
            // Don't launch a scanner from the background; user can tap again.
            scanLog("fallback skipped (not resumed), state reset");
            scanInProgress = false;
            return;
        }
        scanLog("fallback ZXing: " + message);
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        try {
            IntentIntegrator integrator = new IntentIntegrator(this);
            integrator.setCaptureActivity(MyCaptureActivity.class);
            integrator.setOrientationLocked(true);
            integrator.setPrompt("请扫描二维码");
            integrator.setBeepEnabled(false);
            integrator.initiateScan(java.util.Collections.singletonList(IntentIntegrator.QR_CODE));
            // scanInProgress is cleared in onActivityResult.
        } catch (Throwable t) {
            scanLog("fallback launch failed: " + t);
            scanInProgress = false;
            Toast.makeText(this, "扫码打开失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        IntentResult result = IntentIntegrator.parseActivityResult(requestCode, resultCode, intent);
        if (result != null) {
            scanLog("fallback result contents=" + (result.getContents() != null));
            scanInProgress = false;
            if (result.getContents() != null && !result.getContents().isEmpty()) {
                handleScannedContent(result.getContents().trim());
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        resumed = true;
        if (googleScanLaunched && googlePausedDuringScan && scanInProgress) {
            scanLog("resumed after google pause, 1s grace for callback");
            clearResumeGrace();
            resumeGrace = () -> {
                if (googlePhase && googleScanLaunched && scanInProgress && resumed) {
                    scanLog("no google callback after resume, fallback");
                    fallbackScan("Google 扫码没打开，改用内置扫码");
                }
            };
            scanHandler.postDelayed(resumeGrace, 1000);
        }
    }

    @Override
    public void onPause() {
        resumed = false;
        if (googleScanLaunched) {
            googlePausedDuringScan = true;
            scanLog("paused during google scan after "
                    + (System.currentTimeMillis() - scanStartedAt) + "ms");
        }
        super.onPause();
    }

    @Override
    public void onDestroy() {
        PrivacyGuard.clearRelockSuppression();
        disarmScanWatchdog();
        clearResumeGrace();
        scanHandler.removeCallbacksAndMessages(null);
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
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            runOnUiThread(action);
        }
    }

    private void handleScannedContent(String contents) {
        if (contents.startsWith("{")) {
            parseAndFillAsync(contents);
            return;
        }
        HViewerHttpClient.get(contents, null, new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                if (isFinishing() || isDestroyed()) return;
                if (!(result instanceof String)) {
                    showEditorError("输入规则格式错误");
                    return;
                }
                parseAndFillAsync((String) result);
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                if (!isFinishing() && !isDestroyed() && error != null) {
                    showEditorError(error.getErrorString());
                }
            }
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
            Site target = newSite;
            Site existing = siteHolder.getSiteByTitle(target.title);
            if (existing != null) {
                String oldCookie = existing.cookie;
                String oldHeader = existing.header;
                existing.replace(target);
                if (existing.cookie == null || existing.cookie.isEmpty())
                    existing.cookie = oldCookie;
                if (existing.header == null || existing.header.isEmpty())
                    existing.header = oldHeader;
                siteHolder.updateSite(existing);
                siteHolder.deleteDuplicateSites(existing.title, existing.sid);
                target = existing;
            } else {
                int sid = siteHolder.addSite(target);
                if (sid < 0) {
                    runOnUiThread(() -> {
                        submitting = false;
                        if (!isFinishing() && !isDestroyed()) {
                            showEditorError("插入数据库失败");
                        }
                    });
                    return;
                }
                target.sid = sid;
                target.index = sid;
                siteHolder.updateSiteIndex(target);
            }

            final Site finalSite = target;
            runOnUiThread(() -> {
                submitting = false;
                if (isFinishing() || isDestroyed()) return;
                HViewerApplication.temp = finalSite;
                setResult(RESULT_OK, new Intent());
                finish();
            });
        });
    }

    private Site parseSite(String json) {
        if (json == null || json.trim().isEmpty()) {
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) showEditorError("输入规则不能为空");
            });
            return null;
        }
        try {
            Site site = new Gson().fromJson(json, Site.class);
            if (site == null || site.indexUrl == null || site.indexUrl.trim().isEmpty()
                    || site.indexRule == null || site.indexRule.item == null || site.indexRule.idCode == null) {
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) showEditorError("输入的规则缺少信息");
                });
                return null;
            }
            return site;
        } catch (JsonSyntaxException e) {
            // Never log the whole rule JSON: it can carry cookies/headers
            AppLog.error("AddSiteActivity", "parseSite failed " + ruleHint(json), e);
            String rawDetail = (e.getCause() != null && e.getCause().getMessage() != null)
                    ? e.getCause().getMessage()
                    : (e.getMessage() != null ? e.getMessage() : "语法无效");
            final String detail = rawDetail.replace('\n', ' ').trim();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) showEditorError("输入规则 JSON 格式错误: " + detail);
            });
            return null;
        } catch (Exception e) {
            AppLog.error("AddSiteActivity", "parseSite failed " + ruleHint(json), e);
            String rawDetail = (e.getMessage() != null) ? e.getMessage() : "解析失败";
            final String detail = rawDetail.replace('\n', ' ').trim();
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) showEditorError("输入规则 JSON 格式错误: " + detail);
            });
            return null;
        }
    }

    /** Title + length only, for parse-failure logs (rule JSON may hold secrets). */
    private static String ruleHint(String json) {
        if (json == null) return "len=0";
        String title = "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"title\"\\s*:\\s*\"([^\"]{0,60})\"").matcher(json);
        if (m.find()) title = m.group(1);
        return "title=" + title + " len=" + json.length();
    }
}
