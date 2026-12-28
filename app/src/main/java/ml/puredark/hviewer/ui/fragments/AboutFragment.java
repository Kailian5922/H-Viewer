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
 * Migrated to Jetpack Compose (AboutScreen).
 */
public class AboutFragment extends PreferenceFragment {

    public static final String KEY_PREF_ABOUT_AUTHOR = "pref_about_author";
    public static final String KEY_PREF_ABOUT_GITHUB = "pref_about_github";
    public static final String KEY_PREF_ABOUT_CHANGELOG = "pref_about_changelog";
    public static final String KEY_PREF_ABOUT_VERSION = "pref_about_version";
    public static final String KEY_PREF_ABOUT_QQ_GROUP = "pref_about_qq_group";
    public static final String KEY_PREF_ABOUT_DONATE = "pref_about_donate";

    private BaseActivity activity;

    public AboutFragment() {
    }

    @SuppressLint("ValidFragment")
    public AboutFragment(BaseActivity activity) {
        this.activity = activity;
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return SettingsSubHost.createAboutView(getActivity());
    }
}
