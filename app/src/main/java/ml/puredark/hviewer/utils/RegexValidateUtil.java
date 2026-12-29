package ml.puredark.hviewer.utils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 使用正则表达式验证输入格式
 */
public class RegexValidateUtil {
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^([a-z0-9A-Z]+[-|_|\\.]?)+[a-z0-9A-Z]@([a-z0-9A-Z]+(-[a-z0-9A-Z]+)?\\.)+[a-zA-Z]{2,}$");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("^(((13[0-9])|(14[0-9])|(15([0-3]|[5-9]))|(17[0-9])|(18[0-9]))\\d{8})|(0\\d{2}-\\d{8})|(0\\d{3}-\\d{7})$");
    private static final Pattern PROTOCOL_PATTERN = Pattern.compile("\\w+://", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOST_PATTERN = Pattern.compile("https?://[^/]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern DOMAIN_PATTERN = Pattern.compile("https?://([^/]*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern CURR_DIR_PATTERN = Pattern.compile("https?://[^/?#]+(?:/[^?#]*)?/", Pattern.CASE_INSENSITIVE);
    private static final Pattern PARENT_TWO_PATTERN = Pattern.compile("(https?://[^/?#]+(?:/[^?#]*)?/).*/.*/", Pattern.CASE_INSENSITIVE);
    private static final Pattern PARENT_ONE_PATTERN = Pattern.compile("(https?://[^/?#]+(?:/[^?#]*)?/).*/", Pattern.CASE_INSENSITIVE);

    /**
     * 验证邮箱
     *
     * @param email 邮箱
     * @return
     */
    public static boolean checkEmail(String email) {
        if (email == null) return false;
        try {
            return EMAIL_PATTERN.matcher(email).matches();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 验证手机号码
     *
     * @param mobileNumber 手机号码
     * @return
     */
    public static boolean checkMobileNumber(String mobileNumber) {
        if (mobileNumber == null) return false;
        try {
            return MOBILE_PATTERN.matcher(mobileNumber).matches();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean urlHasProtocol(String url) {
        if (url == null)
            return false;
        if (url.startsWith("magnet:?"))
            return true;
        return PROTOCOL_PATTERN.matcher(url).find();
    }

    public static String getHostFromUrl(String url) {
        if (url == null) return "";
        Matcher matcher = HOST_PATTERN.matcher(url);
        if (matcher.find())
            return matcher.group();
        else
            return "";
    }

    public static String getDominFromUrl(String url) {
        if (url == null) return "";
        Matcher matcher = DOMAIN_PATTERN.matcher(url);
        if (matcher.find())
            return matcher.group(1);
        else
            return "";
    }

    public static String getCurrDirFromUrl(String url) {
        if (url == null) return "";
        Matcher matcher = CURR_DIR_PATTERN.matcher(url);
        if (matcher.find())
            return matcher.group();
        String host = getHostFromUrl(url);
        return host.isEmpty() ? "" : host + "/";
    }

    public static String getAbsoluteUrlFromRelative(String url, String host) {
        if (url == null)
            return null;
        if (url.indexOf('\\') >= 0)
            url = url.replace("\\/", "/");
        if (urlHasProtocol(url))
            return url;
        if (host == null)
            host = "";
        if (url.startsWith("//"))
            if (host.startsWith("https://"))
                return "https:" + url;
            else
                return "http:" + url;
        else if (url.startsWith("/"))
            return getHostFromUrl(host) + url;
        else if (url.startsWith("./"))
            return getCurrDirFromUrl(host) + url.substring(2);
        else if (url.startsWith("../../")) {
            Matcher matcher = PARENT_TWO_PATTERN.matcher(host);
            String prefix = (matcher.find()) ? matcher.group(1) : getHostFromUrl(host) + "/";
            return prefix + url.substring(6);
        } else if (url.startsWith("../")) {
            Matcher matcher = PARENT_ONE_PATTERN.matcher(host);
            String prefix = (matcher.find()) ? matcher.group(1) : getHostFromUrl(host) + "/";
            return prefix + url.substring(3);
        } else
            return getCurrDirFromUrl(host) + url;
    }
}
