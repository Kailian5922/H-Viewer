package ml.puredark.hviewer.ui.activities;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.ui.compose.ComposeHost;
import ml.puredark.hviewer.ui.compose.components.PatternDisplayMode;
import ml.puredark.hviewer.ui.compose.screens.LockMode;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.utils.BiometricAuthHelper;
import ml.puredark.hviewer.utils.PatternLockUtils;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.utils.VibratorUtil;

public class LockActivity extends AppCompatActivity {

    /** Shown again after returning from background; success just finishes. */
    public static final String EXTRA_RELOCK = "extra_relock";
    private boolean relock = false;

    private String correctPin;
    private boolean success = false;
    private boolean isFingerprintOnly = false;
    private CancellationSignal biometricCancelSignal;
    private ComposeHost.LockStateHolder stateHolder;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Predictive back (targetSdk 36) bypasses onBackPressed(); route
        // the gesture through it so relock still sends the task home
        // instead of finishing and revealing content.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                LockActivity.this.onBackPressed();
            }
        });
        relock = getIntent() != null && getIntent().getBooleanExtra(EXTRA_RELOCK, false);

        int lockMethod = LockMethodFragment.getCurrentLockMethod(this);
        boolean fpEnabled = LockMethodFragment.isFingerprintEnabled(this);
        correctPin = (String) SharedPreferencesUtil.getData(this, LockMethodFragment.KEY_PREF_PIN_LOCK, "");

        LockMode mode;
        String initialMessage;
        if (lockMethod == LockMethodFragment.METHOD_PATTERN) {
            mode = LockMode.PATTERN;
            initialMessage = fpEnabled
                    ? getString(R.string.pattern_lock_message)
                    : getString(R.string.pl_draw_pattern);
        } else if (lockMethod == LockMethodFragment.METHOD_PIN) {
            mode = LockMode.PIN;
            initialMessage = fpEnabled
                    ? getString(R.string.pin_lock_message)
                    : getString(R.string.pin_input_new);
        } else if (lockMethod == LockMethodFragment.METHOD_FINGERPRINT) {
            isFingerprintOnly = true;
            mode = LockMode.FINGERPRINT;
            initialMessage = "解锁即可继续使用 H-Viewer。";
        } else {
            if (!relock) {
                Intent intent = new Intent(LockActivity.this, MainActivity.class);
                startActivity(intent);
            }
            finish();
            return;
        }

        stateHolder = new ComposeHost.LockStateHolder(mode, initialMessage, false);
        ComposeHost.setLockContent(
                this,
                stateHolder,
                fpEnabled,
                pin -> {
                    if (success) return;
                    if (pin.equals(correctPin)) {
                        onSuccessUnlock();
                    } else {
                        showErrorMessage(getString(R.string.pin_lock_wrong), true);
                    }
                },
                pinLength -> {
                    if (pinLength > 0) {
                        stateHolder.setMessage("");
                    }
                },
                this::handlePatternDetected,
                () -> {
                    stateHolder.setPatternDisplayMode(PatternDisplayMode.Normal);
                    stateHolder.setMessage(fpEnabled
                            ? getString(R.string.pattern_lock_message)
                            : getString(R.string.pl_draw_pattern));
                },
                this::triggerFingerPrintAuth,
                this::onExitClicked
        );

        if (isFingerprintOnly || fpEnabled) {
            getWindow().getDecorView().post(this::triggerFingerPrintAuth);
        }
    }

    public static boolean isSetLockMethod(Context context) {
        return LockMethodFragment.getCurrentLockMethod(context) != LockMethodFragment.METHOD_NONE;
    }

    private void handlePatternDetected(List<Integer> list) {
        if (success) return;
        if (PatternLockUtils.isPatternCorrect(this, list)) {
            stateHolder.setPatternDisplayMode(PatternDisplayMode.Correct);
            onSuccessUnlock();
        } else {
            stateHolder.setPatternDisplayMode(PatternDisplayMode.Wrong);
            showErrorMessage(getString(R.string.pattern_lock_wrong), true);
        }
    }

    private void setFingerprintButtonsVisible(boolean visible) {
        if (isFingerprintOnly && stateHolder != null) {
            stateHolder.setShowFingerprintButtons(visible);
        }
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
                            biometricCancelSignal = null;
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
                            biometricCancelSignal = null;
                            if (!success && isFingerprintOnly) {
                                setFingerprintButtonsVisible(true);
                                stateHolder.setMessage("已取消，点「解锁」重试");
                            }
                        }

                        @Override
                        public void onError(String message) {
                            biometricCancelSignal = null;
                            if (!success && isFingerprintOnly) {
                                setFingerprintButtonsVisible(true);
                                showErrorMessage(message, false);
                            }
                        }
                    });
            return;
        }

        if (isFingerprintOnly) {
            setFingerprintButtonsVisible(true);
            showErrorMessage("当前系统版本不支持指纹弹窗解锁", false);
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
            if (!success && isFingerprintOnly && !isFinishing() && !isDestroyed()) {
                setFingerprintButtonsVisible(true);
            }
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

    /** Exit must not reveal content in relock mode; send the task home. */
    private void onExitClicked() {
        if (relock) {
            moveTaskToBack(true);
        } else {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        onExitClicked();
    }

    private void onSuccessUnlock() {
        cancelPendingBiometric();
        vibrate(20, true);
        success = true;
        if (relock) {
            finish();
            return;
        }

        Intent intent = getIntent();
        Class<?> activityClass;
        if (intent != null) {
            Logger.d("ShortcutTest", "LockActivity");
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
        startActivity(new Intent(LockActivity.this, activityClass));
        finish();
    }

    private void showErrorMessage(String message, boolean vibrate) {
        if (vibrate) vibrate(50, false);
        if (stateHolder != null) stateHolder.setMessage(message);
    }

    private synchronized void vibrate(int milliseconds, boolean success) {
        if (!this.success) {
            VibratorUtil.Vibrate(LockActivity.this, milliseconds);
        }
        if (success) this.success = true;
    }
}
