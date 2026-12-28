package ml.puredark.hviewer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.support.v7.app.AppCompatActivity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.andrognito.pinlockview.IndicatorDots;
import com.andrognito.pinlockview.PinLockListener;
import com.andrognito.pinlockview.PinLockView;
import com.daimajia.androidanimations.library.Techniques;
import com.daimajia.androidanimations.library.YoYo;
import com.facebook.drawee.view.SimpleDraweeView;

import java.io.File;
import java.util.List;

import butterknife.BindView;
import butterknife.ButterKnife;
import eightbitlab.com.blurview.BlurView;
import me.zhanghai.android.patternlock.PatternView;
import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.helpers.MDStatusBarCompat;
import ml.puredark.hviewer.http.ImageLoader;
import ml.puredark.hviewer.ui.customs.SafeBlurAlgorithm;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;
import ml.puredark.hviewer.utils.BiometricAuthHelper;
import ml.puredark.hviewer.utils.PatternLockUtils;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.utils.VibratorUtil;
import rx.Subscriber;
import rx.Subscription;
import zwh.com.lib.FPerException;
import zwh.com.lib.RxFingerPrinter;

import static ml.puredark.hviewer.HViewerApplication.mContext;
import static zwh.com.lib.CodeException.FINGERPRINTERS_FAILED_ERROR;
import static zwh.com.lib.CodeException.HARDWARE_MISSIING_ERROR;
import static zwh.com.lib.CodeException.KEYGUARDSECURE_MISSIING_ERROR;
import static zwh.com.lib.CodeException.NO_FINGERPRINTERS_ENROOLED_ERROR;
import static zwh.com.lib.CodeException.PERMISSION_DENIED_ERROE;
import static zwh.com.lib.CodeException.SYSTEM_API_ERROR;

public class LockActivity extends AppCompatActivity {

    @BindView(R.id.container)
    RelativeLayout layoutContainer;
    @BindView(R.id.dvBackground)
    SimpleDraweeView dvBackground;
    @BindView(R.id.blurView)
    BlurView mBlurView;
    @BindView(R.id.layout_pattern_lock)
    LinearLayout layoutPatternLock;
    @BindView(R.id.layout_pin_lock)
    LinearLayout layoutPinLock;
    @BindView(R.id.layout_fingerprint_lock)
    LinearLayout layoutFingerprintLock;
    @BindView(R.id.btn_fingerprint_retry)
    View btnFingerprintRetry;
    @BindView(R.id.pattern_lock_view)
    PatternView mPatternView;
    @BindView(R.id.pin_lock_view)
    PinLockView mPinLockView;
    @BindView(R.id.indicator_dots)
    IndicatorDots mIndicatorDots;
    @BindView(R.id.tv_message)
    TextView tvMessage;

    private String correctPin;
    private boolean success = false;
    private boolean isFingerprintOnly = false;
    private CancellationSignal biometricCancelSignal;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lock);
        ButterKnife.bind(this);
        MDStatusBarCompat.setImageTransparent(this);

        layoutPatternLock.setVisibility(View.GONE);
        layoutPinLock.setVisibility(View.GONE);
        layoutFingerprintLock.setVisibility(View.GONE);

        // Muse-style lock screen: plain themed surface, no blur backdrop.
        View btnExit = findViewById(R.id.btn_exit);
        if (btnExit != null) btnExit.setOnClickListener(v -> finish());

        int lockMethod = LockMethodFragment.getCurrentLockMethod(this);
        boolean fpEnabled = LockMethodFragment.isFingerprintEnabled(this);

        correctPin = (String) SharedPreferencesUtil.getData(this, LockMethodFragment.KEY_PREF_PIN_LOCK, "");

        if (lockMethod == LockMethodFragment.METHOD_PATTERN) {
            initPatternLock(fpEnabled);
        } else if (lockMethod == LockMethodFragment.METHOD_PIN) {
            initPinkLock(fpEnabled);
        } else if (lockMethod == LockMethodFragment.METHOD_FINGERPRINT) {
            isFingerprintOnly = true;
            initFingerprintOnlyLock();
        } else {
            Intent intent = new Intent(LockActivity.this, MainActivity.class);
            startActivity(intent);
            finish();
            return;
        }

        if (isFingerprintOnly || fpEnabled) {
            // Post to let the window finish attaching so Android 9-17 BiometricPrompt renders reliably
            layoutContainer.post(this::triggerFingerPrintAuth);
        }
    }

    public static boolean isSetLockMethod(Context context) {
        return LockMethodFragment.getCurrentLockMethod(context) != LockMethodFragment.METHOD_NONE;
    }

    private void initBlurryBackground() {
        final String rootDir = mContext.getExternalCacheDir().getAbsolutePath();
        File headerFile = new File(rootDir + "/image/header.jpg");
        String currHeaderUrl = (headerFile.exists()) ? "file://" + headerFile.getAbsolutePath() : "drawable://backdrop";
        Logger.d("HeaderImage", "currHeaderUrl : " + currHeaderUrl);

        ImageLoader.loadImageFromUrl(this, dvBackground, currHeaderUrl, null, null, true);

        if (Build.VERSION.SDK_INT > 17) {
            try {
                View decorView = getWindow().getDecorView();
                ViewGroup rootView = (ViewGroup) decorView.findViewById(android.R.id.content);
                Drawable windowBackground = decorView.getBackground();

                mBlurView.setupWith(rootView)
                        .windowBackground(windowBackground)
                        .blurAlgorithm(new SafeBlurAlgorithm(this))
                        .blurRadius(10);
            } catch (Throwable ignored) {
            }
        }
    }

    private void setFingerprintButtonsVisible(boolean visible) {
        if (isFingerprintOnly) {
            layoutFingerprintLock.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void initFingerprintOnlyLock() {
        tvMessage.setText("解锁即可继续使用 H-Viewer。");
        // Buttons stay hidden while the system fingerprint prompt is up (Muse-style);
        // they appear when the prompt is canceled/errors.
        layoutFingerprintLock.setVisibility(View.INVISIBLE);
        PreferenceCardHelper.attachPressFeedback(btnFingerprintRetry);
        btnFingerprintRetry.setOnClickListener(v -> triggerFingerPrintAuth());
    }

    private void initPatternLock(boolean fpEnabled) {
        tvMessage.setText(fpEnabled
                ? getString(R.string.pattern_lock_message)
                : getString(R.string.pl_draw_pattern));
        if (fpEnabled) {
            tvMessage.setOnClickListener(v -> triggerFingerPrintAuth());
        }
        layoutPatternLock.setVisibility(View.VISIBLE);
        mPatternView.setOnPatternListener(new PatternView.OnPatternListener() {
            @Override
            public void onPatternStart() {
                tvMessage.setText(fpEnabled
                        ? getString(R.string.pattern_lock_message)
                        : getString(R.string.pl_draw_pattern));
            }

            @Override
            public void onPatternCleared() {
            }

            @Override
            public void onPatternCellAdded(List<PatternView.Cell> list) {
            }

            @Override
            public void onPatternDetected(List<PatternView.Cell> list) {
                if (success)
                    return;
                if (PatternLockUtils.isPatternCorrect(LockActivity.this, list)) {
                    mPatternView.setDisplayMode(PatternView.DisplayMode.Correct);
                    onSuccessUnlock();
                } else {
                    mPatternView.setDisplayMode(PatternView.DisplayMode.Wrong);
                    showErrorMessage(LockActivity.this.getString(R.string.pattern_lock_wrong), true);
                }
            }
        });
    }

    private void initPinkLock(boolean fpEnabled) {
        tvMessage.setText(fpEnabled
                ? getString(R.string.pin_lock_message)
                : getString(R.string.pin_input_new));
        if (fpEnabled) {
            tvMessage.setOnClickListener(v -> triggerFingerPrintAuth());
        }
        layoutPinLock.setVisibility(View.VISIBLE);
        mPinLockView.attachIndicatorDots(mIndicatorDots);
        mPinLockView.setPinLockListener(new PinLockListener() {
            @Override
            public void onComplete(String pin) {
                if (success)
                    return;
                if (pin.equals(correctPin)) {
                    onSuccessUnlock();
                } else {
                    showErrorMessage(LockActivity.this.getString(R.string.pin_lock_wrong), true);
                }
            }

            @Override
            public void onEmpty() {
            }

            @Override
            public void onPinChange(int pinLength, String intermediatePin) {
                tvMessage.setText("");
            }
        });

        mPinLockView.setPinLength(4);
        mIndicatorDots.setIndicatorType(IndicatorDots.IndicatorType.FILL);
    }

    private void triggerFingerPrintAuth() {
        if (success || isFinishing()) return;
        cancelPendingBiometric();

        if (BiometricAuthHelper.supportsNativeBiometricPrompt()) {
            String unavailable = BiometricAuthHelper.getUnavailableReason(this);
            if (unavailable != null) {
                if (isFingerprintOnly) {
                    setFingerprintButtonsVisible(true);
                    showErrorMessage(unavailable, false);
                }
                return;
            }
            setFingerprintButtonsVisible(false);
            String subtitle = isFingerprintOnly ? "验证指纹以进入应用" : "验证指纹或关闭以使用密码";
            String negative = isFingerprintOnly ? "取消" : "使用密码";
            biometricCancelSignal = BiometricAuthHelper.authenticateNative(
                    this, "H-Viewer 解锁", subtitle, negative,
                    new BiometricAuthHelper.AuthCallback() {
                        @Override
                        public void onSucceeded() {
                            if (!success) {
                                onSuccessUnlock();
                            }
                        }

                        @Override
                        public void onFailed() {
                            if (!success) {
                                showErrorMessage(getString(R.string.finger_print_lock_wrong), true);
                            }
                        }

                        @Override
                        public void onCanceled() {
                            if (!success && isFingerprintOnly) {
                                setFingerprintButtonsVisible(true);
                                tvMessage.setText("已取消，点「解锁」重试");
                            }
                        }

                        @Override
                        public void onError(String message) {
                            if (!success && isFingerprintOnly) {
                                setFingerprintButtonsVisible(true);
                                showErrorMessage(message, false);
                            }
                        }
                    });
            return;
        }

        // Legacy Android 6-8 FingerprintManager path
        if (Build.VERSION.SDK_INT >= 23 && getSystemService(Context.FINGERPRINT_SERVICE) != null) {
            try {
                RxFingerPrinter rxFingerPrinter = new RxFingerPrinter(this);
                Subscription subscription =
                        rxFingerPrinter
                                .begin()
                                .subscribe(new Subscriber<Boolean>() {
                                    @Override
                                    public void onCompleted() {
                                    }

                                    @Override
                                    public void onError(Throwable e) {
                                        if (e instanceof FPerException) {
                                            switch (((FPerException) e).getCode()) {
                                                case SYSTEM_API_ERROR:
                                                case PERMISSION_DENIED_ERROE:
                                                case HARDWARE_MISSIING_ERROR:
                                                case KEYGUARDSECURE_MISSIING_ERROR:
                                                case NO_FINGERPRINTERS_ENROOLED_ERROR:
                                                    if (isFingerprintOnly) {
                                                        showErrorMessage(((FPerException) e).getDisplayMessage(), false);
                                                    }
                                                    break;
                                                case FINGERPRINTERS_FAILED_ERROR:
                                                default:
                                                    showErrorMessage(((FPerException) e).getDisplayMessage(), false);
                                            }
                                        }
                                    }

                                    @Override
                                    public void onNext(Boolean aBoolean) {
                                        if (success)
                                            return;
                                        if (aBoolean) {
                                            onSuccessUnlock();
                                        } else {
                                            showErrorMessage(LockActivity.this.getString(R.string.finger_print_lock_wrong), true);
                                        }
                                    }
                                });
                rxFingerPrinter.addSubscription(this, subscription);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private void cancelPendingBiometric() {
        if (biometricCancelSignal != null) {
            try {
                if (!biometricCancelSignal.isCanceled()) {
                    biometricCancelSignal.cancel();
                }
            } catch (Throwable ignored) {
            }
            biometricCancelSignal = null;
        }
    }

    @Override
    protected void onPause() {
        cancelPendingBiometric();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelPendingBiometric();
        super.onDestroy();
    }

    private void onSuccessUnlock() {
        cancelPendingBiometric();
        vibrate(20, true);
        success = true;

        Intent intent = getIntent();
        Class activityClass;
        if (intent != null) {
            Logger.d("ShortcutTest", "LockActivity");
            Logger.d("ShortcutTest", intent.toString());
            String action = intent.getAction();
            if (HViewerApplication.INTENT_FROM_DOWNLOAD.equals(action)) {
                activityClass = DownloadActivity.class;
            } else if (HViewerApplication.INTENT_FROM_FAVOURITE.equals(action)) {
                activityClass = FavouriteActivity.class;
            } else {
                activityClass = MainActivity.class;
            }
        } else {
            activityClass = MainActivity.class;
        }
        Intent openIntent = new Intent(LockActivity.this, activityClass);
        startActivity(openIntent);
        finish();
    }

    private void showErrorMessage(String message, boolean vibrate) {
        if (vibrate)
            vibrate(50, false);
        tvMessage.setText(message);
        YoYo.with(Techniques.BounceInUp)
                .duration(200)
                .playOn(tvMessage);
    }

    private synchronized void vibrate(int milliseconds, boolean success) {
        if (!this.success) {
            VibratorUtil.Vibrate(LockActivity.this, milliseconds);
        }
        if (success)
            this.success = success;
    }

}
