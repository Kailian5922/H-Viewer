package ml.puredark.hviewer.ui.activities;

import android.os.Bundle;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.ui.compose.ComposeHost;
import ml.puredark.hviewer.ui.fragments.LockMethodFragment;
import ml.puredark.hviewer.utils.PatternLockUtils;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.utils.VibratorUtil;

public class SetPatternActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.AppTheme);
        super.onCreate(savedInstanceState);
        ComposeHost.setSetPatternContent(
                this,
                this::onBackPressed,
                this::finish,
                pattern -> {
                    PatternLockUtils.setPattern(this, pattern);
                    SharedPreferencesUtil.saveData(this, LockMethodFragment.KEY_PREF_CURR_LOCK_METHOD, "pattern");
                    finish();
                },
                () -> VibratorUtil.Vibrate(SetPatternActivity.this, 50)
        );
    }
}
