package ml.puredark.hviewer.ui.fragments;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import android.text.TextUtils;
import android.widget.BaseAdapter;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;
import ml.puredark.hviewer.utils.BiometricAuthHelper;
import ml.puredark.hviewer.utils.PatternLockUtils;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Created by PureDark on 2016/9/25.
 */
public class LockMethodFragment extends PreferenceFragment {
    public static final String KEY_PREF_PIN_LOCK = "pref_pin_lock";
    public static final String KEY_PREF_PATTERN_LOCK = "pref_pattern_lock";
    public static final String KEY_PREF_FINGERPRINT_LOCK = "pref_fingerprint_lock";
    public static final String KEY_PREF_CLEAR_LOCK_METHODS = "pref_clear_lock_methods";
    public static final String KEY_PREF_CURR_LOCK_METHOD = "pref_curr_lock_method";

    public static final int METHOD_NONE = 0;
    public static final int METHOD_PATTERN = 1;
    public static final int METHOD_PIN = 2;
    public static final int METHOD_FINGERPRINT = 3;

    private BaseActivity activity;
    private SwitchPreference fpSwitch;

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
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName(SharedPreferencesUtil.FILE_NAME);
        addPreferencesFromResource(R.xml.preferences_lock_methods);
        PreferenceCardHelper.applyLayouts(getPreferenceScreen());

        Preference pref = findPreference(KEY_PREF_FINGERPRINT_LOCK);
        if (pref instanceof SwitchPreference) {
            fpSwitch = (SwitchPreference) pref;
            fpSwitch.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean enable = Boolean.TRUE.equals(newValue);
                if (!enable) {
                    SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_FINGERPRINT_LOCK, false);
                    updateFingerprintSummary(false);
                    refresh(getPreferenceScreen());
                    return true;
                }
                String unavailable = BiometricAuthHelper.getUnavailableReason(getActivity());
                if (unavailable != null) {
                    if (activity != null) {
                        activity.showSnackBar(unavailable);
                    }
                    return false;
                }
                boolean hasPassword = PatternLockUtils.hasPattern(getActivity())
                        || !TextUtils.isEmpty((String) SharedPreferencesUtil.getData(getActivity(), KEY_PREF_PIN_LOCK, ""));
                if (hasPassword) {
                    OpenUiSheet.showOptions(
                            getActivity(),
                            "选择指纹解锁模式",
                            new CharSequence[]{"仅使用指纹解锁（清除图案/数字密码）", "指纹与当前密码同时使用"},
                            0,
                            index -> {
                                if (index == 0) {
                                    PatternLockUtils.clearPattern(getActivity());
                                    SharedPreferencesUtil.deleteData(getActivity(), KEY_PREF_PIN_LOCK);
                                    SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_CURR_LOCK_METHOD, "fingerprint");
                                    if (activity != null) {
                                        activity.showSnackBar("已切换为仅指纹解锁");
                                    }
                                } else {
                                    if (activity != null) {
                                        activity.showSnackBar("已开启指纹与密码共同解锁");
                                    }
                                }
                                SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_FINGERPRINT_LOCK, true);
                                fpSwitch.setChecked(true);
                                updateFingerprintSummary(true);
                                refresh(getPreferenceScreen());
                            });
                    return false;
                }
                SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_FINGERPRINT_LOCK, true);
                SharedPreferencesUtil.saveData(getActivity(), KEY_PREF_CURR_LOCK_METHOD, "fingerprint");
                updateFingerprintSummary(true);
                refresh(getPreferenceScreen());
                if (activity != null) {
                    activity.showSnackBar("已开启仅指纹解锁");
                }
                return true;
            });
        }
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        PreferenceCardHelper.applySubPage(this, "应用解锁", "支持单独使用指纹解锁，或配合图案与数字密码");
    }

    @Override
    public void onResume() {
        super.onResume();
        if (fpSwitch != null && getActivity() != null) {
            boolean enabled = isFingerprintEnabled(getActivity());
            fpSwitch.setChecked(enabled);
            updateFingerprintSummary(enabled);
        }
        refresh(getPreferenceScreen());
    }

    private void updateFingerprintSummary(boolean enabled) {
        if (fpSwitch == null || getActivity() == null) return;
        if (!enabled) {
            fpSwitch.setSummary(R.string.setting_summary_fingerprint_lock);
            return;
        }
        boolean hasPassword = PatternLockUtils.hasPattern(getActivity())
                || !TextUtils.isEmpty((String) SharedPreferencesUtil.getData(getActivity(), KEY_PREF_PIN_LOCK, ""));
        fpSwitch.setSummary(hasPassword ? "已开启 · 与图案/数字密码同时生效" : "已开启 · 仅指纹解锁");
    }

    @Override
    public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference) {
        if (preference.getKey().equals(KEY_PREF_CLEAR_LOCK_METHODS)) {
            OpenUiSheet.showConfirm(
                    getActivity(),
                    "清除所有解锁方式",
                    activity.getString(R.string.setting_dialog_message_clear_lock_methods),
                    "清除",
                    true,
                    () -> {
                        PatternLockUtils.clearPattern(activity);
                        SharedPreferencesUtil.deleteData(activity, KEY_PREF_PIN_LOCK);
                        SharedPreferencesUtil.deleteData(activity, KEY_PREF_FINGERPRINT_LOCK);
                        SharedPreferencesUtil.deleteData(activity, KEY_PREF_CURR_LOCK_METHOD);
                        if (fpSwitch != null) {
                            fpSwitch.setChecked(false);
                            updateFingerprintSummary(false);
                        }
                        activity.showSnackBar(activity.getString(R.string.setting_lock_methods_cleared));
                        refresh(preferenceScreen);
                    }
            );
            return true;
        }
        return super.onPreferenceTreeClick(preferenceScreen, preference);
    }

    private void refresh(PreferenceScreen preferenceScreen) {
        ((BaseAdapter) preferenceScreen.getRootAdapter()).notifyDataSetChanged();
    }

}
