package ml.puredark.hviewer.ui.activities;

import android.os.Bundle;

import java.io.IOException;

import ml.puredark.hviewer.ui.compose.ComposeHost;
import ml.puredark.hviewer.utils.SimpleFileUtil;
import ml.puredark.hviewer.helpers.AppLog;

public class PrivacyActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String privacy;
        try {
            privacy = SimpleFileUtil.getFromAssets(this, "Privacy.txt");
        } catch (IOException e) {
            AppLog.error("PrivacyActivity", "onCreate", e);
            privacy = "获取失败";
        }

        ComposeHost.setTextViewerContent(this, "隐私政策", privacy, this::onBackPressed);
    }
}
