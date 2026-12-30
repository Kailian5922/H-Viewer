package ml.puredark.hviewer.helpers;

import android.text.TextUtils;

import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.http.HViewerHttpClient;

/**
 * Mirrors local favourite / unfavourite actions to the source site when the
 * site rule declares a favoriteAction. Fire-and-forget: failures never block
 * or roll back the local favourite, they are only logged.
 */
public final class FavoriteSync {

    private FavoriteSync() {
    }

    public static void syncAdd(Site site, String idCode) {
        if (site == null || site.favoriteAction == null) return;
        fire(site, site.favoriteAction.addUrl, idCode, "add");
    }

    public static void syncRemove(Site site, String idCode) {
        if (site == null || site.favoriteAction == null) return;
        fire(site, site.favoriteAction.removeUrl, idCode, "remove");
    }

    private static void fire(Site site, String template, String idCode, String action) {
        if (TextUtils.isEmpty(template) || TextUtils.isEmpty(idCode)) return;
        final String url = RuleParser.parseUrl(template, 0, idCode, "", null);
        if (TextUtils.isEmpty(url) || !url.startsWith("http")) return;
        final String siteTitle = site.title;
        HViewerHttpClient.get(url, site.getHeaders(), new HViewerHttpClient.OnResponseListener() {
            @Override
            public void onSuccess(String contentType, Object result) {
                AppLog.append("favsync", action + " ok site=" + siteTitle + " id=" + idCode);
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                AppLog.append("favsync", action + " failed site=" + siteTitle + " id=" + idCode
                        + " error=" + (error != null ? error.getErrorCode() : -1));
            }
        });
    }
}
