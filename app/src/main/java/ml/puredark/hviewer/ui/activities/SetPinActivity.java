package ml.puredark.hviewer.ui.activities;

import android.os.Bundle;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.ui.compose.ComposeHost;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.utils.VibratorUtil;

public class SetPinActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ComposeHost.setSetPinContent(
                this,
                getString(R.string.setting_set_pin_message),
                getString(R.string.setting_set_pin_confirm_message),
                getString(R.string.setting_set_pin_confirm_error),
                this::onBackPressed,
                this::finish,
                pin -> {
                    SharedPreferencesUtil.saveData(this, LockMethodFragment.KEY_PREF_PIN_LOCK, pin);
                    SharedPreferencesUtil.saveData(this, LockMethodFragment.KEY_PREF_CURR_LOCK_METHOD, "pin");
                    finish();
                },
                () -> VibratorUtil.Vibrate(SetPinActivity.this, 50)
        );
    }
}
