package ml.puredark.hviewer.ui.fragments;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.text.TextUtils;

import ml.puredark.hviewer.R;
import ml.puredark.hviewer.ui.activities.BaseActivity;
import ml.puredark.hviewer.ui.preferences.OpenUiSheet;
import ml.puredark.hviewer.ui.preferences.PreferenceCardHelper;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

import static ml.puredark.hviewer.ui.fragments.SettingFragment.KEY_PREF_PROXY_SERVER;

/**
 * Created by PureDark on 2016/9/25.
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
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getPreferenceManager().setSharedPreferencesName(SharedPreferencesUtil.FILE_NAME);
        addPreferencesFromResource(R.xml.proxy);
        PreferenceCardHelper.applyLayouts(getPreferenceScreen());
        refreshServerSummary();
    }

    private void refreshServerSummary() {
        Preference p = getPreferenceManager().findPreference(KEY_PREF_PROXY_SERVER);
        if (p == null) return;
        String proxyServer = getPreferenceManager().getSharedPreferences().getString(KEY_PREF_PROXY_SERVER, "");
        p.setSummary(TextUtils.isEmpty(proxyServer) ? "未配置" : proxyServer);
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        PreferenceCardHelper.applySubPage(this, "代理设置", "配置自定义 HTTP 请求与图片转发服务器");
    }

    @Override
    public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference) {
        if (KEY_PREF_PROXY_SERVER.equals(preference.getKey())) {
            String current = getPreferenceManager().getSharedPreferences().getString(KEY_PREF_PROXY_SERVER, "");
            OpenUiSheet.showInput(
                    getActivity(),
                    "代理服务器地址",
                    "请输入完整代理转发地址（如 http://host:port）",
                    "http://127.0.0.1:8080",
                    current,
                    false,
                    "保存",
                    text -> {
                        String val = text.trim();
                        getPreferenceManager().getSharedPreferences().edit()
                                .putString(KEY_PREF_PROXY_SERVER, val).apply();
                        refreshServerSummary();
                    }
            );
            return true;
        }
        return super.onPreferenceTreeClick(preferenceScreen, preference);
    }
}
