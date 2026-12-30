package ml.puredark.hviewer.ui.activities;

import android.app.FragmentManager;
import android.os.Bundle;
import android.widget.FrameLayout;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.ui.compose.SettingActivityComposeHost;
import ml.puredark.hviewer.ui.fragments.SettingFragment;
import ml.puredark.hviewer.helpers.AppLog;

public class SettingActivity extends BaseActivity {

    private int containerId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        containerId = R.id.setting_content;

        // Attach R.id.setting_content synchronously inside onCreate() so
        // FragmentManager can always find the container when restoring
        // fragments across configuration changes (e.g. dark/light mode toggle).
        FrameLayout container = SettingActivityComposeHost.attach(
                this,
                containerId,
                this::back
        );
        setContainer(container);

        FragmentManager fm = getFragmentManager();
        if (savedInstanceState == null && fm.findFragmentById(containerId) == null) {
            fm.beginTransaction()
                    .replace(containerId, new SettingFragment(this))
                    .commit();
        } else if (fm.findFragmentById(containerId) == null && fm.getBackStackEntryCount() == 0) {
            fm.beginTransaction()
                    .replace(containerId, new SettingFragment(this))
                    .commitAllowingStateLoss();
        }
    }

    void back() {
        try {
            if (getFragmentManager().getBackStackEntryCount() > 0)
                getFragmentManager().popBackStack();
            else
                super.onBackPressed();
        } catch (Exception e) {
            AppLog.error("SettingActivity", "back", e);
            super.onBackPressed();
        }
    }

    @Override
    public void onBackPressed() {
        back();
    }
}
