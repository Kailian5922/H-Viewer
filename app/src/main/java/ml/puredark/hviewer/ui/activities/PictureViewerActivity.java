package ml.puredark.hviewer.ui.activities;

import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.widget.Toast;

import androidx.core.content.FileProvider;
import androidx.core.util.Pair;
import androidx.documentfile.provider.DocumentFile;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.compose.PictureViewerComposeHost;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.FileType;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.ui.fragments.SettingFragment.DIREACTION_LEFT_TO_RIGHT;
import static ml.puredark.hviewer.ui.fragments.SettingFragment.DIREACTION_RIGHT_TO_LEFT;
import static ml.puredark.hviewer.ui.fragments.SettingFragment.DIREACTION_TOP_TO_BOTTOM;

/**
 * 图片浏览器（纯原生 Jetpack Compose）。
 */
public class PictureViewerActivity extends BaseActivity {

    private boolean volumeKeyEnabled = false;
    private String viewDirection = DIREACTION_LEFT_TO_RIGHT;
    private CollectionActivity collectionActivity;
    private Site site = null;
    private Collection collection = null;
    private List<Picture> pictures = null;
    private int currPos = 0;
    private int preloadPages = 2;
    private boolean viewHighRes = false;
    private final Set<Integer> resolving = new HashSet<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService bgExecutor = Executors.newFixedThreadPool(2);
    private volatile boolean activityDestroyed = false;

    private PictureViewerComposeHost.Controller composeController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MDStatusBarCompat.setImageTransparent(this);
        setSwipeBackEnable(false);

        if (HViewerApplication.temp instanceof CollectionActivity)
            collectionActivity = (CollectionActivity) HViewerApplication.temp;
        if (HViewerApplication.temp2 instanceof Site)
            site = (Site) HViewerApplication.temp2;
        if (HViewerApplication.temp3 instanceof Collection)
            collection = (Collection) HViewerApplication.temp3;
        if (HViewerApplication.temp4 instanceof List)
            pictures = (List<Picture>) HViewerApplication.temp4;

        if (site == null || collection == null || pictures == null) {
            Toast.makeText(this, "数据错误，请刷新后重试", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (collectionActivity != null)
            collectionActivity.setPictureViewerActivity(this);
        HViewerApplication.temp = null;
        HViewerApplication.temp2 = null;
        HViewerApplication.temp3 = null;
        HViewerApplication.temp4 = null;

        volumeKeyEnabled = (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_VOLUME_FLICK, true);
        viewHighRes = (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_HIGH_RES, false);
        Object preloadObj = SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_PRELOAD_PAGES, 2);
        preloadPages = (preloadObj instanceof Integer) ? Math.max(0, Math.min(10, (Integer) preloadObj)) : 2;
        currPos = getIntent().getIntExtra("position", 0);

        viewDirection = (String) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_DIRECTION, DIREACTION_LEFT_TO_RIGHT);
        if (!DIREACTION_LEFT_TO_RIGHT.equals(viewDirection)
                && !DIREACTION_RIGHT_TO_LEFT.equals(viewDirection)
                && !DIREACTION_TOP_TO_BOTTOM.equals(viewDirection)) {
            viewDirection = DIREACTION_LEFT_TO_RIGHT;
        }

        LinkedHashMap<String, String> headerMap = new LinkedHashMap<>();
        List<Pair<String, String>> siteHeaders = site.getHeaders();
        if (siteHeaders != null) {
            for (Pair<String, String> h : siteHeaders) {
                if (h != null && !TextUtils.isEmpty(h.first) && h.second != null) {
                    headerMap.put(h.first.trim(), h.second.trim());
                }
            }
        }

        composeController = new PictureViewerComposeHost.Controller(this);
        composeController.isVertical().setValue(DIREACTION_TOP_TO_BOTTOM.equals(viewDirection));
        composeController.getReverseLayout().setValue(DIREACTION_RIGHT_TO_LEFT.equals(viewDirection));
        composeController.getHighResEnabled().setValue(viewHighRes);
        composeController.getOneHandMode().setValue((boolean) SharedPreferencesUtil.getData(
                this, SettingFragment.KEY_PREF_VIEW_ONE_HAND, false));
        composeController.getPreloadPages().setValue(preloadPages);
        composeController.getDefaultHeaders().setValue(headerMap);
        composeController.setPictures(pictures);

        composeController.attach(currPos, new PictureViewerComposeHost.Callbacks() {
            @Override
            public void onBack() {
                finish();
            }

            @Override
            public void onPageChanged(int index) {
                currPos = index;
                preloadAdjacentPages(index);
            }

            @Override
            public void onToggleHighRes() {
                viewHighRes = !viewHighRes;
                composeController.getHighResEnabled().setValue(viewHighRes);
                if (pictures != null) {
                    for (int i = 0; i < pictures.size(); i++) {
                        Picture pic = pictures.get(i);
                        if (pic != null && !TextUtils.isEmpty(pic.pic)) {
                            resolvePictureUrl(i, true);
                        }
                    }
                }
                resolvePictureUrl(currPos, true);
            }

            @Override
            public void onRotateScreen() {
                int ori = getResources().getConfiguration().orientation;
                if (ori == Configuration.ORIENTATION_LANDSCAPE) {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
                } else {
                    setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
                }
            }

            @Override
            public void onRequestResolvePic(int index) {
                resolvePictureUrl(index, true);
            }

            @Override
            public void onSavePicture(int index) {
                savePicture(index);
            }

            @Override
            public void onSharePicture(int index) {
                sharePicture(index);
            }

            @Override
            public void onShowInfo(int index) {
                showInfo(index);
            }
        });
        preloadAdjacentPages(currPos);
    }

    public void notifyDataSetChanged(List<Picture> newPictures) {
        if (activityDestroyed || newPictures == null || composeController == null) return;
        mainHandler.post(() -> {
            if (activityDestroyed || isFinishing() || isDestroyed()) return;
            this.pictures = newPictures;
            composeController.setPictures(newPictures);
            preloadAdjacentPages(currPos);
        });
    }

    private void preloadAdjacentPages(int center) {
        if (activityDestroyed || pictures == null || pictures.isEmpty()) return;
        int max = Math.min(pictures.size() - 1, center + preloadPages);
        for (int i = center + 1; i <= max; i++) {
            resolvePictureUrl(i, true);
        }
        if (center - 1 >= 0) {
            resolvePictureUrl(center - 1, true);
        }
    }

    private void resolvePictureUrl(final int index, boolean forceHighRes) {
        if (activityDestroyed || pictures == null || index < 0 || index >= pictures.size()) return;
        final Picture picture = pictures.get(index);
        if (picture == null) return;

        if (!TextUtils.isEmpty(picture.pic)) {
            if (forceHighRes && viewHighRes && !TextUtils.isEmpty(picture.highRes)) {
                composeController.updateResolvedUrl(index, picture.highRes);
            } else {
                composeController.updateResolvedUrl(index, picture.pic);
            }
            return;
        }
        if (TextUtils.isEmpty(picture.url) || resolving.contains(index)) return;
        resolving.add(index);

        final String url = picture.url;
        if (site.hasFlag(Site.FLAG_SINGLE_PAGE_BIG_PICTURE)) {
            picture.pic = url;
            resolving.remove(index);
            String resolved = (forceHighRes && viewHighRes && !TextUtils.isEmpty(picture.highRes))
                    ? picture.highRes : url;
            composeController.updateResolvedUrl(index, resolved);
            return;
        }

        final Site siteSnapshot = site;
        HViewerHttpClient.get(url, siteSnapshot.getHeaders(), siteSnapshot.hasFlag(Site.FLAG_POST_PICTURE),
                new HViewerHttpClient.OnResponseListener() {
                    @Override
                    public void onSuccess(String contentType, Object result) {
                        if (activityDestroyed || isFinishing() || isDestroyed()) {
                            resolving.remove(index);
                            return;
                        }
                        if (!(result instanceof String)) {
                            resolving.remove(index);
                            return;
                        }
                        final String html = (String) result;
                        bgExecutor.execute(() -> {
                            if (activityDestroyed) return;
                            String picUrl = RuleParser.getPictureUrl(html, siteSnapshot.picUrlSelector, url);
                            if (TextUtils.isEmpty(picUrl) && siteSnapshot.extraRule != null && siteSnapshot.extraRule.pictureUrl != null) {
                                picUrl = RuleParser.getPictureUrl(html, siteSnapshot.extraRule.pictureUrl, url);
                            }
                            final String parsedUrl = picUrl;
                            mainHandler.post(() -> {
                                resolving.remove(index);
                                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                                if (!TextUtils.isEmpty(parsedUrl)) {
                                    picture.pic = parsedUrl;
                                    final String finalUrl = (viewHighRes && !TextUtils.isEmpty(picture.highRes))
                                            ? picture.highRes : parsedUrl;
                                    composeController.updateResolvedUrl(index, finalUrl);
                                }
                            });
                        });
                    }

                    @Override
                    public void onFailure(HViewerHttpClient.HttpError error) {
                        resolving.remove(index);
                    }
                });
    }

    private void showSnackBarOnUi(final String msg) {
        mainHandler.post(() -> {
            if (!activityDestroyed && !isFinishing() && !isDestroyed()) {
                showSnackBar(msg);
            }
        });
    }

    private void savePicture(int index) {
        if (pictures == null || index < 0 || index >= pictures.size()) return;
        final Picture picture = pictures.get(index);
        final String url = (viewHighRes && !TextUtils.isEmpty(picture.highRes)) ? picture.highRes
                : (!TextUtils.isEmpty(picture.pic) ? picture.pic : picture.url);
        if (TextUtils.isEmpty(url)) {
            showSnackBar("图片地址为空");
            return;
        }
        ImageLoader.fetchImageBytes(this, url, site.cookie, picture.referer,
                new ImageLoader.ImageBytesCallback() {
                    @Override
                    public void onSuccess(byte[] bytes) {
                        if (activityDestroyed) return;
                        if (bytes == null || bytes.length == 0) {
                            showSnackBarOnUi("图片下载失败");
                            return;
                        }
                        try {
                            String postfix = FileType.getFileType(bytes, FileType.TYPE_IMAGE);
                            if (TextUtils.isEmpty(postfix)) postfix = "jpg";
                            String fileName = FileHelper.filenameFilter(collection.title) + "_" + (index + 1) + "." + postfix;
                            DocumentFile doc = FileHelper.createFileIfNotExist(fileName, DownloadManager.getDownloadPath(), "Pictures");
                            if (doc != null) {
                                FileHelper.writeBytes(bytes, doc);
                                showSnackBarOnUi("已保存到 " + Uri.decode(doc.getUri().toString()));
                            } else {
                                showSnackBarOnUi("保存失败，请检查下载目录");
                            }
                        } catch (Exception e) {
                            e.printStackTrace();
                            showSnackBarOnUi("保存失败");
                        }
                    }

                    @Override
                    public void onFailure(Throwable error) {
                        showSnackBarOnUi("图片下载失败");
                    }
                });
    }

    private void sharePicture(int index) {
        if (pictures == null || index < 0 || index >= pictures.size()) return;
        final Picture picture = pictures.get(index);
        final String url = (viewHighRes && !TextUtils.isEmpty(picture.highRes)) ? picture.highRes
                : (!TextUtils.isEmpty(picture.pic) ? picture.pic : picture.url);
        if (TextUtils.isEmpty(url)) return;
        ImageLoader.fetchImageBytes(this, url, site.cookie, picture.referer,
                new ImageLoader.ImageBytesCallback() {
                    @Override
                    public void onSuccess(byte[] bytes) {
                        if (activityDestroyed) return;
                        if (bytes == null || bytes.length == 0) {
                            showSnackBarOnUi("分享失败");
                            return;
                        }
                        try {
                            String postfix = FileType.getFileType(bytes, FileType.TYPE_IMAGE);
                            if (TextUtils.isEmpty(postfix)) postfix = "jpg";
                            File shareDir = new File(getCacheDir(), "share");
                            if (!shareDir.exists()) {
                                shareDir.mkdirs();
                            } else {
                                // Prune old temp share files (> 30 min) so cache does not grow unboundedly.
                                File[] oldFiles = shareDir.listFiles();
                                if (oldFiles != null) {
                                    long cutoff = System.currentTimeMillis() - 30L * 60L * 1000L;
                                    for (File f : oldFiles) {
                                        if (f.isFile() && f.lastModified() < cutoff) {
                                            f.delete();
                                        }
                                    }
                                }
                            }
                            File outFile = new File(shareDir, "share_" + System.currentTimeMillis() + "." + postfix);
                            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                                fos.write(bytes);
                                fos.flush();
                            }
                            final Uri shareUri = FileProvider.getUriForFile(
                                    PictureViewerActivity.this,
                                    getPackageName() + ".fileprovider",
                                    outFile);
                            mainHandler.post(() -> {
                                if (activityDestroyed || isFinishing() || isDestroyed()) return;
                                try {
                                    Intent intent = new Intent(Intent.ACTION_SEND);
                                    intent.setType("image/*");
                                    intent.putExtra(Intent.EXTRA_STREAM, shareUri);
                                    intent.setClipData(ClipData.newRawUri("", shareUri));
                                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                    startActivity(Intent.createChooser(intent, "分享图片"));
                                } catch (Exception e) {
                                    e.printStackTrace();
                                    showSnackBar("分享失败");
                                }
                            });
                        } catch (Exception e) {
                            e.printStackTrace();
                            showSnackBarOnUi("分享失败");
                        }
                    }

                    @Override
                    public void onFailure(Throwable error) {
                        showSnackBarOnUi("分享失败");
                    }
                });
    }

    private void showInfo(int index) {
        if (pictures == null || index < 0 || index >= pictures.size()) return;
        Picture pic = pictures.get(index);
        StringBuilder sb = new StringBuilder();
        sb.append("页码: ").append(index + 1).append(" / ").append(pictures.size()).append("\n");
        if (!TextUtils.isEmpty(pic.url)) sb.append("页面: ").append(pic.url).append("\n");
        if (!TextUtils.isEmpty(pic.pic)) sb.append("图片: ").append(pic.pic).append("\n");
        if (!TextUtils.isEmpty(pic.highRes)) sb.append("高清: ").append(pic.highRes).append("\n");
        if (!TextUtils.isEmpty(pic.thumbnail)) sb.append("缩略: ").append(pic.thumbnail);
        composeController.getInfoLines().setValue(sb.toString());
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (volumeKeyEnabled && composeController != null) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                composeController.requestRelativePage(-1);
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                composeController.requestRelativePage(1);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (volumeKeyEnabled && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onDestroy() {
        activityDestroyed = true;
        mainHandler.removeCallbacksAndMessages(null);
        bgExecutor.shutdownNow();
        if (collectionActivity != null) {
            collectionActivity.setPictureViewerActivity(null);
            collectionActivity = null;
        }
        super.onDestroy();
    }
}
