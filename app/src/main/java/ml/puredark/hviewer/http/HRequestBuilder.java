package ml.puredark.hviewer.http;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.R;
import okhttp3.Request;

public class HRequestBuilder extends Request.Builder {

    public HRequestBuilder() {
        super();
        this.header("User-Agent", HViewerApplication.mContext.getResources().getString(R.string.UA));
    }
}
