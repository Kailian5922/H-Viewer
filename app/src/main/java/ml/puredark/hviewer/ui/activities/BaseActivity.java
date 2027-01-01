package ml.puredark.hviewer.ui.activities;

import android.annotation.TargetApi;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.RequiresApi;
import com.google.android.material.appbar.AppBarLayout;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import com.google.android.material.snackbar.Snackbar;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.graphics.drawable.DrawerArrowDrawable;
import androidx.appcompat.widget.Toolbar;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

import android.animation.Animator;
import com.umeng.analytics.MobclickAgent;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.download.DownloadService;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.libraries.swipeback.dispatchactivity.SwipeBackActivity;
import ml.puredark.hviewer.ui.PrivacyGuard;
import ml.puredark.hviewer.ui.customs.AnimationOnActivity;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.helpers.AppLog;

/**
 * Created by PureDark on 2016/8/13.
 */

public class BaseActivity extends SwipeBackActivity implements AppBarLayout.OnOffsetChangedListener {

    protected boolean isCategoryEnable = false;
    protected boolean isStatusBarEnabled = true;
    protected boolean isDoubleBackExitEnabled = false;
    private DrawerArrowDrawable btnReturnIcon;
    private View container;
    private DrawerLayout drawerLayout;
    private ImageView btnReturn;
    private AppBarLayout appBar;
    private DownloadReceiver receiver;
    private boolean receiverRegistered = false;
    private final Handler baseHandler = new Handler(Looper.getMainLooper());
    private final Runnable resetBackCountRunnable = () -> backCount = 0;
    //按下返回键次数
    private int backCount = 0;

    //是否动画中
    private boolean animating = false;

    //允许退出当前Activity
    private boolean allowExit = true;

    //是否开始页面统计
    private boolean analyze = true;
    private int lastOffset;

    // Thin shadow line on the entering/exiting page's left edge during
    // the push transition (window animations cannot draw one). Shown
    // while the page slides in, faded out once it lands, shown again
    // in finish() so the pop-out carries it too.
    private View pushEdgeShadow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // targetSdk 36 enables predictive back by default: the system
        // gesture no longer calls onBackPressed(), it goes through the
        // dispatcher and finishes the activity directly (MainActivity's
        // nav-stack restore and double-back-exit never ran, so a tag
        // search exited the app). Route dispatcher back events into the
        // existing onBackPressed() overrides. Compose BackHandlers and
        // dialogs register later, so they still take precedence (LIFO).
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                BaseActivity.this.onBackPressed();
            }
        });

        // Status bar follows theme surface (Main/Collection manage their own hero bar)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !(this instanceof MainActivity) && !(this instanceof CollectionActivity)) {
            boolean night = (getResources().getConfiguration().uiMode
                    & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                    == android.content.res.Configuration.UI_MODE_NIGHT_YES;
            getWindow().setStatusBarColor(getResources().getColor(R.color.pica_bg));
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (night) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }

        /* 返回按钮图标 */
        btnReturnIcon = new DrawerArrowDrawable(this);
        btnReturnIcon.setColor(getResources().getColor(R.color.m3e_on_surface));
        btnReturnIcon.setProgress(1f);

        receiver = new DownloadReceiver();
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        showPushEdgeShadow(true);
    }

    @Override
    public void finish() {
        showPushEdgeShadow(false);
        super.finish();
    }

    private void showPushEdgeShadow(boolean fadeOutAfterEnter) {
        try {
            View decor = getWindow().getDecorView();
            if (!(decor instanceof ViewGroup)) return;
            if (pushEdgeShadow == null) {
                float density = getResources().getDisplayMetrics().density;
                View shadow = new View(this);
                shadow.setBackground(new GradientDrawable(
                        GradientDrawable.Orientation.LEFT_RIGHT,
                        new int[]{0x33000000, 0x00000000}));
                shadow.setClickable(false);
                shadow.setFocusable(false);
                shadow.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        Math.round(3 * density),
                        ViewGroup.LayoutParams.MATCH_PARENT);
                lp.gravity = Gravity.LEFT;
                ((ViewGroup) decor).addView(shadow, lp);
                pushEdgeShadow = shadow;
            }
            pushEdgeShadow.animate().cancel();
            pushEdgeShadow.setAlpha(1f);
            if (fadeOutAfterEnter) {
                // Page lands at ~300ms; fade the line out right after so
                // it never sits on the settled page.
                pushEdgeShadow.animate().alpha(0f)
                        .setStartDelay(300).setDuration(120).start();
            }
        } catch (Exception ignored) {
            // Shadow is decoration only; never block navigation for it.
        }
    }

    protected void setReturnButton(ImageView btnReturn) {
        this.btnReturn = btnReturn;
        if (btnReturn != null) {
            btnReturn.setImageDrawable(btnReturnIcon);
        }
    }

    protected void setContainer(View container) {
        this.container = container;
    }

    protected void setDrawerLayout(DrawerLayout drawerLayout) {
        this.drawerLayout = drawerLayout;
    }

    protected void setAppBar(AppBarLayout appBar) {
        this.appBar = appBar;
    }

    protected void setToolbar(Toolbar toolbar) {
        if ((Build.VERSION.SDK_INT == Build.VERSION_CODES.KITKAT)) {
            CoordinatorLayout.LayoutParams lp = (CoordinatorLayout.LayoutParams) toolbar.getLayoutParams();
            lp.topMargin = MDStatusBarCompat.getStatusBarHeight(this);
            toolbar.setLayoutParams(lp);
        }
    }

    protected void setDownloadReceiver(DownloadReceiver receiver) {
        if (this.receiver == receiver) return;
        unregisterDownloadReceiver();
        this.receiver = receiver;
    }

    private void unregisterDownloadReceiver() {
        if (receiverRegistered && receiver != null) {
            try {
                unregisterReceiver(receiver);
            } catch (IllegalArgumentException ignored) {
            } finally {
                receiverRegistered = false;
            }
        }
    }

    protected void setAnalyze(boolean analyze) {
        this.analyze = analyze;
    }

    public boolean isInOneHandMode() {
        return (boolean) SharedPreferencesUtil.getData(this, SettingFragment.KEY_PREF_VIEW_ONE_HAND, false);
    }

    public void setDrawerEnabled(boolean enabled) {
        if (drawerLayout != null) {
            if (enabled) {
                drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.START);
                if (isCategoryEnable)
                    drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED, GravityCompat.END);
            } else {
                drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.START);
                if (isCategoryEnable)
                    drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED, GravityCompat.END);
            }
        }
    }

    public void setDoubleBackExitEnabled(boolean doubleBackExitEnabled) {
        isDoubleBackExitEnabled = doubleBackExitEnabled;
    }

    public boolean isAnimating() {
        return animating;
    }

    public void setAnimating(boolean animating) {
        this.animating = animating;
    }

    public void setAllowExit(boolean allow) {
        allowExit = allow;
    }

    public void showSnackBar(String content) {
        if (content == null || isFinishing() || isDestroyed()) return;
        if (container == null) {
            // Compose pages never set a container; don't swallow the message.
            android.widget.Toast.makeText(this, content, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        Snackbar snackbar = Snackbar.make(
                container,
                content,
                Snackbar.LENGTH_LONG);
        snackbar.setActionTextColor(ContextCompat.getColor(this, R.color.colorAccentDark));
        snackbar.show();
    }

    public void showSnackBar(String content, String actionText, View.OnClickListener listener) {
        if (content == null || isFinishing() || isDestroyed()) return;
        if (container == null) {
            android.widget.Toast.makeText(this, content, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        Snackbar snackbar = Snackbar.make(
                container,
                content,
                Snackbar.LENGTH_INDEFINITE);
        snackbar.setActionTextColor(ContextCompat.getColor(this, R.color.colorAccentDark));
        snackbar.setAction(actionText, listener);
        snackbar.show();
    }

    public void alert(String title, String message) {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this).setTitle(title)
                .setMessage(message)
                .setPositiveButton(getString(R.string.ok), null).show();
    }

    protected boolean isStatusBarEnabled() {
        return isStatusBarEnabled;
    }

    protected void toogleStatus() {
        showStatus(!isStatusBarEnabled);
    }

    //控制显示/隐藏系统状态栏和底部计数栏
    protected void showStatus(boolean enabled) {
        isStatusBarEnabled = enabled;
        if (enabled) {
            WindowManager.LayoutParams attr = getWindow().getAttributes();
            attr.flags &= (~WindowManager.LayoutParams.FLAG_FULLSCREEN);
            getWindow().setAttributes(attr);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        } else {
            WindowManager.LayoutParams attr = getWindow().getAttributes();
            attr.flags |= WindowManager.LayoutParams.FLAG_FULLSCREEN;
            getWindow().setAttributes(attr);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        }
    }


    @Override
    public void onBackPressed() {
        if (animating || !allowExit)
            return;
        if (isDoubleBackExitEnabled) {
            backCount++;
            if (backCount == 1)
                showSnackBar("再按一次退出");
            else if (backCount >= 2) {
                if (btnReturn != null && btnReturnIcon != null)
                    AnimationOnActivity.reverse(btnReturnIcon, new Animator.AnimatorListener() {
                        @Override
                        public void onAnimationStart(Animator animation) {
                            animating = true;
                        }

                        @Override
                        public void onAnimationEnd(Animator animation) {
                            animating = false;
                            finish();
                        }

                        @Override
                        public void onAnimationCancel(Animator animation) {
                            animating = false;
                            finish();
                        }

                        @Override
                        public void onAnimationRepeat(Animator animation) {
                        }
                    });
                else
                    finish();
            }
            baseHandler.removeCallbacks(resetBackCountRunnable);
            baseHandler.postDelayed(resetBackCountRunnable, 1000);
        } else
            finish();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (animating) return false;
        try {
            return super.dispatchTouchEvent(event);
        } catch (Exception e) {
            AppLog.error("BaseActivity", "dispatchTouchEvent", e);
            return false;
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (analyze) {
            MobclickAgent.onPageStart(this.getClass().getSimpleName());
            MobclickAgent.onResume(this);
        }
        if (!receiverRegistered && receiver != null) {
            IntentFilter downloadIntentFilter = new IntentFilter();
            downloadIntentFilter.addAction(DownloadService.ON_START);
            downloadIntentFilter.addAction(DownloadService.ON_PAUSE);
            downloadIntentFilter.addAction(DownloadService.ON_PROGRESS);
            downloadIntentFilter.addAction(DownloadService.ON_COMPLETE);
            downloadIntentFilter.addAction(DownloadService.ON_FAILURE);
            try {
                ContextCompat.registerReceiver(this, receiver, downloadIntentFilter, ContextCompat.RECEIVER_NOT_EXPORTED);
                receiverRegistered = true;
            } catch (Throwable t) {
                AppLog.error("BaseActivity", "onResume", t);
            }
        }
        if (appBar != null)
            appBar.addOnOffsetChangedListener(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        // Focus loss alone is not leaving the app: our own dialogs /
        // popups and the shade steal window focus while the activity
        // stays resumed. PrivacyGuard tracks that as an overlay state
        // and only covers on a real leave (onUserLeaveHint/onPause),
        // so in-app dialogs no longer black out the page behind them.
        PrivacyGuard.onWindowFocusChanged(this, hasFocus);
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        // NOT only Home/recents: Android also fires this when the user
        // starts another activity of this app (e.g. tapping a cover to
        // open the detail page), right before onPause and before the
        // target is created. Covering immediately here put the blur
        // overlay on the outgoing window at the cover-expand handover
        // frame -- the flash after the expand animation (log-verified
        // 2026-12-30: "cover applied immediately" ~20ms before the
        // detail page's first fetch). Use the confirmed cover instead:
        // an in-app target being created/resumed cancels it, while a
        // real leave still covers (and onActivityStopped covers
        // immediately once the whole app is background; the recents
        // card itself is blanked via setRecentsScreenshotEnabled).
        PrivacyGuard.coverForBackground(this);
    }

    @Override
    public void onPause() {
        super.onPause();
        if (analyze) {
            MobclickAgent.onPageEnd(this.getClass().getSimpleName());
            MobclickAgent.onPause(this);
        }
        unregisterDownloadReceiver();
        if (appBar != null)
            appBar.removeOnOffsetChangedListener(this);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        baseHandler.removeCallbacksAndMessages(null);
        unregisterDownloadReceiver();
        if (pushEdgeShadow != null) {
            pushEdgeShadow.animate().cancel();
        }
        if (appBar != null)
            appBar.removeOnOffsetChangedListener(this);
    }

    @Override
    public void onOffsetChanged(AppBarLayout appBarLayout, int verticalOffset) {
        lastOffset = verticalOffset;
    }


    public class DownloadReceiver extends BroadcastReceiver {

        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if (action == null) return;
            if (DownloadService.ON_START.equals(action) ||
                    DownloadService.ON_PROGRESS.equals(action)) {
            } else if (DownloadService.ON_PAUSE.equals(action)) {
            } else if (DownloadService.ON_FAILURE.equals(action)) {
                String message = intent.getStringExtra("message");
                message = TextUtils.isEmpty(message) ? "当前任务下载失败，请重试" : message;
                showSnackBar(message);
            } else if (DownloadService.ON_COMPLETE.equals(action)) {
                showSnackBar("一个任务下载成功");
            }
            Logger.d("DownloadReceiver", action);
        }

    }

}
