package ml.puredark.hviewer.configs;

/**
 * Created by PureDark on 2016/9/27.
 */

public class UrlConfig {
    public final static String updateUrl = "https://api.github.com/repos/Kailian5922/H-Viewer/releases/latest";
    public final static String siteSourceUrl = "https://raw.githubusercontent.com/H-Viewer-Sites/Index/master/source.json";
    public final static String ourMarketUrl = "https://hmarket.cilin.dpdns.org/source.json";
    public final static String bingApiUrl = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=%d&n=1&mkt=%s";

    public static String getBingAPIUrl() {
        // bing.ioliu.cn third-party API is dead (404); use official Bing archive,
        // random among the last 8 days.
        java.util.Random random = new java.util.Random();
        int id = random.nextInt(8);
        // Random market widens the pool beyond 8 images (each market has its own daily pick).
        String[] mkts = {"en-US", "zh-CN", "ja-JP", "de-DE", "fr-FR", "en-GB", "en-AU", "en-CA"};
        return String.format(bingApiUrl, id, mkts[random.nextInt(mkts.length)]);
    }

}
