package ml.puredark.hviewer.ui.activities;

import android.os.Bundle;
import android.view.View;

import ml.puredark.hviewer.ui.compose.SettingActivityComposeHost;
import ml.puredark.hviewer.ui.fragments.SettingFragment;

public class SettingActivity extends BaseActivity {

    private int containerId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        containerId = ml.puredark.hviewer.R.id.setting_content;

        SettingActivityComposeHost.attach(
                this,
                containerId,
                this::back,
                container -> {
                    setContainer(container);
                    if (getFragmentManager().getBackStackEntryCount() == 0) {
                        getFragmentManager()
                                .beginTransaction()
                                .replace(containerId, new SettingFragment(this))
                                .addToBackStack(null)
                                .commitAllowingStateLoss();
                    }
                }
        );
    }

    void back() {
        try {
            if (getFragmentManager().getBackStackEntryCount() > 1)
                getFragmentManager().popBackStack();
            else
                super.onBackPressed();
        } catch (Exception e) {
            e.printStackTrace();
            super.onBackPressed();
        }
    }

    @Override
    public void onBackPressed() {
        back();
    }
}
