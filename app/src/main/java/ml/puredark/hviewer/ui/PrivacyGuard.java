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
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.core.content.ContextCompat;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.helpers.FastBlur;
import ml.puredark.hviewer.ui.activities.LockActivity;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Privacy switches (both default on, toggled in 应用解锁 settings):
 * - 回前台验证: when the whole app went to background and comes back,
 *   LockActivity is shown again on top of the current page.
 * - 后台卡片模糊: a frosted blur overlay (downscaled snapshot of the
 *   page, stack-blurred, light theme tint) is laid over the window when
 *   the app as a whole leaves the foreground (onUserLeaveHint /
 *   onPause) and removed on focus regain / resume. Window-focus loss
 *   alone does NOT cover: the app's own dialogs / popups / the shade
 *   also steal window focus while the activity stays resumed, and
 *   covering then blacks out the page behind our own dialog. Focus
 *   loss is tracked as an "overlay" state instead (see
 *   onWindowFocusChanged) and only escalates to a cover if the
 *   activity actually pauses. On API 33+ the recents screenshot is
 *   DISABLED while this switch is on (setRecentsScreenshotEnabled
 *   (false)): Honor takes the card snapshot during the leaving
 *   transition, before any blur overlay can land, so the card showed
 *   the clear page even with an immediate cover (verified on device
 *   2026-12-30). A blank/theme-color card is the reliable cover; the
 *   blur overlay stays as the fallback for older APIs and the return
 *   transition. Foreground screenshots stay allowed (no FLAG_SECURE).
 */
public final class PrivacyGuard {

    private static int startedCount = 0;
    private static boolean wentBackground = false;
    private static boolean installed = false;
    private static long suppressRelockUntil = 0;
    private static boolean relockInFlight = false;

    // Overlay state tracking: an activity that lost window focus but is
    // still resumed has an in-app overlay on top (our own AlertDialog /
    // PopupWindow / Compose dialog window) or the system shade -- the
    // app as a whole is still in the foreground, so no cover. Only a
    // real pause / user-leave means the app left.
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long OVERLAY_CONFIRM_MS = 450;
    private static final Set<Activity> resumedActivities =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Activity> overlayActivities =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<Activity, Runnable> pendingCoverChecks = new WeakHashMap<>();
    // Cover confirmation: onUserLeaveHint/onPause also fire for in-app
    // navigation (user chose to open another activity of this app), and
    // covering then puts the blur snapshot under the page transition --
    // visible as a one-frame flash around the entering page. So a cover
    // is only applied if no activity of this app is created/resumed
    // within the confirmation window; a real leave (Home/recents/screen
    // off/external app) creates nothing and still gets covered.
    private static final long COVER_CONFIRM_MS = 300;
    private static final Map<Activity, Runnable> pendingCovers = new WeakHashMap<>();
    private static final Set<Activity> taskDescriptionApplied =
            Collections.newSetFromMap(new WeakHashMap<>());

    /**
     * The Google code scanner is an external activity: leaving for it and
     * coming back counts as background->foreground, which would relock over
     * the page the scan result lands on. Suppress one relock cycle.
     */
    public static void suppressNextRelock() {
        suppressRelockUntil = System.currentTimeMillis() + 5 * 60 * 1000;
    }

    public static void clearRelockSuppression() {
        suppressRelockUntil = 0;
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
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || activity.getWindow() == null)
            return;
        // Never FLAG_SECURE: it also blocks foreground screenshots.
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        // Recents screenshot follows the 后台卡片模糊 switch: on ->
        // disabled, so the recents card is blank/theme-colored instead
        // of a clear page snapshot (Honor snapshots during the leaving
        // transition, before the blur overlay lands). Off -> re-enabled.
        // This only affects the recents card; foreground screenshots
        // and recording are unaffected.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!isSecureScreenEnabled(activity));
        }
        // Recents card: without an explicit task description some OEM
        // recents (Honor) fall back to the package name for the title and
        // fill the blanked card white even in dark mode. Pin the label to
        // the app name and the card color to the theme surface, which
        // flips light/dark via values-night. Null icon keeps the
        // launcher icon.
        if (taskDescriptionApplied.add(activity)) {
            activity.setTaskDescription(new ActivityManager.TaskDescription(
                    activity.getString(R.string.app_name),
                    null,
                    ContextCompat.getColor(activity, R.color.m3e_surface)));
        }
    }

    public static void install(Application app) {
        if (installed) return;
        installed = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {
                // A new activity of this app is coming up: the pause that
                // scheduled a cover was in-app navigation, not leaving.
                cancelAllPendingCovers();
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
                cancelAllPendingCovers();
                resumedActivities.add(activity);
                overlayActivities.remove(activity);
                cancelPendingCoverCheck(activity);
                if (activity instanceof LockActivity) {
                    relockInFlight = false;
                    hideBlurOverlay(activity);
                } else if (!relockInFlight) {
                    hideBlurOverlay(activity);
                }
                // Re-apply so toggling the switch takes effect on pages
                // already sitting in the back stack.
                applySecureFlag(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {
                resumedActivities.remove(activity);
                overlayActivities.remove(activity);
                cancelPendingCoverCheck(activity);
                coverForBackground(activity);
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
                        relockInFlight = false;
                        // Whole app is background now (internal navigation
                        // would have started its target already, keeping
                        // startedCount > 0): cover immediately, no
                        // confirmation delay. This is the ONLY immediate
                        // cover path; onUserLeaveHint also fires for
                        // in-app navigation and must stay confirmed.
                        coverNow(activity);
                    }
                }
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
                if (activity instanceof LockActivity) {
                    relockInFlight = false;
                }
                resumedActivities.remove(activity);
                overlayActivities.remove(activity);
                taskDescriptionApplied.remove(activity);
                cancelPendingCoverCheck(activity);
                cancelPendingCover(activity);
            }
        });
    }

    private static final String BLUR_OVERLAY_TAG = "privacy_blur_overlay";

    /**
     * Window-focus tracking (called from BaseActivity). Focus loss
     * while the activity stays resumed means an in-app overlay window
     * took focus -- our own AlertDialog / popup / the shade -- so the
     * app is still foreground as a whole: record the overlay state and
     * do NOT cover (covering here is what blacked out the page behind
     * our own dialogs). A delayed check escalates to a cover only if
     * the activity has actually paused by then; onUserLeaveHint /
     * onActivityPaused cover immediately on a real leave anyway.
     * Focus regain clears the overlay state and uncovers.
     */
    public static void onWindowFocusChanged(Activity activity, boolean hasFocus) {
        if (activity == null) return;
        if (hasFocus) {
            overlayActivities.remove(activity);
            cancelPendingCoverCheck(activity);
            cancelPendingCover(activity);
            uncover(activity);
            return;
        }
        if (!resumedActivities.contains(activity)) {
            // Already pausing/paused, but this may be in-app
            // navigation (e.g. the cover expand handing over to the
            // detail page): covering now puts the blur snapshot on
            // the outgoing window for the frame the entering page
            // swaps in -- the flash right after the expand animation
            // lands. Use the confirmed cover, which a resumed target
            // of this app cancels. A real leave still covers via
            // this confirmed path and immediately at
            // onActivityStopped; the recents card is blanked via
            // setRecentsScreenshotEnabled(false) regardless.
            coverForBackground(activity);
            return;
        }
        overlayActivities.add(activity);
        cancelPendingCoverCheck(activity);
        Runnable check = () -> {
            pendingCoverChecks.remove(activity);
            if (!resumedActivities.contains(activity)) {
                overlayActivities.remove(activity);
                coverForBackground(activity);
            }
            // Still resumed after the grace period: in-app overlay or
            // shade. Stay uncovered; focus regain / pause will resolve.
        };
        pendingCoverChecks.put(activity, check);
        MAIN.postDelayed(check, OVERLAY_CONFIRM_MS);
    }

    private static void cancelPendingCoverCheck(Activity activity) {
        Runnable pending = pendingCoverChecks.remove(activity);
        if (pending != null) MAIN.removeCallbacks(pending);
    }

    /**
     * Immediate cover for a definite leave: only the
     * whole-app-background point in onActivityStopped (startedCount
     * reached 0, so no activity of this app is started -- in-app
     * navigation keeps the count above 0 and never lands here).
     * onUserLeaveHint must NOT call this: Android fires it for
     * user-initiated in-app navigation too (tapping a cover starts
     * the detail activity), and covering there flashed the blur
     * overlay at the cover-expand handover frame. It goes through
     * the confirmed coverForBackground instead. The recents card
     * does not depend on overlay timing on API 33+ (screenshot
     * disabled, see applySecureFlag); this overlay is the fallback
     * for older APIs and the return transition.
     */
    public static void coverNow(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (activity.getClass().getName().contains("GmsBarcodeScanningDelegateActivity")) {
            return;
        }
        if (!isSecureScreenEnabled(activity)) return;
        cancelPendingCover(activity);
        showBlurOverlay(activity);
        ml.puredark.hviewer.helpers.AppLog.append("PrivacyGuard",
                "cover applied immediately for " + activity.getClass().getSimpleName());
    }

    /**
     * Confirmed cover: called from onUserLeaveHint, onActivityPaused
     * and focus-loss-while-pausing -- all of which also fire for
     * in-app navigation -- so the cover is only applied after
     * COVER_CONFIRM_MS if no activity of this app was created/resumed
     * meanwhile (an internal target cancels it via
     * cancelAllPendingCovers; covering there flashed the blur overlay
     * at the entering page's handover frame). A real leave creates
     * nothing, so the cover still lands as the app settles in the
     * background, and onActivityStopped covers immediately at the
     * whole-app-background point. On API 33+ the recents card itself
     * is blanked via setRecentsScreenshotEnabled(false) (see
     * applySecureFlag); this overlay covers older APIs and the
     * return transition.
     */
    public static void coverForBackground(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        // The ML Kit delegate activity is a transparent trampoline to
        // the Play services scanner; an opaque blur cover on its window
        // can sit over the scanner UI. Never cover it.
        if (activity.getClass().getName().contains("GmsBarcodeScanningDelegateActivity")) {
            return;
        }
        if (!isSecureScreenEnabled(activity)) return;
        if (pendingCovers.containsKey(activity)) return;
        Runnable cover = () -> {
            pendingCovers.remove(activity);
            // Something of ours is in the foreground again (internal
            // navigation target or the user came straight back).
            if (!resumedActivities.isEmpty()) return;
            showBlurOverlay(activity);
            ml.puredark.hviewer.helpers.AppLog.append("PrivacyGuard",
                    "cover applied (confirmed) for " + activity.getClass().getSimpleName());
        };
        pendingCovers.put(activity, cover);
        MAIN.postDelayed(cover, COVER_CONFIRM_MS);
    }

    private static void cancelPendingCover(Activity activity) {
        Runnable pending = pendingCovers.remove(activity);
        if (pending != null) MAIN.removeCallbacks(pending);
    }

    private static void cancelAllPendingCovers() {
        for (Runnable pending : pendingCovers.values()) {
            MAIN.removeCallbacks(pending);
        }
        pendingCovers.clear();
    }

    /** Remove the blur cover (window focus regained / resumed). */
    public static void uncover(Activity activity) {
        if (activity != null && (!relockInFlight || activity instanceof LockActivity)) {
            hideBlurOverlay(activity);
        }
    }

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
            if (activity == null || activity.isFinishing() || activity.isDestroyed() || activity.getWindow() == null)
                return;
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
                int smallW = Math.max(1, width / 10);
                int smallH = Math.max(1, height / 10);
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
                tint.setBackgroundColor(Color.argb(72,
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
            // Measure/layout synchronously so the very next traversal
            // during the leaving transition already draws the cover
            // instead of scheduling it after the window freezes.
            overlay.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            overlay.layout(0, 0, width, height);
            // Force a traversal + frame commit ASAP so the blurred
            // cover is in the composited surface before the system
            // takes the recents snapshot.
            decor.requestLayout();
            decor.invalidate();
            overlay.invalidate();
            decor.postInvalidateOnAnimation();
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
        relockInFlight = true;
        Intent intent = new Intent(activity, LockActivity.class);
        intent.putExtra(LockActivity.EXTRA_RELOCK, true);
        activity.startActivity(intent);
    }
}
