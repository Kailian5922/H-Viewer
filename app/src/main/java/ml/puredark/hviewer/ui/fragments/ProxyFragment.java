package ml.puredark.hviewer.ui.fragments;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.preference.PreferenceFragment;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.compose.SettingsSubHost;

/**
 * Migrated to Jetpack Compose (ProxySettingsScreen).
 */
public class ProxyFragment extends PreferenceFragment {

    private BaseActivity activity;

    public ProxyFragment() {
    }

    @SuppressLint("ValidFragment")
    public ProxyFragment(BaseActivity activity) {
        this.activity = activity;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return SettingsSubHost.createProxyView(getActivity());
    }
}
