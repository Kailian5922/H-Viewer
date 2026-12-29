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
import androidx.annotation.NonNull;
import androidx.documentfile.provider.DocumentFile;
import androidx.core.util.Pair;
import androidx.appcompat.app.AlertDialog;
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
import ml.puredark.hviewer.ui.customs.HeroPageIndicatorView;
import ml.puredark.hviewer.ui.activities.PrivacyActivity;
import ml.puredark.hviewer.ui.preferences.LongClickPreference;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;
import ml.puredark.hviewer.utils.DensityUtil;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.vless.VlessManager;
import ml.puredark.hviewer.warp.WarpManager;

import static android.app.Activity.RESULT_OK;
import static ml.puredark.hviewer.HViewerApplication.mContext;

/**
 * Created by PureDark on 2016/9/25.
 */
public class SettingFragment extends PreferenceFragment
        implements Preference.OnPreferenceChangeListener, DirectoryChooserFragment.OnFragmentInteractionListener {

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
    private final VlessManager.Listener vlessListener = (state, detail) -> refreshWarpPrefs();

    private String proxyMode() {
        return activity.getSharedPreferences("vless_nodes", android.content.Context.MODE_PRIVATE)
                .getString(VlessManager.KEY_MODE, "warp");
    }

    //是否已打开路径选择器
    private boolean opened = false;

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
        String downloadPath = DownloadManager.getDownloadPath();
        final DirectoryChooserConfig config = DirectoryChooserConfig.builder()
                .initialDirectory((downloadPath != null && downloadPath.startsWith("/")) ? downloadPath : DownloadManager.DEFAULT_PATH)
                .newDirectoryName("download")
                .allowNewDirectoryNameModification(true)
                .build();
        mDialog = DirectoryChooserFragment.newInstance(config);
        mDialog.setTargetFragment(this, 0);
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
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                        try {
                            startActivityForResult(intent, RESULT_CHOOSE_DIRECTORY);
                        } catch (ActivityNotFoundException e) {
                            mDialog.show(getFragmentManager(), null);
                        }
                    } else {
                        mDialog.show(getFragmentManager(), null);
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

    private View warpHeroCard;
    private View warpHeroIconBg;
    private android.widget.ImageView warpHeroIcon;
    private TextView warpHeroTitle;
    private TextView warpHeroStatus;
    private android.widget.Switch warpHeroSwitch;
    private boolean updatingHeroSwitch = false;
    private HeroPageIndicatorView heroIndicator;
    private boolean heroIndicatorSynced = false;
    private String heroPage = null;
    private boolean heroAnimating = false;
    private boolean heroGestureActive = false;
    private boolean heroRefreshDeferred = false;
    private static final String[] HERO_PAGES = {"warp", "vless"};

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        if (composeController != null) {
            composeController.refresh();
        }
    }

    private void unusedLegacyOnActivityCreated() {
        heroIndicatorSynced = false;
        if (heroPage == null) {
            heroPage = VlessManager.get(activity).isEnabledPref() ? "vless"
                    : WarpManager.get(activity).isEnabledPref() ? "warp"
                    : "vless".equals(proxyMode()) ? "vless" : "warp";
        }
        if (warpHeroCard != null) {
            warpHeroCard.setOnClickListener(v -> {
                if ("vless".equals(heroPage)) showVlessDialog();
                else showWarpDialog();
            });
            attachHeroSwipe(warpHeroCard);
        }
        if (warpHeroSwitch != null) {
            warpHeroSwitch.setOnCheckedChangeListener((btn, isChecked) -> {
                if (updatingHeroSwitch || activity == null) return;
                if ("vless".equals(heroPage)) {
                    VlessManager.get(activity).setEnabled(isChecked);
                } else {
                    WarpManager.get(activity).setEnabled(isChecked);
                }
                refreshWarpPrefs();
            });
        }
        PreferenceCardHelper.bindScrollTitleFade(this, "设置");
        refreshWarpPrefs();
    }

    /**
     * Horizontal swipe on the hero card toggles WARP <-> VLESS.
     * The card consumes the whole gesture itself (DOWN included) and blocks
     * parent interception up front: returning false on DOWN let the
     * ListView/DrawerLayout parents steal the move stream, which made the
     * card unswipeable on device. A tap (no swipe) is replayed as a click
     * on UP. Touches on the switch are consumed by the switch itself.
     */
    private void attachHeroSwipe(final View card) {
        final float density = activity.getResources().getDisplayMetrics().density;
        final float slop = 6 * density;
        final float[] down = new float[2];
        final float[] baseTx = new float[1];
        final boolean[] swiping = {false};
        final float[] dotBasePos = {0f};
        final android.view.VelocityTracker[] tracker = new android.view.VelocityTracker[1];
        card.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN: {
                    if (heroAnimating) return true;
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    swiping[0] = false;
                    // Grabbing a card that is still settling back: keep its
                    // current offset as the origin so it does not jump.
                    v.animate().cancel();
                    baseTx[0] = v.getTranslationX();
                    if (tracker[0] != null) tracker[0].recycle();
                    tracker[0] = android.view.VelocityTracker.obtain();
                    tracker[0].addMovement(event);
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (Math.abs(baseTx[0]) < 1f) {
                        v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                                .start();
                    }
                    return true;
                }
                case android.view.MotionEvent.ACTION_MOVE: {
                    if (tracker[0] != null) tracker[0].addMovement(event);
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    if (!swiping[0] && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        swiping[0] = true;
                        heroGestureActive = true;
                        v.animate().cancel();
                        // Finger takes the dots over from wherever a
                        // settle/switch animation had left them, so
                        // grabbing mid-animation does not jump.
                        if (heroIndicator != null) {
                            dotBasePos[0] = heroIndicator.getPosition();
                            heroIndicator.cancelAnimation();
                        }
                    }
                    if (swiping[0]) {
                        // 1:1 follow, rubber-banding past 45% of the width.
                        float w = Math.max(1, v.getWidth());
                        float tx = baseTx[0] + dx;
                        float limit = w * 0.45f;
                        if (Math.abs(tx) > limit) {
                            tx = Math.signum(tx) * (limit + (Math.abs(tx) - limit) * 0.35f);
                        }
                        float progress = Math.min(1f, Math.abs(tx) / (w * 0.55f));
                        v.setTranslationX(tx);
                        v.setAlpha(1f - 0.45f * progress);
                        float scale = 1f - 0.035f * progress;
                        v.setScaleX(scale);
                        v.setScaleY(scale);
                        // Dots morph toward the other page as you drag.
                        // Exponential approach: ~2/3 morphed at the 20%
                        // commit threshold, still creeping (never frozen
                        // at a hard clamp) as the drag continues, and
                        // continuous if the finger reverses direction.
                        if (heroIndicator != null) {
                            float target = 1 - heroPageIndex();
                            float mix = 1f - (float) Math.exp(-Math.abs(tx) / (w * 0.18f));
                            heroIndicator.setPosition(
                                    dotBasePos[0] + (target - dotBasePos[0]) * mix);
                        }
                    }
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP: {
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    float velocity = 0f;
                    if (tracker[0] != null) {
                        tracker[0].addMovement(event);
                        tracker[0].computeCurrentVelocity(1000);
                        velocity = tracker[0].getXVelocity();
                        tracker[0].recycle();
                        tracker[0] = null;
                    }
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (swiping[0]) {
                        swiping[0] = false;
                        float w = Math.max(1, v.getWidth());
                        float tx = v.getTranslationX();
                        // Commit on distance, or on a fling in the drag direction.
                        boolean fling = Math.abs(velocity) > 650 * density
                                && Math.signum(velocity) == Math.signum(tx)
                                && Math.abs(tx) > 24 * density;
                        if ((Math.abs(tx) >= w * 0.2f || fling) && !heroAnimating) {
                            int dir = tx < 0 ? 1 : -1; // swipe left = next page
                            int idx = heroPageIndex();
                            String next = HERO_PAGES[(idx + dir + HERO_PAGES.length) % HERO_PAGES.length];
                            animateHeroSwitch(next, dir, velocity);
                        } else {
                            settleHeroCardBack(v);
                        }
                    } else {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(220)
                                .setInterpolator(new android.view.animation.OvershootInterpolator(1.0f))
                                .start();
                        if (Math.abs(dx) < slop && Math.abs(dy) < slop) {
                            v.performClick();
                        }
                    }
                    return true;
                }
                case android.view.MotionEvent.ACTION_CANCEL: {
                    if (tracker[0] != null) {
                        tracker[0].recycle();
                        tracker[0] = null;
                    }
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (swiping[0]) {
                        swiping[0] = false;
                        settleHeroCardBack(v);
                    } else {
                        v.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f)
                                .setDuration(200).start();
                    }
                    return true;
                }
                default:
                    return true;
            }
        });
    }

    /** Spring the card back to rest after an uncommitted drag. */
    private void settleHeroCardBack(final View card) {
        heroGestureActive = false;
        // Same duration/overshoot as the card springing back, so the
        // dots land exactly when the card does.
        if (heroIndicator != null) {
            heroIndicator.animateTo(heroPageIndex(), 300,
                    new android.view.animation.OvershootInterpolator(0.8f));
        }
        card.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(300)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.8f))
                .withEndAction(() -> {
                    if (heroRefreshDeferred) {
                        heroRefreshDeferred = false;
                        refreshWarpPrefs();
                    }
                })
                .start();
    }

    /**
     * Keep the dots on the shown page when refresh comes from outside a
     * gesture (state listeners, node picker enabling a mode). First sync
     * is instant so entering settings does not play a fake switch; later
     * external page changes morph over 260ms. During a drag/switch the
     * gesture code owns the dots and this is a no-op.
     */
    private void syncHeroIndicator() {
        if (heroIndicator == null || heroGestureActive) return;
        float target = heroPageIndex();
        // Already morphing to this page (switch/settle owns it): leave it.
        // Morphing to the other page but the page changed again: retarget
        // from the current position instead of landing on the wrong dot.
        if (heroIndicator.isAnimating()
                && heroIndicator.getTargetPosition() == target) return;
        if (!heroIndicatorSynced) {
            heroIndicatorSynced = true;
            heroIndicator.setPosition(target);
        } else if (Math.abs(heroIndicator.getPosition() - target) > 0.001f) {
            heroIndicator.animateTo(target, 260,
                    new android.view.animation.OvershootInterpolator(0.6f));
        }
    }

    private int heroPageIndex() {
        for (int i = 0; i < HERO_PAGES.length; i++) {
            if (HERO_PAGES[i].equals(heroPage)) return i;
        }
        return 0;
    }

    private void animateHeroSwitch(final String next, final int dir, float velocity) {
        final View card = warpHeroCard;
        if (card == null) {
            heroGestureActive = false;
            switchHeroPage(next, dir);
            return;
        }
        heroAnimating = true;
        float w = Math.max(1, card.getWidth());
        // Exit continues from wherever the finger left the card, speeding
        // with the fling velocity; content only swaps once fully faded,
        // so there is no visible jump.
        float exitTx = -dir * w * 0.92f;
        float remaining = Math.abs(exitTx - card.getTranslationX());
        float speed = Math.max(Math.abs(velocity), w * 2.4f);
        long exitDuration = Math.max(130, Math.min(250,
                (long) (remaining / speed * 1000f)));
        int targetIdx = (heroPageIndex() + dir + HERO_PAGES.length) % HERO_PAGES.length;
        // Morph across the exit + card entry, landing with the card's
        // overshoot so pill and card settle together.
        if (heroIndicator != null) {
            heroIndicator.animateTo(targetIdx, exitDuration + 320,
                    new android.view.animation.OvershootInterpolator(0.65f));
        }
        card.animate().cancel();
        card.animate().translationX(exitTx).alpha(0f).scaleX(0.955f).scaleY(0.955f)
                .setDuration(exitDuration)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.3f))
                .withEndAction(() -> {
                    heroGestureActive = false;
                    heroRefreshDeferred = false;
                    switchHeroPage(next, dir);
                    // Enter from the opposite side, slightly small, and
                    // settle with a soft overshoot (open-ui spring feel).
                    card.setTranslationX(dir * w * 0.38f);
                    card.setAlpha(0f);
                    card.setScaleX(0.965f);
                    card.setScaleY(0.965f);
                    card.animate().translationX(0).alpha(1f).scaleX(1f).scaleY(1f)
                            .setDuration(360)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(0.65f))
                            .withEndAction(() -> {
                                heroAnimating = false;
                                card.setTranslationX(0);
                                card.setAlpha(1f);
                                card.setScaleX(1f);
                                card.setScaleY(1f);
                                if (heroRefreshDeferred) {
                                    heroRefreshDeferred = false;
                                    refreshWarpPrefs();
                                }
                            })
                            .start();
                }).start();
    }

    /**
     * Show a card page. If a mode was on, the newly shown mode takes over
     * (managers are mutually exclusive); if both were off, swiping only
     * changes the shown card and stays off until the switch is flipped.
     */
    private void switchHeroPage(String page, int dir) {
        boolean wasOn = WarpManager.get(activity).isEnabledPref()
                || VlessManager.get(activity).isEnabledPref();
        heroPage = page;
        if (wasOn) {
            if ("vless".equals(page)) {
                VlessManager.get(activity).setEnabled(true);
            } else {
                WarpManager.get(activity).setEnabled(true);
            }
        }
        refreshWarpPrefs();
    }

    private void refreshWarpPrefs() {
        if (composeController != null) {
            composeController.refresh();
            return;
        }
        if (heroGestureActive) {
            heroRefreshDeferred = true;
            return;
        }
        if (getPreferenceManager() == null || activity == null) return;
        WarpManager warp = WarpManager.get(activity);
        VlessManager vless = VlessManager.get(activity);
        // Follow whoever is actually on (e.g. node picker enabling VLESS),
        // but keep the shown page when both are off so the switch can be
        // flipped back on from the same page.
        if (vless.isEnabledPref()) heroPage = "vless";
        else if (warp.isEnabledPref()) heroPage = "warp";
        else if (!"vless".equals(heroPage) && !"warp".equals(heroPage)) {
            heroPage = "vless".equals(proxyMode()) ? "vless" : "warp";
        }
        boolean vlessMode = "vless".equals(heroPage);
        boolean enabled = vlessMode ? vless.isEnabledPref() : warp.isEnabledPref();
        boolean active = vlessMode
                ? (vless.getState() == VlessManager.State.ON
                        || vless.getState() == VlessManager.State.STARTING)
                : (warp.getState() == WarpManager.State.ON
                        || warp.getState() == WarpManager.State.STARTING);
        if (warpHeroTitle != null) {
            warpHeroTitle.setText(vlessMode ? "VLESS 加速" : "WARP 加速");
        }
        syncHeroIndicator();

        if (warpHeroCard != null) {
            warpHeroCard.setBackgroundResource(active ? R.drawable.bg_m3e_hero_on : R.drawable.bg_m3e_hero_off);
        }
        if (warpHeroIconBg != null && warpHeroIcon != null) {
            float d = activity.getResources().getDisplayMetrics().density;
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            bg.setCornerRadius(14 * d);
            bg.setColor(active ? 0x2EFFFFFF : activity.getResources().getColor(R.color.warp_icon_bg_off));
            warpHeroIconBg.setBackground(bg);
            warpHeroIcon.setColorFilter(active ? 0xFFFFFFFF : activity.getResources().getColor(R.color.warp_icon_tint_off),
                    android.graphics.PorterDuff.Mode.SRC_IN);
        }
        if (warpHeroTitle != null) {
            warpHeroTitle.setTextColor(active ? 0xFFFFFFFF : ml.puredark.hviewer.HViewerApplication.mContext.getResources().getColor(R.color.m3e_on_surface));
        }
        if (warpHeroStatus != null) {
            warpHeroStatus.setTextColor(active ? 0xE6FFFFFF : activity.getResources().getColor(R.color.m3e_on_surface_variant));
            String detail = warp.getDetail();
            if (vlessMode) {
                warpHeroStatus.setText(vless.getState() == VlessManager.State.OFF
                        ? "未开启 · 点按管理节点与订阅" : vless.getDetail());
            } else if (warp.getState() == WarpManager.State.ON) {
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

        TextView nodeRow = makeSheetRow("选择节点", "按地区分组，点按切换");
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
                                activity.showSnackBar(count > 0
                                        ? "已导入 " + count + " 个节点（共 " + total + "）"
                                        : "没解析到节点");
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
            org.json.JSONArray allNodes = vless.nodes();
            java.util.Map<String, Integer> countMap = new java.util.HashMap<>();
            for (int i = 0; i < allNodes.length(); i++) {
                org.json.JSONObject n = allNodes.optJSONObject(i);
                if (n == null) continue;
                String sub = n.optString("sub", "");
                if (!sub.isEmpty()) {
                    Integer c = countMap.get(sub);
                    countMap.put(sub, c == null ? 1 : c + 1);
                }
            }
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
                Integer cnt = countMap.get(u);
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
                                                    int removed = vless.removeSubscription(url);
                                                    activity.showSnackBar("已删除订阅（"
                                                            + removed + " 个节点）");
                                                    refreshWarpPrefs();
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
     * speed test), grouped by region parsed from node names; latencies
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
            String name = nodes.optJSONObject(i).optString("name", "");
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
        final long[] lat = vless.cachedLatencies();
        final TextView[] latViews = new TextView[nodes.length()];
        final java.util.List<TextView> groupFastest = new ArrayList<>();
        final java.util.List<java.util.List<Integer>> groupIdx = new ArrayList<>();

        int gi = 0;
        for (java.util.Map.Entry<String, java.util.List<Integer>> e : groups.entrySet()) {
            if (e.getValue().isEmpty()) { gi++; continue; }
            groupIdx.add(e.getValue());
            android.widget.LinearLayout gh = new android.widget.LinearLayout(activity);
            gh.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            gh.setGravity(android.view.Gravity.CENTER_VERTICAL);
            gh.setPadding((int) (4 * d), (int) (14 * d), (int) (4 * d), (int) (6 * d));
            TextView gt = new TextView(activity);
            gt.setText(e.getKey() + "节点 · " + e.getValue().size());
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

            for (final int idx : e.getValue()) {
                org.json.JSONObject node = nodes.optJSONObject(idx);
                boolean selected = idx == vless.selectedIndex();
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
                latTv.setText(lat[idx] >= 0 ? lat[idx] + " ms" : "—");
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
                row.setOnClickListener(v -> {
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
                list.addView(row, lp);
            }
            gi++;
        }

        final Runnable updateGroupFastest = () -> {
            for (int g = 0; g < groupIdx.size(); g++) {

                long best = Long.MAX_VALUE;
                for (int idx : groupIdx.get(g)) {
                    if (lat[idx] >= 0 && lat[idx] < best) best = lat[idx];
                }
                groupFastest.get(g).setText(best == Long.MAX_VALUE ? "" : "最快 " + best + " ms");
            }
        };
        updateGroupFastest.run();

        final boolean[] pinging = {false};
        final Runnable startPing = () -> {
            if (pinging[0]) return;
            pinging[0] = true;
            pingBtn.setText("测速中…");
            final int[] done = {0};
            vless.pingAll((index, ms) -> {
                if (!dialog.isShowing() || activity == null
                        || activity.isFinishing() || activity.isDestroyed()) return;
                lat[index] = ms;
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
        opened = true;
        if (activity != null) {
            WarpManager.get(activity).removeListener(warpListener);
            VlessManager.get(activity).removeListener(vlessListener);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        opened = false;
        if (activity != null) {
            WarpManager.get(activity).addListener(warpListener);
            VlessManager.get(activity).addListener(vlessListener);
        }
        refreshWarpPrefs();
    }

    @Override
    public void onSelectDirectory(@NonNull String path) {
        if (getActivity() != null) {
            SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_DOWNLOAD_PATH, Uri.encode(path));
        }
        if (composeController != null) {
            composeController.refresh(true);
        }
        if (mDialog != null && mDialog.isAdded()) {
            mDialog.dismiss();
        }
    }

    @Override
    public void onCancelChooser() {
        if (mDialog != null && mDialog.isAdded()) {
            mDialog.dismiss();
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        if (preference.getKey().equals(KEY_PREF_VIEW_DIRECTION)) {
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
        if (resultCode == RESULT_OK && data != null && data.getData() != null) {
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
