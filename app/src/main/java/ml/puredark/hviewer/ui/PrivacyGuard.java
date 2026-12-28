package ml.puredark.hviewer.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;

import ml.puredark.hviewer.ui.activities.LockActivity;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Privacy switches (both default on, toggled in 应用解锁 settings):
 * - 回前台验证: when the whole app went to background and comes back,
 *   LockActivity is shown again on top of the current page.
 * - 后台卡片模糊: setRecentsScreenshotEnabled(false) (API 33+), so the
 *   recents card is blank/blurred while foreground screenshots and
 *   recording stay allowed (FLAG_SECURE would block those too).
 */
public final class PrivacyGuard {

    private static int startedCount = 0;
    private static boolean wentBackground = false;
    private static boolean installed = false;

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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.setRecentsScreenshotEnabled(!isSecureScreenEnabled(activity));
        }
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
                // Re-apply so toggling the switch takes effect on pages
                // already sitting in the back stack.
                applySecureFlag(activity);
            }

            @Override
            public void onActivityPaused(Activity activity) {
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

    private static void maybeRelock(Activity activity) {
        if (activity instanceof LockActivity) return;
        if (!isRelockEnabled(activity)) return;
        if (!LockActivity.isSetLockMethod(activity)) return;
        Intent intent = new Intent(activity, LockActivity.class);
        intent.putExtra(LockActivity.EXTRA_RELOCK, true);
        activity.startActivity(intent);
    }
}
