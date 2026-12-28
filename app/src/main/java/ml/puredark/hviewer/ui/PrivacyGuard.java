package ml.puredark.hviewer.ui;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.helpers.FastBlur;
import ml.puredark.hviewer.ui.activities.LockActivity;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Privacy switches (both default on, toggled in 应用解锁 settings):
 * - 回前台验证: when the whole app went to background and comes back,
 *   LockActivity is shown again on top of the current page.
 * - 后台卡片模糊: on pause a blurred snapshot of the current page (plus a
 *   theme-surface tint) is laid over the window, so the recents card
 *   shows a frosted blur instead of the content; removed on resume, so
 *   foreground screenshots and recording stay allowed (FLAG_SECURE or
 *   setRecentsScreenshotEnabled(false) would blank the card instead).
 */
public final class PrivacyGuard {

    private static int startedCount = 0;
    private static boolean wentBackground = false;
    private static boolean installed = false;
    private static long suppressRelockUntil = 0;

    /**
     * The Google code scanner is an external activity: leaving for it and
     * coming back counts as background->foreground, which would relock over
     * the page the scan result lands on. Suppress one relock cycle.
     */
    public static void suppressNextRelock() {
        suppressRelockUntil = System.currentTimeMillis() + 5 * 60 * 1000;
    }

    private PrivacyGuard() {
    }

    public static boolean isRelockEnabled(Context context) {
        return !Boolean.FALSE.equals(
                SharedPreferencesUtil.getData(context, LockMethodFragment.KEY_PREF_RELOCK_ON_RETURN, true));
    }

    public static boolean isSecureScreenEnabled(Context context) {
        return !Boolean.FALSE.equals(
                SharedPreferencesUtil.getData(context, LockMethodFragment.KEY_PREF_SECURE_SCREEN, true));
    }

    public static void applySecureFlag(Activity activity) {
        if (activity == null || activity.getWindow() == null) return;
        // Never FLAG_SECURE: it also blocks foreground screenshots.
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        // Recents screenshot stays enabled: the blur overlay added on
        // pause is what the card captures. Disabling it would blank the
        // card (solid white/dark) instead of showing the blur.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(true);
        }
        // Recents card: without an explicit task description some OEM
        // recents (Honor) fall back to the package name for the title and
        // fill the blanked card white even in dark mode. Pin the label to
        // the app name and the card color to the theme surface, which
        // flips light/dark via values-night. Null icon keeps the
        // launcher icon.
        activity.setTaskDescription(new ActivityManager.TaskDescription(
                activity.getString(R.string.app_name),
                null,
                ContextCompat.getColor(activity, R.color.m3e_surface)));
    }

    public static void install(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                applySecureFlag(activity);
            }

            @Override
            public void onActivityStarted(Activity activity) {
                startedCount++;
                if (wentBackground) {
                    wentBackground = false;
                    maybeRelock(activity);
                }
            }

            @Override
            public void onActivityResumed(Activity activity) {
                hideBlurOverlay(activity);
                // Re-apply so toggling the switch takes effect on pages
                // already sitting in the back stack.
                applySecureFlag(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {
                // The ML Kit delegate activity is a transparent trampoline
                // to the Play services scanner; an opaque blur cover on its
                // window can sit over the scanner UI. Never cover it.
                if (activity.getClass().getName().contains("GmsBarcodeScanningDelegateActivity")) {
                    return;
                }
                // Cover before the system snapshots the task for recents.
                if (isSecureScreenEnabled(activity)) {
                    showBlurOverlay(activity);
                }
            }

            @Override
            public void onActivityStopped(Activity activity) {
                startedCount--;
                if (startedCount <= 0) {
                    startedCount = 0;
                    // Rotation / theme change recreates the activity; that
                    // is not leaving the app.
                    if (!activity.isChangingConfigurations()) {
                        wentBackground = true;
                    }
                }
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });
    }

    private static final String BLUR_OVERLAY_TAG = "privacy_blur_overlay";

    /**
     * Frosted-glass cover for the recents card: snapshot the decor view
     * at 1/8 scale, stack-blur it, stretch it back over the whole window
     * with a theme-surface tint on top (dark tint in dark mode, light in
     * light mode) so nothing stays readable even where the snapshot is
     * partial (video/WebView surfaces). Falls back to a solid surface
     * cover if the snapshot cannot be taken.
     */
    private static void showBlurOverlay(Activity activity) {
        try {
            if (activity.getWindow() == null) return;
            View decor = activity.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            if (decor.findViewWithTag(BLUR_OVERLAY_TAG) != null) return;
            int width = decor.getWidth();
            int height = decor.getHeight();
            if (width <= 0 || height <= 0) return;

            int surface = ContextCompat.getColor(activity, R.color.m3e_surface);

            FrameLayout overlay = new FrameLayout(activity);
            overlay.setTag(BLUR_OVERLAY_TAG);
            // Opaque base first: even a failed/partial snapshot must not
            // let the real page show through.
            overlay.setBackgroundColor(surface);

            Bitmap blurred = null;
            try {
                int smallW = Math.max(1, width / 8);
                int smallH = Math.max(1, height / 8);
                Bitmap snapshot = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(snapshot);
                canvas.scale((float) smallW / width, (float) smallH / height);
                decor.draw(canvas);
                blurred = FastBlur.doBlur(snapshot, 25, true);
            } catch (Throwable ignored) {
                blurred = null;
            }
            if (blurred != null) {
                ImageView image = new ImageView(activity);
                image.setImageBitmap(blurred);
                image.setScaleType(ImageView.ScaleType.FIT_XY);
                overlay.addView(image, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                // Frosted tint over the blur, following the theme surface.
                View tint = new View(activity);
                tint.setBackgroundColor(Color.argb(140,
                        Color.red(surface), Color.green(surface), Color.blue(surface)));
                overlay.addView(tint, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
            // Eat touches while covered (e.g. during the return
            // transition before onResume removes it).
            overlay.setClickable(true);
            ((ViewGroup) decor).addView(overlay, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Throwable ignored) {
            // Never let the privacy cover crash the app.
        }
    }

    private static void hideBlurOverlay(Activity activity) {
        try {
            if (activity.getWindow() == null) return;
            View decor = activity.getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            View overlay = decor.findViewWithTag(BLUR_OVERLAY_TAG);
            if (overlay != null) {
                ((ViewGroup) decor).removeView(overlay);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void maybeRelock(Activity activity) {
        if (activity instanceof LockActivity) return;
        if (System.currentTimeMillis() < suppressRelockUntil) {
            suppressRelockUntil = 0;
            return;
        }
        if (!isRelockEnabled(activity)) return;
        if (!LockActivity.isSetLockMethod(activity)) return;
        Intent intent = new Intent(activity, LockActivity.class);
        intent.putExtra(LockActivity.EXTRA_RELOCK, true);
        activity.startActivity(intent);
    }
}
