package ml.puredark.hviewer.ui.fragments;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.app.FragmentTransaction;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import android.support.annotation.NonNull;
import android.support.v4.provider.DocumentFile;
import android.support.v4.util.Pair;
import android.support.v7.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.Toast;

import com.facebook.common.util.ByteConstants;
import com.facebook.drawee.backends.pipeline.Fresco;
import com.facebook.imagepipeline.core.ImagePipeline;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import net.rdrei.android.dirchooser.DirectoryChooserConfig;
import net.rdrei.android.dirchooser.DirectoryChooserFragment;

import java.util.ArrayList;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.configs.Names;
import ml.puredark.hviewer.configs.UrlConfig;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.DataBackup;
import ml.puredark.hviewer.helpers.DataRestore;
import ml.puredark.hviewer.helpers.DynamicIjkLibLoader;
import ml.puredark.hviewer.helpers.DynamicLibDownloader;
import ml.puredark.hviewer.helpers.FileHelper;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.UpdateManager;
import ml.puredark.hviewer.http.DownloadUtil;
import ml.puredark.hviewer.http.HViewerHttpClient;
import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.activities.LicenseActivity;
import ml.puredark.hviewer.ui.activities.PrivacyActivity;
import ml.puredark.hviewer.ui.preferences.LongClickPreference;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;
import ml.puredark.hviewer.utils.DensityUtil;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.warp.WarpManager;

import static android.app.Activity.RESULT_OK;
import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Created by PureDark on 2016/9/25.
 */
public class SettingFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener, DirectoryChooserFragment.OnFragmentInteractionListener {
    public static final String KEY_PREF_PROXY_DETAIL = "pref_proxy_detail";
    public static final String KEY_PREF_PROXY_ENABLED = "pref_proxy_enabled";
    public static final String KEY_PREF_PROXY_REQUEST = "pref_proxy_request";
    public static final String KEY_PREF_PROXY_PICTURE = "pref_proxy_picture";
    public static final String KEY_PREF_PROXY_SERVER = "pref_proxy_server";

    public static final String KEY_PRER_VIEW_REMLASTSITE = "pref_view_rememberLastSite";
    public static final String KEY_PREF_VIEW_HIGH_RES = "pref_view_high_res";
    public static final String KEY_PREF_VIEW_PRELOAD_PAGES = "pref_view_preload_pages";
    public static final String KEY_PREF_VIEW_DIRECTION = "pref_view_direction";
    public static final String KEY_PREF_VIEW_VOLUME_FLICK = "pref_view_volume_flick";
    public static final String KEY_PREF_VIEW_ONE_PIC_GALLERY = "pref_view_one_pic_gallery";
    public static final String KEY_PREF_VIEW_ONE_HAND = "pref_view_one_hand";
    public static final String KEY_PREF_VIEW_VIDEO_PLAYER = "pref_view_video_player";

    public static final String DIREACTION_LEFT_TO_RIGHT = mContext.getResources().getStringArray(R.array.settings_view_direction_values)[0];
    public static final String DIREACTION_RIGHT_TO_LEFT = mContext.getResources().getStringArray(R.array.settings_view_direction_values)[1];
    public static final String DIREACTION_TOP_TO_BOTTOM = mContext.getResources().getStringArray(R.array.settings_view_direction_values)[2];

    public static final String VIDEO_IJKPLAYER = mContext.getResources().getStringArray(R.array.settings_view_video_player_values)[0];
    public static final String VIDEO_H5PLAYER = mContext.getResources().getStringArray(R.array.settings_view_video_player_values)[1];
    public static final String VIDEO_OTHERPLAYER = mContext.getResources().getStringArray(R.array.settings_view_video_player_values)[2];

    public static final String KEY_PREF_DOWNLOAD_HIGH_RES = "pref_download_high_res";
    public static final String KEY_PREF_DOWNLOAD_NOMEDIA = "pref_download_nomedia";
    public static final String KEY_PREF_DOWNLOAD_PATH = "pref_download_path";
    public static final String KEY_PREF_DOWNLOAD_IMPORT = "pref_download_import";

    public static final String KEY_PREF_FAVOURITE_EXPORT = "pref_favourite_export";
    public static final String KEY_PREF_FAVOURITE_IMPORT = "pref_favourite_import";

    public static final String KEY_PREF_CACHE_SIZE = "pref_cache_size";
    public static final String KEY_PREF_CACHE_CLEAN = "pref_cache_clean";

    public static final String KEY_PREF_BKRS_BACKUP = "pref_backupandrestore_backup";
    public static final String KEY_PREF_BKRS_RESTORE = "pref_backupandrestore_restore";

    public static final String KEY_PREF_LOCK_METHODS_DETAIL = "pref_lock_methods_detail";

    public static final String KEY_PREF_ABOUT_UPGRADE = "pref_about_upgrade";
    public static final String KEY_PREF_ABOUT_LICENSE = "pref_about_license";
    public static final String KEY_PREF_ABOUT_PRIVACY = "pref_about_privacy";
    public static final String KEY_PREF_ABOUT_H_VIEWER = "pref_about_h_viewer";

    public static final String KEY_PREF_MODE_R18_ENABLED = "pref_mode_r18_enabled";

    public static final String KEY_LAST_SITE_ID = "last_site_id";

    public static final String KEY_FIRST_TIME = "key_first_time";

    public static final String KEY_CUSTOM_HEADER_IMAGE = "key_custom_header_image";

    private static final int RESULT_CHOOSE_DIRECTORY = 1;

    private BaseActivity activity;
    private DirectoryChooserFragment mDialog;

    private boolean checking = false;

    private final WarpManager.Listener warpListener = (state, detail) -> refreshWarpPrefs();

    //是否已打开路径选择器
    private boolean opened = false;

    public SettingFragment() {
    }

    @SuppressLint("ValidFragment")
    public SettingFragment(BaseActivity activity) {
        this.activity = activity;
    }

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName(SharedPreferencesUtil.FILE_NAME);
        addPreferencesFromResource(R.xml.preferences);
        PreferenceCardHelper.applyLayouts(getPreferenceScreen());

        String downloadPath = DownloadManager.getDownloadPath();
        if (downloadPath != null) {
            String displayPath = Uri.decode(downloadPath);
            getPreferenceManager().findPreference(KEY_PREF_DOWNLOAD_PATH).setSummary(displayPath);
        }
        ListPreference listPreference = (ListPreference) getPreferenceManager().findPreference(KEY_PREF_VIEW_DIRECTION);
        CharSequence[] entries = listPreference.getEntries();
        int i = listPreference.findIndexOfValue(listPreference.getValue());
        i = (i <= 0) ? 0 : i;
        listPreference.setSummary(entries[i]);
        listPreference.setOnPreferenceChangeListener(this);
        listPreference = (ListPreference) getPreferenceManager().findPreference(KEY_PREF_VIEW_VIDEO_PLAYER);
        entries = listPreference.getEntries();
        i = listPreference.findIndexOfValue(listPreference.getValue());
        i = (i <= 0) ? 0 : i;
        listPreference.setSummary(entries[i]);
        listPreference.setOnPreferenceChangeListener(this);

        getPreferenceScreen().setOnPreferenceChangeListener(this);
        final DirectoryChooserConfig config = DirectoryChooserConfig.builder()
                .initialDirectory((downloadPath.startsWith("/")) ? downloadPath : DownloadManager.DEFAULT_PATH)
                .newDirectoryName("download")
                .allowNewDirectoryNameModification(true)
                .build();
        mDialog = DirectoryChooserFragment.newInstance(config);
        mDialog.setTargetFragment(this, 0);

        float size = (float) Fresco.getImagePipelineFactory().getMainFileCache().getSize() / ByteConstants.MB;
        Preference cacheCleanPreference = getPreferenceManager().findPreference(KEY_PREF_CACHE_CLEAN);
        cacheCleanPreference.setSummary(String.format("已使用 %.2f MB", size));

        LongClickPreference prefDownloadPath = (LongClickPreference) getPreferenceManager().findPreference(KEY_PREF_DOWNLOAD_PATH);
        prefDownloadPath.setOnLongClickListener(v -> {
            OpenUiSheet.showOptions(
                    activity,
                    "选择路径方式",
                    new String[]{"系统文档（新）", "路径选择框（旧）"},
                    -1,
                    pos -> {
                        if (pos == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                            intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                            try {
                                startActivityForResult(intent, RESULT_CHOOSE_DIRECTORY);
                            } catch (ActivityNotFoundException e) {
                                e.printStackTrace();
                                mDialog.show(getFragmentManager(), null);
                            }
                            new Handler().postDelayed(() -> {
                                if (!opened)
                                    activity.showSnackBar("如无法开启系统文档，长按使用旧工具");
                            }, 1000);
                        } else if (pos == 1) {
                            mDialog.show(getFragmentManager(), null);
                        } else
                            activity.showSnackBar("当前系统版本不支持");
                    });
            return true;
        });
    }

    private View warpHeroCard;
    private View warpHeroIconBg;
    private android.widget.ImageView warpHeroIcon;
    private TextView warpHeroTitle;
    private TextView warpHeroStatus;
    private android.widget.Switch warpHeroSwitch;
    private boolean updatingHeroSwitch = false;

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        View hero = LayoutInflater.from(activity).inflate(R.layout.view_settings_hero, null, false);
        warpHeroCard = hero.findViewById(R.id.warp_hero_card);
        warpHeroIconBg = hero.findViewById(R.id.warp_hero_icon_bg);
        warpHeroIcon = (android.widget.ImageView) hero.findViewById(R.id.warp_hero_icon);
        warpHeroTitle = (TextView) hero.findViewById(R.id.warp_hero_title);
        warpHeroStatus = (TextView) hero.findViewById(R.id.warp_hero_status);
        warpHeroSwitch = (android.widget.Switch) hero.findViewById(R.id.warp_hero_switch);
        if (warpHeroCard != null) {
            PreferenceCardHelper.attachPressFeedback(warpHeroCard);
            warpHeroCard.setOnClickListener(v -> showWarpDialog());
        }
        if (warpHeroSwitch != null) {
            warpHeroSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
                if (updatingHeroSwitch || activity == null) return;
                WarpManager.get(activity).setEnabled(isChecked);
            });
        }
        PreferenceCardHelper.apply(this, hero);
        PreferenceCardHelper.bindScrollTitleFade(this, "设置");
        refreshWarpPrefs();
    }

    private void refreshWarpPrefs() {
        if (getPreferenceManager() == null || activity == null) return;
        WarpManager warp = WarpManager.get(activity);
        boolean enabled = warp.isEnabledPref();
        boolean active = warp.getState() == WarpManager.State.ON
                || warp.getState() == WarpManager.State.STARTING;

        if (warpHeroCard != null) {
            warpHeroCard.setBackgroundResource(active ? R.drawable.bg_m3e_hero_on : R.drawable.bg_m3e_hero_off);
        }
        if (warpHeroIconBg != null && warpHeroIcon != null) {
            float d = activity.getResources().getDisplayMetrics().density;
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            bg.setCornerRadius(14 * d);
            bg.setColor(active ? 0x2EFFFFFF : 0xFFE3F4EE);
            warpHeroIconBg.setBackground(bg);
            warpHeroIcon.setColorFilter(active ? 0xFFFFFFFF : 0xFF0F9D82,
                    android.graphics.PorterDuff.Mode.SRC_IN);
        }
        if (warpHeroTitle != null) {
            warpHeroTitle.setTextColor(active ? 0xFFFFFFFF : 0xFF141C19);
        }
        if (warpHeroStatus != null) {
            warpHeroStatus.setTextColor(active ? 0xE6FFFFFF : 0xFF5A6661);
            String detail = warp.getDetail();
            if (warp.getState() == WarpManager.State.ON) {
                String ep = warp.getBestEndpoint();
                long rtt = warp.getBestRttMs();
                String loc = "";
                if (detail != null) {
                    int lp = detail.indexOf(" (");
                    int rp = lp >= 0 ? detail.indexOf(")", lp) : -1;
                    if (lp >= 0 && rp > lp + 2) {
                        loc = " · " + detail.substring(lp + 2, rp);
                    }
                }
                if (ep != null && !ep.isEmpty()) {
                    String host = ep.contains(":") ? ep.substring(0, ep.indexOf(':')) : ep;
                    warpHeroStatus.setText("已连接 · " + host + (rtt >= 0 ? " · " + rtt + "ms" : "") + loc);
                } else {
                    warpHeroStatus.setText("已连接 · 点按管理节点" + loc);
                }
            } else if ("未开启".equals(detail)) {
                warpHeroStatus.setText("未开启 · 点按管理节点与账号");
            } else {
                warpHeroStatus.setText(detail);
            }
        }
        if (warpHeroSwitch != null && warpHeroSwitch.isChecked() != enabled) {
            updatingHeroSwitch = true;
            warpHeroSwitch.setChecked(enabled);
            updatingHeroSwitch = false;
        }
    }

    private void showWarpDialog() {
        WarpManager warp = WarpManager.get(activity);
        String best = warp.getBestEndpoint();
        long rtt = warp.getBestRttMs();
        boolean isOn = warp.getState() == WarpManager.State.ON;
        boolean isStarting = warp.getState() == WarpManager.State.STARTING;
        float d = activity.getResources().getDisplayMetrics().density;

        View root = LayoutInflater.from(activity).inflate(R.layout.dialog_warp_sheet, null, false);
        final Dialog sheet = OpenUiSheet.createFloatingDialog(activity, root);

        View closeBtn = root.findViewById(R.id.warp_sheet_close);
        if (closeBtn != null) closeBtn.setOnClickListener(v -> sheet.dismiss());

        TextView badge = (TextView) root.findViewById(R.id.warp_sheet_badge);
        if (badge != null) {
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setCornerRadius(10 * d);
            if (isOn) {
                badge.setText("已连接");
                badge.setTextColor(0xFF084C3E);
                bg.setColor(0xFFD3F2E7);
            } else if (isStarting) {
                badge.setText("连接中");
                badge.setTextColor(0xFF084C3E);
                bg.setColor(0xFFE6ECE9);
            } else {
                badge.setText("未开启");
                badge.setTextColor(0xFF5A6661);
                bg.setColor(0xFFE6ECE9);
            }
            badge.setBackground(bg);
        }

        TextView nodeTv = (TextView) root.findViewById(R.id.warp_sheet_node);
        TextView metaTv = (TextView) root.findViewById(R.id.warp_sheet_meta);
        if (nodeTv != null) {
            if (best != null && !best.isEmpty()) {
                nodeTv.setText("节点  " + best + (rtt >= 0 ? "  ·  " + rtt + "ms" : ""));
            } else {
                nodeTv.setText(warp.getDetail());
            }
        }
        if (metaTv != null) {
            StringBuilder meta = new StringBuilder();
            meta.append("账号：").append(warp.accountSummary());
            String detail = warp.getDetail();
            int exitIdx = detail != null ? detail.indexOf("出口 ") : -1;
            if (exitIdx >= 0) {
                meta.append("\n").append(detail.substring(exitIdx));
            }
            metaTv.setText(meta.toString());
        }

        android.widget.Switch prefSw = (android.widget.Switch) root.findViewById(R.id.warp_sheet_pref_switch);
        View prefRow = root.findViewById(R.id.warp_sheet_pref_row);
        if (prefSw != null) {
            prefSw.setChecked(warp.isPreferredEnabled());
            prefSw.setOnCheckedChangeListener((b, checked) -> warp.setPreferredEnabled(checked));
            if (prefRow != null) {
                PreferenceCardHelper.attachPressFeedback(prefRow);
                prefRow.setOnClickListener(v -> prefSw.setChecked(!prefSw.isChecked()));
            }
        }

        int[] ids = {R.id.warp_act_reprobe, R.id.warp_act_exitip, R.id.warp_act_register,
                R.id.warp_act_license, R.id.warp_act_import, R.id.warp_act_log};
        int[] actions = {3, 4, 0, 1, 2, 5};
        for (int i = 0; i < ids.length; i++) {
            final int act = actions[i];
            View v = root.findViewById(ids[i]);
            if (v != null) {
                PreferenceCardHelper.attachPressFeedback(v);
                v.setOnClickListener(clicked -> {
                    sheet.dismiss();
                    onWarpAction(act);
                });
            }
        }

        sheet.show();
    }

    private void onWarpAction(int which) {
        WarpManager warp = WarpManager.get(activity);
        if (which == 0) {
            OpenUiSheet.showConfirm(
                    activity,
                    "重新注册免费账号",
                    "将清除当前账号配置并重新向 Cloudflare 注册新的免费 WARP 账号（含 Reserved 标识）。",
                    "重新注册",
                    true,
                    () -> {
                        warp.resetAccount();
                        activity.showSnackBar("已清除旧账号，正在重新注册…");
                        refreshWarpPrefs();
                    });
        } else if (which == 1) {
            OpenUiSheet.showInput(
                    activity,
                    "绑定 WARP+ 密钥",
                    "绑定到当前注册账号；若是导入的配置会自动先注册新账号再绑定",
                    "xxxxxx-xxxxxx-xxxxxx",
                    "",
                    false,
                    "绑定",
                    key -> {
                        activity.showSnackBar("正在绑定 WARP+ 密钥…");
                        warp.applyLicenseAsync(key, m -> {
                            activity.showSnackBar(m);
                            refreshWarpPrefs();
                        });
                    });
        } else if (which == 2) {
            OpenUiSheet.showInput(
                    activity,
                    "导入 WireGuard 配置",
                    "粘贴包含 PrivateKey / Address / PublicKey / Endpoint / Reserved 的完整配置",
                    "[Interface]\nPrivateKey = ...",
                    "",
                    true,
                    "导入",
                    cfg -> {
                        String err = warp.importConfig(cfg);
                        activity.showSnackBar(err == null ? "已导入 WARP 配置" : err);
                        refreshWarpPrefs();
                    });
        } else if (which == 3) {
            warp.reprobe();
            refreshWarpPrefs();
        } else if (which == 4) {
            warp.refreshExitIp();
        } else {
            final String log = warp.readLogTail();
            OpenUiSheet.showLog(activity, "WARP 连接日志", log, () -> {
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(
                        android.content.ClipData.newPlainText("warp.log", log));
                activity.showSnackBar("连接日志已复制");
            });
        }
    }

    @Override
    public void onDestroyView() {
        if (activity != null) {
            View toolbarTitle = activity.findViewById(R.id.tv_title);
            if (toolbarTitle != null) toolbarTitle.setAlpha(1f);
        }
        super.onDestroyView();
    }

    @Override
    public void onPause() {
        super.onPause();
        opened = true;
        if (activity != null) WarpManager.get(activity).removeListener(warpListener);
    }

    @Override
    public void onResume() {
        super.onResume();
        opened = false;
        if (activity != null) WarpManager.get(activity).addListener(warpListener);
        refreshWarpPrefs();
    }

    @Override
    public void onSelectDirectory(@NonNull String path) {
        SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_DOWNLOAD_PATH, Uri.encode(path));
        getPreferenceManager().findPreference(KEY_PREF_DOWNLOAD_PATH).setSummary(Uri.decode(path));
        mDialog.dismiss();
    }

    @Override
    public void onCancelChooser() {
        mDialog.dismiss();
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference.getKey().equals(KEY_PREF_PROXY_SERVER)) {
            preference.setSummary((String) newValue);
        } else if (preference.getKey().equals(KEY_PREF_VIEW_DIRECTION)) {
            ListPreference directionPreference = (ListPreference) preference;
            CharSequence[] entries = directionPreference.getEntries();
            int i = directionPreference.findIndexOfValue((String) newValue);
            i = (i <= 0) ? 0 : i;
            directionPreference.setSummary(entries[i]);
        } else if (preference.getKey().equals(KEY_PREF_VIEW_VIDEO_PLAYER)) {
            ListPreference videoPlayerPreference = (ListPreference) preference;
            CharSequence[] entries = videoPlayerPreference.getEntries();
            int i = videoPlayerPreference.findIndexOfValue((String) newValue);
            i = (i <= 0) ? 0 : i;
            videoPlayerPreference.setSummary(entries[i]);
            if (VIDEO_IJKPLAYER.equals(newValue) && !DynamicIjkLibLoader.isLibrariesDownloaded()) {
                // 未下载播放器解码so包
                new DynamicLibDownloader(activity).checkDownloadLib();
            }
        }
        return true;
    }

    @Override
    public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference) {
        if (preference.getKey().equals(KEY_PREF_ABOUT_UPGRADE)) {
            //检查新版本
            if (!checking)
                UpdateManager.checkUpdate(activity);
        } else if (preference.getKey().equals(KEY_PREF_BKRS_BACKUP)) {
            //备份
            OpenUiSheet.showConfirm(
                    activity,
                    "备份设置与站点",
                    "将会覆盖之前保存在下载目录中的备份文件。",
                    "开始备份",
                    false,
                    () -> {
                        String backup = new DataBackup().DoBackup();
                        activity.showSnackBar(backup);
                    });

        } else if (preference.getKey().equals(KEY_PREF_BKRS_RESTORE)) {
            //还原
            OpenUiSheet.showConfirm(
                    activity,
                    "恢复备份",
                    "从备份中恢复站点与设置；如已存在同名站点则不会覆盖。",
                    "开始恢复",
                    false,
                    () -> {
                        String restore = new DataRestore().DoRestore();
                        Intent intent = new Intent();
                        activity.setResult(RESULT_OK, intent);
                        Toast.makeText(activity, restore, Toast.LENGTH_LONG).show();
                        activity.finish();
                    });

        } else if (preference.getKey().equals(KEY_PREF_ABOUT_LICENSE)) {
            //开源协议
            Intent intent = new Intent(activity, LicenseActivity.class);
            startActivity(intent);
        } else if (preference.getKey().equals(KEY_PREF_ABOUT_PRIVACY)) {
            //隐私权政策
            Intent intent = new Intent(activity, PrivacyActivity.class);
            startActivity(intent);
        } else if (preference.getKey().equals(KEY_PREF_ABOUT_H_VIEWER)) {
            //关于
            FragmentTransaction transaction = getFragmentManager().beginTransaction();
            transaction.replace(R.id.setting_content, new AboutFragment(activity));
            transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN);
            transaction.addToBackStack(null);
            transaction.commit();
        } else if (preference.getKey().equals(KEY_PREF_DOWNLOAD_PATH)) {
            //下载路径
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try {
                    startActivityForResult(intent, RESULT_CHOOSE_DIRECTORY);
                } catch (ActivityNotFoundException e) {
                    e.printStackTrace();
                    mDialog.show(getFragmentManager(), null);
                }
                new Handler().postDelayed(() -> {
                    if (!opened)
                        activity.showSnackBar("如无法开启系统文档，长按使用旧工具");
                }, 1000);
            } else {
                mDialog.show(getFragmentManager(), null);
            }
        } else if (preference.getKey().equals(KEY_PREF_DOWNLOAD_IMPORT)) {
            //导入已下载
            OpenUiSheet.showConfirm(
                    activity,
                    "导入已下载图册",
                    "将扫描当前指定的下载目录并导入本地已下载的图册。",
                    "开始扫描",
                    false,
                    this::DownloadedImport);
        } else if (preference.getKey().equals(KEY_PREF_FAVOURITE_EXPORT)) {
            //导出收藏夹
            OpenUiSheet.showConfirm(
                    activity,
                    "导出收藏夹",
                    "将所有收藏夹分组与条目导出至当前指定的下载目录。",
                    "导出",
                    false,
                    () -> {
                        DocumentFile file = FileHelper.createFileIfNotExist(Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname);
                        if (file != null) {
                            FavouriteHolder holder = new FavouriteHolder(activity);
                            String json = new Gson().toJson(holder.getFavourites());
                            FileHelper.writeString(json, file);
                            holder.onDestroy();
                            activity.showSnackBar("导出收藏夹成功");
                        } else
                            activity.showSnackBar("创建文件失败，请检查下载目录");
                    });
        } else if (preference.getKey().equals(KEY_PREF_FAVOURITE_IMPORT)) {
            //导入收藏夹
            OpenUiSheet.showConfirm(
                    activity,
                    "导入收藏夹",
                    "将从当前指定的下载目录读取收藏夹备份并合并到现有收藏。",
                    "导入",
                    false,
                    () -> {
                        String json = FileHelper.readString(Names.favouritesname, DownloadManager.getDownloadPath(), Names.backupdirname);
                        if (json == null) {
                            activity.showSnackBar("未在下载目录中找到收藏夹备份");
                        } else {
                            try {
                                List<Pair<CollectionGroup, List<LocalCollection>>> favGroups =
                                        new Gson().fromJson(json, new TypeToken<ArrayList<Pair<CollectionGroup, ArrayList<LocalCollection>>>>() {
                                        }.getType());
                                FavouriteHolder holder = new FavouriteHolder(activity);
                                for (Pair<CollectionGroup, List<LocalCollection>> pair : favGroups) {
                                    Logger.d("DataStore", "" + pair.first);
                                    CollectionGroup group = holder.getGroupByTitle(pair.first.title);
                                    if (group == null) {
                                        group = pair.first;
                                        group.gid = holder.addFavGroup(group);
                                    }
                                    for (LocalCollection collection : pair.second) {
                                        collection.gid = group.gid;
                                        holder.addFavourite(collection);
                                    }
                                }
                                holder.onDestroy();
                                activity.showSnackBar("导入收藏夹成功");
                            } catch (Exception e) {
                                e.printStackTrace();
                                activity.showSnackBar("导入收藏夹失败");
                            }
                        }
                    });
        } else if (preference.getKey().equals(KEY_PREF_CACHE_CLEAN)) {
            //清空图片缓存
            OpenUiSheet.showConfirm(
                    activity,
                    "清空图片缓存",
                    "清理本地磁盘图片缓存，近期浏览过的图片再次查看时将重新加载。",
                    "清空缓存",
                    true,
                    () -> {
                        ImagePipeline imagePipeline = Fresco.getImagePipeline();
                        imagePipeline.clearDiskCaches();
                        activity.showSnackBar("缓存清理成功");
                        preference.setSummary("已使用 0.00 MB");
                    });
        } else if (preference.getKey().equals(WarpManager.KEY_PREF_WARP_STATUS)) {
            showWarpDialog();
        } else if (preference.getKey().equals(KEY_PREF_PROXY_DETAIL)) {
            //PROXY代理
            FragmentTransaction transaction = getFragmentManager().beginTransaction();
            transaction.replace(R.id.setting_content, new ProxyFragment(activity));
            transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN);
            transaction.addToBackStack(null);
            transaction.commit();
        } else if (preference.getKey().equals(KEY_PREF_LOCK_METHODS_DETAIL)) {
            //应用解锁方式
            FragmentTransaction transaction = getFragmentManager().beginTransaction();
            transaction.replace(R.id.setting_content, new LockMethodFragment(activity));
            transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN);
            transaction.addToBackStack(null);
            transaction.commit();
        }
        return super.onPreferenceTreeClick(preferenceScreen, preference);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (resultCode == RESULT_OK) {
            if (requestCode == RESULT_CHOOSE_DIRECTORY) {
                Uri uriTree = data.getData();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    try {
                        getActivity().getContentResolver().takePersistableUriPermission(
                                uriTree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (SecurityException e) {
                        e.printStackTrace();
                    }
                }
                String path = uriTree.toString();
                String displayPath = Uri.decode(path);
                SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_DOWNLOAD_PATH, path);
                getPreferenceManager().findPreference(KEY_PREF_DOWNLOAD_PATH).setSummary(displayPath);
            }
        }
    }

    public void DownloadedImport() {
        // 关闭边缘滑动返回
        activity.setSwipeBackEnable(false);
        // 阻止退出
        activity.setAllowExit(false);
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_loading, null);
        TextView tvLoadingText = (TextView) view.findViewById(R.id.tv_loading_text);
        tvLoadingText.setText("正在导入已下载图册");
        final Dialog dialog = new AlertDialog.Builder(activity)
                .setView(view)
                .create();
        dialog.setCanceledOnTouchOutside(false);
        //设置对话框位置
        WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
        lp.width = DensityUtil.getScreenWidth(activity) - DensityUtil.dp2px(activity, 64);
        dialog.getWindow().setAttributes(lp);
        dialog.show();
        new Thread(() -> {
            DownloadTaskHolder holder = new DownloadTaskHolder(activity);
            final int count = holder.scanPathForDownloadTask(DownloadManager.getDownloadPath());
            holder.onDestroy();
            activity.runOnUiThread(() -> {
                if (count > 0)
                    Toast.makeText(mContext, "成功导入" + count + "个已下载图册", Toast.LENGTH_SHORT).show();
                else if (count == 0)
                    Toast.makeText(mContext, "未发现不在下载管理中的已下载图册", Toast.LENGTH_SHORT).show();
                else
                    Toast.makeText(mContext, "导入失败", Toast.LENGTH_SHORT).show();
            });
            activity.setSwipeBackEnable(true);
            activity.setAllowExit(true);
            dialog.dismiss();
        }).start();
    }

}
