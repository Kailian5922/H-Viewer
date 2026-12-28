package ml.puredark.hviewer.ui.activities;

import android.os.Bundle;

import java.io.IOException;

import ml.puredark.hviewer.ui.compose.ComposeHost;
import ml.puredark.hviewer.utils.SimpleFileUtil;

public class LicenseActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String license;
        try {
            license = SimpleFileUtil.getFromAssets(this, "License.txt");
        } catch (IOException e) {
            e.printStackTrace();
            license = "获取失败";
        }

        ComposeHost.setTextViewerContent(this, "开源协议", license, this::onBackPressed);
    }
}
