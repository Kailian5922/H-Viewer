package ml.puredark.hviewer.ui.preferences;

import android.content.Context;
import android.preference.Preference;
import android.support.v4.hardware.fingerprint.FingerprintManagerCompat;
import android.text.TextUtils;
import android.util.AttributeSet;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;

/**
 * Created by PureDark on 2016/10/9.
 */

public class LockMethodPreference extends Preference {

    public LockMethodPreference(Context context) {
        super(context);
    }

    public LockMethodPreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public LockMethodPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public CharSequence getSummary() {
        Context context = getContext();
        int method = LockMethodFragment.getCurrentLockMethod(context);
        boolean fpEnabled = LockMethodFragment.isFingerprintEnabled(context);
        if (method == LockMethodFragment.METHOD_FINGERPRINT) {
            return "仅指纹解锁";
        } else if (method == LockMethodFragment.METHOD_PATTERN) {
            return fpEnabled ? "图案、指纹" : "图案解锁";
        } else if (method == LockMethodFragment.METHOD_PIN) {
            return fpEnabled ? "数字、指纹" : "数字解锁";
        }
        return context.getString(R.string.settings_lock_methods_detail_summary);
    }

}
