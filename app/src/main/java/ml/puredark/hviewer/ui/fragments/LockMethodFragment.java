package ml.puredark.hviewer.ui.fragments;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.preference.PreferenceFragment;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.compose.SettingsSubHost;
import ml.puredark.hviewer.utils.PatternLockUtils;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Migrated to Jetpack Compose (LockMethodSettingsScreen).
 */
public class LockMethodFragment extends PreferenceFragment {
    public static final String KEY_PREF_PIN_LOCK = "pref_pin_lock";
    public static final String KEY_PREF_PATTERN_LOCK = "pref_pattern_lock";
    public static final String KEY_PREF_FINGERPRINT_LOCK = "pref_fingerprint_lock";
    public static final String KEY_PREF_CLEAR_LOCK_METHODS = "pref_clear_lock_methods";
    public static final String KEY_PREF_CURR_LOCK_METHOD = "pref_curr_lock_method";
    public static final String KEY_PREF_RELOCK_ON_RETURN = "pref_relock_on_return";
    public static final String KEY_PREF_SECURE_SCREEN = "pref_secure_screen";

    public static final int METHOD_NONE = 0;
    public static final int METHOD_PATTERN = 1;
    public static final int METHOD_PIN = 2;
    public static final int METHOD_FINGERPRINT = 3;

    private BaseActivity activity;

    public LockMethodFragment() {
    }

    @SuppressLint("ValidFragment")
    public LockMethodFragment(BaseActivity activity) {
        this.activity = activity;
    }

    public static boolean isFingerprintEnabled(Context context) {
        return Boolean.TRUE.equals(SharedPreferencesUtil.getData(context, KEY_PREF_FINGERPRINT_LOCK, false));
    }

    public static int getCurrentLockMethod(Context context) {
        boolean isPatternLock = PatternLockUtils.hasPattern(context);
        String pin = (String) SharedPreferencesUtil.getData(context, LockMethodFragment.KEY_PREF_PIN_LOCK, "");
        boolean isPinLock = !TextUtils.isEmpty(pin);
        boolean isFingerprintLock = isFingerprintEnabled(context);
        String lastSet = (String) SharedPreferencesUtil.getData(context, LockMethodFragment.KEY_PREF_CURR_LOCK_METHOD, "");
        if ("pin".equals(lastSet)) {
            if (isPinLock) return METHOD_PIN;
            if (isPatternLock) return METHOD_PATTERN;
            if (isFingerprintLock) return METHOD_FINGERPRINT;
            return METHOD_NONE;
        } else if ("fingerprint".equals(lastSet)) {
            if (isFingerprintLock && !isPatternLock && !isPinLock) return METHOD_FINGERPRINT;
            if (isPatternLock) return METHOD_PATTERN;
            if (isPinLock) return METHOD_PIN;
            if (isFingerprintLock) return METHOD_FINGERPRINT;
            return METHOD_NONE;
        } else {
            if (isPatternLock) return METHOD_PATTERN;
            if (isPinLock) return METHOD_PIN;
            if (isFingerprintLock) return METHOD_FINGERPRINT;
            return METHOD_NONE;
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return SettingsSubHost.createLockMethodsView(getActivity());
    }
}
