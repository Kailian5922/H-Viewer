package ml.puredark.hviewer.ui.fragments;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.app.FragmentTransaction;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceFragment;
import androidx.appcompat.app.AlertDialog;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.dataholders.DownloadTaskHolder;
import ml.puredark.hviewer.download.DownloadManager;
import ml.puredark.hviewer.helpers.UpdateManager;
import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;
import ml.puredark.hviewer.utils.DensityUtil;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.vless.VlessManager;
import ml.puredark.hviewer.warp.WarpManager;
import ml.puredark.hviewer.helpers.AppLog;

import static android.app.Activity.RESULT_OK;
import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Created by PureDark on 2016/9/25.
 */
public class SettingFragment extends PreferenceFragment {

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

    public static final String KEY_PREF_FAVOURITE_AUTO_CLASSIFY = "pref_favourite_auto_classify";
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

    private final WarpManager.Listener warpListener = (state, detail) -> refreshWarpPrefs();
    private final VlessManager.Listener vlessListener = (state, detail) -> refreshWarpPrefs();

    public SettingFragment() {
    }

    @SuppressLint("ValidFragment")
    public SettingFragment(BaseActivity activity) {
        this.activity = activity;
    }

    private ml.puredark.hviewer.ui.compose.SettingsMainHost.Controller composeController;
    private final java.util.concurrent.ExecutorService ioExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (activity == null && getActivity() instanceof BaseActivity) {
            activity = (BaseActivity) getActivity();
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, android.view.ViewGroup container, Bundle savedInstanceState) {
        if (activity == null && getActivity() instanceof BaseActivity) {
            activity = (BaseActivity) getActivity();
        }
        composeController = new ml.puredark.hviewer.ui.compose.SettingsMainHost.Controller(activity);
        return composeController.createView(
                this::showWarpDialog,
                this::showVlessDialog,
                () -> {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                    try {
                        startActivityForResult(intent, RESULT_CHOOSE_DIRECTORY);
                    } catch (ActivityNotFoundException e) {
                        if (getActivity() != null) {
                            Toast.makeText(getActivity(), "未找到系统文件选择器", Toast.LENGTH_SHORT).show();
                        }
                    }
                },
                this::DownloadedImport,
                () -> UpdateManager.checkUpdate(activity),
                () -> {
                    FragmentTransaction transaction = getFragmentManager().beginTransaction();
                    transaction.replace(R.id.setting_content, new LockMethodFragment(activity));
                    transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN);
                    transaction.addToBackStack(null);
                    transaction.commit();
                },
                () -> {
                    FragmentTransaction transaction = getFragmentManager().beginTransaction();
                    transaction.replace(R.id.setting_content, new AboutFragment(activity));
                    transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_OPEN);
                    transaction.addToBackStack(null);
                    transaction.commit();
                }
        );
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        if (composeController != null) {
            composeController.refresh();
        }
    }

    private void refreshWarpPrefs() {
        if (composeController != null) {
            composeController.refresh();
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
                badge.setTextColor(activity.getResources().getColor(R.color.warp_badge_on_text));
                bg.setColor(activity.getResources().getColor(R.color.warp_badge_on_bg));
            } else if (isStarting) {
                badge.setText("连接中");
                badge.setTextColor(activity.getResources().getColor(R.color.warp_badge_on_text));
                bg.setColor(activity.getResources().getColor(R.color.warp_badge_off_bg));
            } else {
                badge.setText("未开启");
                badge.setTextColor(activity.getResources().getColor(R.color.warp_badge_off_text));
                bg.setColor(activity.getResources().getColor(R.color.warp_badge_off_bg));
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

    /** VLESS-only management sheet: status, node selection, import, log. */
    private void showVlessDialog() {
        final VlessManager vless = VlessManager.get(activity);
        float d = activity.getResources().getDisplayMetrics().density;
        boolean isOn = vless.getState() == VlessManager.State.ON;
        boolean isStarting = vless.getState() == VlessManager.State.STARTING;

        android.widget.LinearLayout root = new android.widget.LinearLayout(activity);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (20 * d));
        final Dialog sheet = OpenUiSheet.createFloatingDialog(activity, root);

        android.widget.LinearLayout header = new android.widget.LinearLayout(activity);
        header.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        android.widget.LinearLayout.LayoutParams headerLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = (int) (16 * d);
        header.setLayoutParams(headerLp);
        TextView title = new TextView(activity);
        title.setText("VLESS 加速");
        title.setTextSize(19);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        title.setTextColor(activity.getResources().getColor(R.color.m3e_on_surface));
        header.addView(title);
        TextView badge = new TextView(activity);
        badge.setText(isOn ? "已连接" : isStarting ? "连接中" : "未开启");
        badge.setTextSize(11.5f);
        badge.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        badge.setPadding((int) (10 * d), (int) (3 * d), (int) (10 * d), (int) (3 * d));
        android.graphics.drawable.GradientDrawable badgeBg =
                new android.graphics.drawable.GradientDrawable();
        badgeBg.setCornerRadius(10 * d);
        if (isOn || isStarting) {
            badge.setTextColor(activity.getResources().getColor(R.color.warp_badge_on_text));
            badgeBg.setColor(activity.getResources().getColor(
                    isOn ? R.color.warp_badge_on_bg : R.color.warp_badge_off_bg));
        } else {
            badge.setTextColor(activity.getResources().getColor(R.color.warp_badge_off_text));
            badgeBg.setColor(activity.getResources().getColor(R.color.warp_badge_off_bg));
        }
        badge.setBackground(badgeBg);
        android.widget.LinearLayout.LayoutParams badgeLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.leftMargin = (int) (10 * d);
        header.addView(badge, badgeLp);
        View spacer = new View(activity);
        header.addView(spacer, new android.widget.LinearLayout.LayoutParams(
                0, 1, 1f));
        android.widget.ImageView closeBtn = new android.widget.ImageView(activity);
        closeBtn.setImageResource(R.drawable.ic_m3_close);
        closeBtn.setBackgroundResource(R.drawable.bg_openui_circle_btn);
        closeBtn.setPadding((int) (7 * d), (int) (7 * d), (int) (7 * d), (int) (7 * d));
        closeBtn.setClickable(true);
        closeBtn.setFocusable(true);
        closeBtn.setOnClickListener(v -> sheet.dismiss());
        header.addView(closeBtn, new android.widget.LinearLayout.LayoutParams(
                (int) (32 * d), (int) (32 * d)));
        root.addView(header);

        int nodeCount = vless.nodes().length();
        android.widget.LinearLayout info = new android.widget.LinearLayout(activity);
        info.setOrientation(android.widget.LinearLayout.VERTICAL);
        info.setBackgroundResource(R.drawable.bg_openui_input);
        info.setPadding((int) (16 * d), (int) (13 * d), (int) (16 * d), (int) (13 * d));
        android.widget.LinearLayout.LayoutParams infoLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        infoLp.bottomMargin = (int) (12 * d);
        info.setLayoutParams(infoLp);
        TextView nodeTv = new TextView(activity);
        nodeTv.setText(nodeCount == 0 ? "还没导入节点"
                : "节点  " + vless.selectedName() + "（共 " + nodeCount + "）");
        nodeTv.setTextSize(14);
        nodeTv.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        nodeTv.setTextColor(activity.getResources().getColor(R.color.m3e_on_surface));
        info.addView(nodeTv);
        TextView metaTv = new TextView(activity);
        metaTv.setText(vless.getState() == VlessManager.State.OFF
                ? "未开启 · 在设置卡片上打开开关" : vless.getDetail());
        metaTv.setTextSize(12.5f);
        metaTv.setTextColor(activity.getResources().getColor(R.color.m3e_on_surface_variant));
        android.widget.LinearLayout.LayoutParams metaLp =
                new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = (int) (4 * d);
        info.addView(metaTv, metaLp);
        root.addView(info);

        TextView nodeRow = makeSheetRow("选择节点", "按地区折叠分组，点按切换");
        root.addView((View) nodeRow.getTag());
        ((View) nodeRow.getTag()).setOnClickListener(v -> {
            sheet.dismiss();
            showVlessNodePicker();
        });

        int subCount = vless.getSubUrls().size();
        TextView importRow = makeSheetRow("导入订阅", subCount == 0
                ? "粘贴订阅链接或 vless:// 节点"
                : "已导入 " + subCount + " 个订阅，可继续添加（节点合并）");
        root.addView((View) importRow.getTag());
        ((View) importRow.getTag()).setOnClickListener(v -> {
            sheet.dismiss();
            showVlessImport();
        });

        if (subCount > 0) {
            TextView subsRow = makeSheetRow("订阅管理", "更新或删除单个订阅");
            root.addView((View) subsRow.getTag());
            ((View) subsRow.getTag()).setOnClickListener(v -> {
                sheet.dismiss();
                showVlessSubs();
            });
        }

        TextView logRow = makeSheetRow("查看连接日志", null);
        root.addView((View) logRow.getTag());
        ((View) logRow.getTag()).setOnClickListener(v -> {
            sheet.dismiss();
            onWarpAction(5);
        });

        sheet.show();
    }

    private void showVlessImport() {
        final VlessManager vless = VlessManager.get(activity);
        OpenUiSheet.showInput(activity, "导入 VLESS 订阅",
                "粘贴订阅链接（http 开头，可多行、多个订阅）或 vless:// / trojan:// 节点，新订阅的节点会和已有节点合并",
                "https://…/sub", "", true, "导入",
                text -> {
                    String t = text == null ? "" : text.trim();
                    List<String> urls = new ArrayList<>();
                    for (String line : t.split("\\s+")) {
                        String s = line.trim();
                        if ((s.startsWith("http://") || s.startsWith("https://"))
                                && !urls.contains(s)) urls.add(s);
                    }
                    if (!urls.isEmpty()) {
                        activity.showSnackBar(urls.size() > 1
                                ? "正在拉取 " + urls.size() + " 个订阅…" : "正在拉取订阅…");
                        vless.importSubscriptionUrls(urls, m -> {
                            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                            activity.showSnackBar(m);
                            refreshWarpPrefs();
                        });
                    } else {
                        ioExecutor.execute(() -> {
                            int count = vless.importNodes(t, null);
                            int total = vless.nodes().length();
                            if (activity == null) return;
                            activity.runOnUiThread(() -> {
                                if (activity.isFinishing() || activity.isDestroyed()) return;
                                String snack = count > 0
                                        ? "已导入 " + count + " 个节点（共 " + total + "）"
                                        : (count == 0 ? "节点已存在（共 " + total + "）" : "没解析到节点");
                                activity.showSnackBar(snack);
                                refreshWarpPrefs();
                            });
                        });
                    }
                });
    }

    /** List imported subscriptions; update all, or update/delete one. */
    private void showVlessSubs() {
        final VlessManager vless = VlessManager.get(activity);
        final List<String> urls = vless.getSubUrls();
        if (urls.isEmpty()) {
            activity.showSnackBar("还没导入订阅");
            return;
        }
        ioExecutor.execute(() -> {
            // Single-pass count across all subscriptions via VlessManager.
            final java.util.Map<String, Integer> counts = vless.nodeCountsBySub(urls);
            final CharSequence[] entries = new CharSequence[urls.size() + 1];
            entries[0] = "更新全部订阅（" + urls.size() + " 个）";
            for (int i = 0; i < urls.size(); i++) {
                String u = urls.get(i);
                String host;
                try {
                    host = new java.net.URL(u).getHost();
                } catch (Exception e) {
                    host = "订阅";
                }
                Integer cnt = counts.get(u);
                entries[i + 1] = host + " · " + (cnt != null ? cnt : 0) + " 个节点";
            }
            if (activity == null) return;
            activity.runOnUiThread(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                OpenUiSheet.showOptions(activity, "订阅管理", entries, -1, index -> {
                    if (index == 0) {
                        activity.showSnackBar("正在更新全部订阅…");
                        vless.importSubscriptionUrls(urls, m -> {
                            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                            activity.showSnackBar(m);
                            refreshWarpPrefs();
                        });
                    } else {
                        final String url = urls.get(index - 1);
                        OpenUiSheet.showOptions(activity, entries[index].toString(),
                                new CharSequence[]{"更新这个订阅", "删除这个订阅"}, -1, which -> {
                                    if (which == 0) {
                                        activity.showSnackBar("正在更新订阅…");
                                        vless.importSubscriptionUrl(url, m -> {
                                            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
                                            activity.showSnackBar(m);
                                            refreshWarpPrefs();
                                        });
                                    } else {
                                        OpenUiSheet.showConfirm(activity, "删除订阅",
                                                "这个订阅的节点会一起删掉，其他订阅不受影响。",
                                                "删除", true, () -> {
                                                    ioExecutor.execute(() -> {
                                                        int removed = vless.removeSubscription(url);
                                                        if (activity == null) return;
                                                        activity.runOnUiThread(() -> {
                                                            if (activity.isFinishing() || activity.isDestroyed()) return;
                                                            activity.showSnackBar("已删除订阅（"
                                                                    + removed + " 个节点）");
                                                            refreshWarpPrefs();
                                                        });
                                                    });
                                                });
                                    }
                                });
                    }
                });
            });
        });
    }

    private android.widget.TextView makeSheetRow(String title, String subtitle) {
        float d = activity.getResources().getDisplayMetrics().density;
        android.widget.LinearLayout row = new android.widget.LinearLayout(activity);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_openui_row);
        row.setPadding((int) (16 * d), (int) (12 * d), (int) (14 * d), (int) (12 * d));
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (8 * d);
        row.setLayoutParams(lp);
        android.widget.LinearLayout texts = new android.widget.LinearLayout(activity);
        texts.setOrientation(android.widget.LinearLayout.VERTICAL);
        texts.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = new TextView(activity);
        t.setText(title);
        t.setTextSize(15f);
        t.setTextColor(activity.getResources().getColor(R.color.m3e_on_surface));
        texts.addView(t);
        if (subtitle != null) {
            TextView st = new TextView(activity);
            st.setText(subtitle);
            st.setTextSize(12f);
            st.setTextColor(activity.getResources().getColor(R.color.m3e_on_surface_variant));
            texts.addView(st);
        }
        row.addView(texts);
        row.setClickable(true);
        row.setFocusable(true);
        PreferenceCardHelper.attachPressFeedback(row);
        // stash row in title view tag for caller to add to parent
        t.setTag(row);
        return t;
    }

    /**
     * Node picker: list shows immediately (tap to select, no waiting for
     * speed test), grouped by region parsed from node names (collapsible, only the
     * selected node's region starts expanded); latencies
     * refresh asynchronously in place.
     */
    private void showVlessNodePicker() {
        final VlessManager vless = VlessManager.get(activity);
        final org.json.JSONArray nodes = vless.nodes();
        if (nodes.length() == 0) {
            activity.showSnackBar("还没导入节点，先导入订阅");
            return;
        }
        float d = activity.getResources().getDisplayMetrics().density;
        int onSurface = activity.getResources().getColor(R.color.m3e_on_surface);
        int variant = activity.getResources().getColor(R.color.m3e_on_surface_variant);
        int selectedColor = activity.getResources().getColor(R.color.oi_selected_text);

        // group indices by region, stable region order
        String[] regionOrder = {"香港", "台湾", "日本", "韩国", "新加坡", "美国",
                "英国", "德国", "法国", "荷兰", "加拿大", "澳大利亚", "印度", "俄罗斯", "其他"};
        java.util.Map<String, java.util.List<Integer>> groups =
                new java.util.LinkedHashMap<>();
        for (String r : regionOrder) groups.put(r, new ArrayList<>());
        for (int i = 0; i < nodes.length(); i++) {
            org.json.JSONObject obj = nodes.optJSONObject(i);
            if (obj == null) continue;
            String name = obj.optString("name", "");
            String region = VlessManager.regionOf(name);
            if (!groups.containsKey(region)) groups.put(region, new ArrayList<>());
            groups.get(region).add(i);
        }

        android.widget.LinearLayout root = new android.widget.LinearLayout(activity);
        root.setOrientation(android.widget.LinearLayout.VERTICAL);
        root.setPadding((int) (20 * d), (int) (20 * d), (int) (20 * d), (int) (12 * d));

        android.widget.LinearLayout header = new android.widget.LinearLayout(activity);
        header.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText("选择 VLESS 节点（" + nodes.length() + "）");
        title.setTextSize(19);
        title.setTextColor(onSurface);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                android.graphics.Typeface.NORMAL));
        header.addView(title, new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView pingBtn = new TextView(activity);
        pingBtn.setText("测速");
        pingBtn.setTextSize(14);
        pingBtn.setTextColor(selectedColor);
        pingBtn.setGravity(android.view.Gravity.CENTER);
        pingBtn.setBackgroundResource(R.drawable.bg_openui_row);
        pingBtn.setPadding((int) (16 * d), (int) (8 * d), (int) (16 * d), (int) (8 * d));
        pingBtn.setClickable(true);
        header.addView(pingBtn);
        root.addView(header);

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        android.widget.LinearLayout list = new android.widget.LinearLayout(activity);
        list.setOrientation(android.widget.LinearLayout.VERTICAL);
        list.setPadding(0, (int) (12 * d), 0, (int) (8 * d));
        scroll.addView(list);
        int maxH = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.62f);
        root.addView(scroll, new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, maxH));

        final Dialog dialog = OpenUiSheet.createFloatingDialog(activity, root);
        // -1L = untested, -2L = timed out, >= 0 = latency ms
        final long[] lat = new long[nodes.length()];
        long[] cached = vless.cachedLatencies();
        for (int i = 0; i < lat.length; i++) {
            lat[i] = (i < cached.length) ? cached[i] : -1L;
        }
        final TextView[] latViews = new TextView[nodes.length()];
        final java.util.List<TextView> groupFastest = new ArrayList<>();
        final java.util.List<java.util.List<Integer>> groupIdx = new ArrayList<>();

        // Region groups are collapsible so hundreds of nodes stay
        // scannable: only the group holding the selected node starts
        // expanded, rows are built lazily on first expand.
        final int selectedIdx = vless.selectedIndex();
        int nonEmptyGroups = 0;
        for (java.util.List<Integer> v : groups.values())
            if (!v.isEmpty()) nonEmptyGroups++;
        for (java.util.Map.Entry<String, java.util.List<Integer>> e : groups.entrySet()) {
            final java.util.List<Integer> idxs = e.getValue();
            if (idxs.isEmpty()) continue;
            groupIdx.add(idxs);
            final boolean startExpanded = nonEmptyGroups == 1 || idxs.contains(selectedIdx);
            android.widget.LinearLayout gh = new android.widget.LinearLayout(activity);
            gh.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            gh.setGravity(android.view.Gravity.CENTER_VERTICAL);
            gh.setPadding((int) (4 * d), (int) (14 * d), (int) (4 * d), (int) (6 * d));
            gh.setClickable(true);
            gh.setFocusable(true);
            PreferenceCardHelper.attachPressFeedback(gh);
            final TextView arrow = new TextView(activity);
            arrow.setText(startExpanded ? "\u25be " : "\u25b8 ");
            arrow.setTextSize(13);
            arrow.setTextColor(variant);
            gh.addView(arrow);
            TextView gt = new TextView(activity);
            gt.setText(e.getKey() + "节点 · " + idxs.size());
            gt.setTextSize(13);
            gt.setTextColor(variant);
            gt.setTypeface(android.graphics.Typeface.create("sans-serif-medium",
                    android.graphics.Typeface.NORMAL));
            gh.addView(gt, new android.widget.LinearLayout.LayoutParams(
                    0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView gf = new TextView(activity);
            gf.setTextSize(12);
            gf.setTextColor(variant);
            gh.addView(gf);
            groupFastest.add(gf);
            list.addView(gh);

            final android.widget.LinearLayout rowsBox =
                    new android.widget.LinearLayout(activity);
            rowsBox.setOrientation(android.widget.LinearLayout.VERTICAL);
            list.addView(rowsBox);
            final boolean[] built = {false};
            final Runnable buildRows = () -> {
                if (built[0]) return;
                built[0] = true;
                for (final int idx : idxs) {
                    org.json.JSONObject node = nodes.optJSONObject(idx);
                    if (node == null) continue;
                    boolean selected = idx == selectedIdx;
                    android.widget.LinearLayout row = new android.widget.LinearLayout(activity);
                    row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    row.setBackgroundResource(selected
                            ? R.drawable.bg_openui_row_selected : R.drawable.bg_openui_row);
                    row.setPadding((int) (16 * d), (int) (13 * d), (int) (16 * d), (int) (13 * d));
                    row.setClickable(true);
                    row.setFocusable(true);
                    PreferenceCardHelper.attachPressFeedback(row);
                    TextView nameTv = new TextView(activity);
                    String nm = node.optString("name", "节点" + idx);
                    if (node.optBoolean("reality")) nm += " · REALITY";
                    nameTv.setText(nm);
                    nameTv.setTextSize(15);
                    nameTv.setTextColor(selected ? selectedColor : onSurface);
                    nameTv.setSingleLine(true);
                    nameTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    row.addView(nameTv, new android.widget.LinearLayout.LayoutParams(
                            0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    TextView latTv = new TextView(activity);
                    latTv.setTextSize(13);
                    latTv.setTextColor(variant);
                    long v = idx < lat.length ? lat[idx] : -1L;
                    latTv.setText(v >= 0 ? v + " ms" : (v == -2L ? "超时" : "—"));
                    row.addView(latTv);
                    latViews[idx] = latTv;
                    if (selected) {
                        android.widget.ImageView check = new android.widget.ImageView(activity);
                        check.setImageResource(R.drawable.ic_m3_check);
                        android.widget.LinearLayout.LayoutParams clp =
                                new android.widget.LinearLayout.LayoutParams(
                                        (int) (20 * d), (int) (20 * d));
                        clp.leftMargin = (int) (8 * d);
                        row.addView(check, clp);
                    }
                    row.setOnClickListener(v2 -> {
                        dialog.dismiss();
                        vless.selectNode(idx);
                        if (!vless.isEnabledPref()) vless.setEnabled(true);
                        refreshWarpPrefs();
                    });
                    android.widget.LinearLayout.LayoutParams lp =
                            new android.widget.LinearLayout.LayoutParams(
                                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = (int) (6 * d);
                    rowsBox.addView(row, lp);
                }
            };
            if (startExpanded) buildRows.run();
            else rowsBox.setVisibility(View.GONE);
            gh.setOnClickListener(v -> {
                boolean expand = rowsBox.getVisibility() != View.VISIBLE;
                if (expand) buildRows.run();
                rowsBox.setVisibility(expand ? View.VISIBLE : View.GONE);
                arrow.setText(expand ? "\u25be " : "\u25b8 ");
            });
        }

        final Runnable updateGroupFastest = () -> {
            for (int g = 0; g < groupIdx.size(); g++) {
                long best = Long.MAX_VALUE;
                for (int idx : groupIdx.get(g)) {
                    if (idx < lat.length && lat[idx] >= 0 && lat[idx] < best) best = lat[idx];
                }
                groupFastest.get(g).setText(best == Long.MAX_VALUE ? "" : "最快 " + best + " ms");
            }
        };
        updateGroupFastest.run();

        final boolean[] pinging = {false};
        dialog.setOnDismissListener(d2 -> {
            pinging[0] = false;
            vless.cancelPing();
        });
        final Runnable startPing = () -> {
            if (pinging[0]) return;
            pinging[0] = true;
            pingBtn.setText("测速中…");
            final int[] done = {0};
            vless.pingAll(nodes, (index, ms) -> {
                if (!dialog.isShowing() || activity == null
                        || activity.isFinishing() || activity.isDestroyed()) return;
                if (index < 0 || index >= lat.length) return;
                lat[index] = ms >= 0 ? ms : -2L;
                if (latViews[index] != null) {
                    latViews[index].setText(ms >= 0 ? ms + " ms" : "超时");
                }
                if (++done[0] >= nodes.length()) {
                    pinging[0] = false;
                    pingBtn.setText("测速");
                    updateGroupFastest.run();
                } else if (done[0] % 20 == 0) {
                    updateGroupFastest.run();
                }
            });
        };
        pingBtn.setOnClickListener(v -> startPing.run());
        dialog.show();
        // async latency refresh in background; selection never waits for it
        startPing.run();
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
                            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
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
            ioExecutor.execute(() -> {
                final String log = warp.readLogTail();
                if (activity == null) return;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    OpenUiSheet.showLog(activity, "连接日志（WARP / VLESS）", log, () -> {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                        if (cm != null) cm.setPrimaryClip(
                                android.content.ClipData.newPlainText("warp.log", log));
                        activity.showSnackBar("连接日志已复制");
                    });
                });
            });
        }
    }

    @Override
    public void onDestroyView() {
        if (activity != null) {
            View toolbarTitle = activity.findViewById(R.id.tv_title);
            if (toolbarTitle != null) toolbarTitle.setAlpha(1f);
        }
        if (composeController != null) {
            composeController.destroy();
            composeController = null;
        }
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        ioExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onPause() {
        super.onPause();
        if (activity != null && ml.puredark.hviewer.BuildConfig.HAS_PROXY) {
            WarpManager.get(activity).removeListener(warpListener);
            VlessManager.get(activity).removeListener(vlessListener);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (activity != null && ml.puredark.hviewer.BuildConfig.HAS_PROXY) {
            WarpManager.get(activity).addListener(warpListener);
            VlessManager.get(activity).addListener(vlessListener);
        }
        refreshWarpPrefs();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
            if (requestCode == RESULT_CHOOSE_DIRECTORY) {
                Uri uriTree = data.getData();
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                    try {
                        getActivity().getContentResolver().takePersistableUriPermission(
                                uriTree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                    } catch (SecurityException e) {
                        AppLog.error("SettingFragment", "onActivityResult", e);
                    }
                }
                String path = uriTree.toString();
                SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_DOWNLOAD_PATH, path);
                if (composeController != null) {
                    composeController.refresh(true);
                }
                Toast.makeText(getActivity(), "下载目录已更新", Toast.LENGTH_SHORT).show();
            }
        }
    }

    public void DownloadedImport() {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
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
        dialog.setCancelable(false);
        //设置对话框位置
        WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
        lp.width = DensityUtil.getScreenWidth(activity) - DensityUtil.dp2px(activity, 64);
        dialog.getWindow().setAttributes(lp);
        dialog.show();
        ioExecutor.execute(() -> {
            int resultCount = -1;
            DownloadTaskHolder holder = null;
            try {
                holder = new DownloadTaskHolder(activity);
                resultCount = holder.scanPathForDownloadTask(DownloadManager.getDownloadPath());
            } catch (Throwable ignored) {
            } finally {
                if (holder != null) {
                    try {
                        holder.onDestroy();
                    } catch (Throwable ignored) {
                    }
                }
                final int count = resultCount;
                activity.runOnUiThread(() -> {
                    if (!activity.isFinishing() && !activity.isDestroyed()) {
                        try {
                            if (dialog.isShowing()) dialog.dismiss();
                        } catch (Throwable ignored) {
                        }
                        activity.setSwipeBackEnable(true);
                        activity.setAllowExit(true);
                        if (count > 0)
                            Toast.makeText(mContext, "成功导入" + count + "个已下载图册", Toast.LENGTH_SHORT).show();
                        else if (count == 0)
                            Toast.makeText(mContext, "未发现不在下载管理中的已下载图册", Toast.LENGTH_SHORT).show();
                        else
                            Toast.makeText(mContext, "导入失败", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

}
