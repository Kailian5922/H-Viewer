package ml.puredark.hviewer.utils;

import android.content.Context;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.support.v4.hardware.fingerprint.FingerprintManagerCompat;

import java.util.concurrent.Executor;

/**
 * Biometric / fingerprint helper supporting Android 6-8 (FingerprintManagerCompat)
 * and Android 9-17+ (native BiometricPrompt, essential for under-display optical scanners).
 */
public final class BiometricAuthHelper {

    public interface AuthCallback {
        void onSucceeded();
        void onFailed();
        void onCanceled();
        void onError(String message);
    }

    private BiometricAuthHelper() {}

    public static boolean canAuthenticate(Context context) {
        return getUnavailableReason(context) == null;
    }

    /** Returns null if fingerprint/biometric auth is ready, or a Chinese reason string otherwise. */
    public static String getUnavailableReason(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return "当前系统版本不支持指纹解锁";
        }
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                int code = Api29Impl.canAuthenticate(context);
                if (code == BiometricManager.BIOMETRIC_SUCCESS) {
                    return null;
                } else if (code == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED) {
                    return "请先在系统设置中录入指纹";
                } else if (code == BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE) {
                    return "当前设备不支持指纹识别";
                } else if (code == BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE) {
                    return "指纹硬件暂时不可用，请稍后重试";
                }
            } catch (Throwable ignored) {
                // Fall through to FingerprintManagerCompat check
            }
        }
        try {
            FingerprintManagerCompat compat = FingerprintManagerCompat.from(context);
            if (!compat.isHardwareDetected()) {
                return "当前设备不支持指纹识别";
            }
            if (!compat.hasEnrolledFingerprints()) {
                return "请先在系统设置中录入指纹";
            }
            return null;
        } catch (Throwable t) {
            return "无法访问指纹服务";
        }
    }

    public static boolean supportsNativeBiometricPrompt() {
        return Build.VERSION.SDK_INT >= 28;
    }

    /** Launches system BiometricPrompt on API 28+. Returns CancellationSignal or null on error. */
    public static CancellationSignal authenticateNative(
            Context context, String title, String subtitle, String negativeText,
            AuthCallback callback) {
        if (Build.VERSION.SDK_INT < 28 || context == null) {
            return null;
        }
        try {
            return Api28Impl.authenticate(context, title, subtitle, negativeText, callback);
        } catch (Throwable t) {
            if (callback != null) {
                callback.onError("无法启动指纹验证");
            }
            return null;
        }
    }

    private static final class Api29Impl {
        static int canAuthenticate(Context context) {
            BiometricManager bm = (BiometricManager) context.getSystemService("biometric");
            if (bm == null) {
                return BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE;
            }
            if (Build.VERSION.SDK_INT >= 30) {
                try {
                    return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK);
                } catch (Throwable ignored) {
                }
            }
            return bm.canAuthenticate();
        }
    }

    private static final class Api28Impl {
        static CancellationSignal authenticate(
                Context context, String title, String subtitle, String negativeText,
                final AuthCallback callback) {
            final Handler mainHandler = new Handler(Looper.getMainLooper());
            Executor mainExecutor = command -> mainHandler.post(command);
            CancellationSignal signal = new CancellationSignal();

            BiometricPrompt.Builder builder = new BiometricPrompt.Builder(context)
                    .setTitle(title != null ? title : "指纹解锁")
                    .setNegativeButton(negativeText != null ? negativeText : "取消",
                            mainExecutor, (dialog, which) -> {
                                if (callback != null) callback.onCanceled();
                            });
            if (subtitle != null && subtitle.length() > 0) {
                builder.setSubtitle(subtitle);
            }

            BiometricPrompt prompt = builder.build();
            prompt.authenticate(signal, mainExecutor, new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    if (callback != null) callback.onSucceeded();
                }

                @Override
                public void onAuthenticationFailed() {
                    if (callback != null) callback.onFailed();
                }

                @Override
                public void onAuthenticationError(int errorCode, CharSequence errString) {
                    if (callback == null) return;
                    if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                            || errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                            || errorCode == BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON) {
                        callback.onCanceled();
                    } else {
                        String msg = (errString != null && errString.length() > 0)
                                ? errString.toString() : "指纹验证失败，请重试";
                        callback.onError(msg);
                    }
                }
            });
            return signal;
        }
    }
}
