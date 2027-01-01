package ml.puredark.hviewer.core;

import android.text.TextUtils;
import android.util.Base64;
import android.util.LruCache;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.ReadContext;

import org.jsoup.Jsoup;
import org.jsoup.helper.StringUtil;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ml.puredark.hviewer.beans.Category;
import ml.puredark.hviewer.beans.CategoryRule;
import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.Comment;
import ml.puredark.hviewer.beans.Picture;
import ml.puredark.hviewer.beans.Rule;
import ml.puredark.hviewer.beans.Selector;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.beans.Video;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.utils.MathUtil;
import ml.puredark.hviewer.utils.RegexValidateUtil;
import ml.puredark.hviewer.utils.StringEscapeUtils;

import static java.util.regex.Pattern.DOTALL;

/**
 * Created by PureDark on 2016/8/9.
 */

public class RuleParser {

    private static final int MAX_RECURSION_DEPTH = 4;

    /** Clues about a response body when a rule parses nothing out of it. */
    private static String responseClues(String text) {
        if (text == null) return "len=0 null";
        int len = text.length();
        String head = text.substring(0, Math.min(len, 65536));
        String lower = head.toLowerCase(Locale.ROOT);
        int start = 0;
        while (start < head.length() && Character.isWhitespace(head.charAt(start))) {
            start++;
        }
        boolean looksHtml = (start < head.length() && head.charAt(start) == '<')
                || lower.contains("<html") || lower.contains("<!doctype");
        boolean cfClue = lower.contains("cloudflare")
                || lower.contains("cf-challenge")
                || lower.contains("challenges.cloudflare.com")
                || lower.contains("just a moment")
                || lower.contains("attention required")
                || lower.contains("turnstile")
                || lower.contains("captcha");
        String title = "";
        int t0 = lower.indexOf("<title");
        if (t0 >= 0) {
            int gt = lower.indexOf('>', t0);
            int t1 = gt >= 0 ? lower.indexOf("</title>", gt) : -1;
            if (gt >= 0 && t1 > gt) {
                String rawTitle = head.substring(gt + 1, Math.min(t1, gt + 1 + 256));
                title = rawTitle.replaceAll("\\s+", " ").trim();
                if (title.length() > 80) title = title.substring(0, 80);
            }
        }
        String rawSnippet = head.substring(start, Math.min(head.length(), start + 256));
        String snippet = rawSnippet.replaceAll("\\s+", " ").trim();
        if (snippet.length() > 120) snippet = snippet.substring(0, 120);
        return "len=" + len + " json=" + isJson(text) + " html=" + looksHtml
                + " cfClue=" + cfClue
                + (title.isEmpty() ? "" : " title=\"" + title + "\"")
                + " head=\"" + snippet + "\"";
    }

    private static void logEmptyResult(String kind, String text, String sourceUrl, String extra) {
        AppLog.append("rule", kind + " parsed empty"
                + (extra != null && !extra.isEmpty() ? " " + extra : "")
                + " url=" + AppLog.safeUrl(sourceUrl) + " " + responseClues(text));
    }

    private static void logParseFailure(String where, String sourceUrl, Throwable e) {
        AppLog.append("rule", where + " failed url=" + AppLog.safeUrl(sourceUrl)
                + " " + (e != null
                        ? e.getClass().getSimpleName() + ": " + e.getMessage() : "unknown"));
    }

    private static final Pattern URL_PARAM_SIMPLE = Pattern.compile("\\{([^{}]*?):([^{}]*?)\\}", DOTALL);
    private static final Pattern URL_PARAM_NESTED = Pattern.compile("\\{([^{}]*?):([^{}]*?\\{[^{}]*?\\}[^{}]*?)\\}", DOTALL);
    private static final Pattern URL_PARAM_JSON = Pattern.compile("\\{(json):(.*)\\}", DOTALL);

    private static final Pattern URL_REPLACE_PAGE_STR = Pattern.compile("\\{pageStr:(.*?\\{.*?\\}.*?)\\}");
    private static final Pattern URL_REPLACE_PAGE = Pattern.compile("\\{page:.*?\\}");
    private static final Pattern URL_REPLACE_KEYWORD = Pattern.compile("\\{keyword:.*?\\}");
    private static final Pattern URL_REPLACE_ID_CODE = Pattern.compile("\\{idCode:\\}");
    private static final Pattern URL_REPLACE_DATE = Pattern.compile("\\{date:.*?\\}");
    private static final Pattern URL_REPLACE_TIME = Pattern.compile("\\{time:.*?\\}");

    private static final Pattern NON_DIGIT_PATTERN = Pattern.compile("[^0-9]");
    private static final Pattern RATING_DECIMAL_PATTERN = Pattern.compile("\\d+(\\.\\d+)?");
    private static final Pattern VIDEO_URL_PATTERN = Pattern.compile(
            "https?://[^\"'<>\\s\\\\]+?\\.(?:m3u8|mp4|webm|flv|mov|mkv)(?:\\?[^\"'<>\\s\\\\]*)?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VIDEO_URL_ESCAPED_PATTERN = Pattern.compile(
            "https?:\\\\/\\\\/[^\"'<>\\s]+?\\.(?:m3u8|mp4|webm|flv|mov|mkv)(?:\\?[^\"'<>\\s]*)?",
            Pattern.CASE_INSENSITIVE);

    private static final LruCache<String, Pattern> PATTERN_CACHE_DEFAULT = new LruCache<>(256);
    private static final LruCache<String, Pattern> PATTERN_CACHE_DOTALL = new LruCache<>(256);
    private static final LruCache<String, JsonPath> JSON_PATH_CACHE = new LruCache<>(128);

    private static Pattern compilePattern(String regex, int flags) {
        if (regex == null) return null;
        LruCache<String, Pattern> cache = (flags == DOTALL) ? PATTERN_CACHE_DOTALL : PATTERN_CACHE_DEFAULT;
        Pattern cached = cache.get(regex);
        if (cached != null) return cached;
        Pattern compiled = (flags == 0) ? Pattern.compile(regex) : Pattern.compile(regex, flags);
        cache.put(regex, compiled);
        return compiled;
    }

    private static JsonPath compileJsonPath(String path) {
        if (path == null) return null;
        JsonPath cached = JSON_PATH_CACHE.get(path);
        if (cached != null) return cached;
        JsonPath compiled = JsonPath.compile(path);
        JSON_PATH_CACHE.put(path, compiled);
        return compiled;
    }

    private static String applyReplacement(String template, Matcher matcher) {
        if (template == null) return null;
        if (template.indexOf('$') < 0) return template;
        StringBuilder sb = new StringBuilder(template.length());
        int len = template.length();
        int groupCount = matcher.groupCount();
        for (int i = 0; i < len; i++) {
            char c = template.charAt(i);
            if (c == '$' && i + 1 < len) {
                int j = i + 1;
                if (template.charAt(j) >= '0' && template.charAt(j) <= '9') {
                    int num = 0;
                    while (j < len && template.charAt(j) >= '0' && template.charAt(j) <= '9') {
                        int next = num * 10 + (template.charAt(j) - '0');
                        if (next > groupCount) break;
                        num = next;
                        j++;
                    }
                    if (num >= 1 && num <= groupCount) {
                        String rep = matcher.group(num);
                        if (rep != null) sb.append(rep);
                        i = j - 1;
                        continue;
                    }
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    private static ReadContext toReadContext(Object source) {
        if (source instanceof ReadContext) {
            return (ReadContext) source;
        }
        if (source instanceof JsonElement) {
            return JsonPath.parse(source);
        }
        return null;
    }

    public static Map<String, String> parseUrl(String url) {
        Map<String, String> map = new HashMap<>();
        if (TextUtils.isEmpty(url))
            return map;
        Matcher matcher = URL_PARAM_SIMPLE.matcher(url);
        while (matcher.find()) {
            map.put(matcher.group(1), matcher.group(2));
        }
        Matcher matcher2 = URL_PARAM_NESTED.matcher(url);
        while (matcher2.find()) {
            map.put(matcher2.group(1), matcher2.group(2));
        }
        Matcher matcher3 = URL_PARAM_JSON.matcher(url);
        while (matcher3.find()) {
            map.put(matcher3.group(1), matcher3.group(2));
        }
        return map;
    }

    public static String parseUrl(String url, int page, String idCode, String keyword, Object[] objs){
        return parseUrl(url, page, idCode, keyword, objs, false);
    }

    public static String parseUrl(String url, int page, String idCode, String keyword, Object[] objs, boolean getJsonParams) {
        if (url == null)
            return null;
        Map<String, String> matchResult = RuleParser.parseUrl(url);
        if(getJsonParams && !matchResult.containsKey("json"))
            return null;
        String result = (getJsonParams) ? matchResult.get("json") : url;
        if (result == null)
            return null;
        String pageStr = matchResult.get("page");
        int startPage = 0;
        int pageStep = 1;
        long pageValue = page;
        boolean usedIdCursor = false;
        try {
            if ("minid".equals(pageStr) && objs != null) {
                long min = Long.MAX_VALUE;
                for (Object obj : objs) {
                    if (obj instanceof Collection) {
                        String cid = ((Collection) obj).idCode;
                        if (cid != null) {
                            String digits = NON_DIGIT_PATTERN.matcher(cid).replaceAll("");
                            if (!digits.isEmpty()) {
                                try {
                                    min = Math.min(min, Long.parseLong(digits));
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                    } else if (obj instanceof Picture) {
                        min = Math.min(min, ((Picture) obj).pid);
                    }
                }
                if (min != Long.MAX_VALUE) {
                    pageValue = min;
                    usedIdCursor = true;
                }
            } else if ("maxid".equals(pageStr) && objs != null) {
                long max = Long.MIN_VALUE;
                for (Object obj : objs) {
                    if (obj instanceof Collection) {
                        String cid = ((Collection) obj).idCode;
                        if (cid != null) {
                            String digits = NON_DIGIT_PATTERN.matcher(cid).replaceAll("");
                            if (!digits.isEmpty()) {
                                try {
                                    max = Math.max(max, Long.parseLong(digits));
                                } catch (NumberFormatException ignored) {
                                }
                            }
                        }
                    } else if (obj instanceof Picture) {
                        max = Math.max(max, ((Picture) obj).pid);
                    }
                }
                if (max != Long.MIN_VALUE) {
                    pageValue = max;
                    usedIdCursor = true;
                }
            } else if (pageStr != null) {
                String[] pageStrs = pageStr.split(":");
                if (pageStrs.length > 1) {
                    pageStep = Integer.parseInt(pageStrs[1]);
                    startPage = Integer.parseInt(pageStrs[0]);
                } else {
                    pageStep = 1;
                    startPage = Integer.parseInt(pageStr);
                }
            }
        } catch (NumberFormatException e) {
        }
        long realPage;
        if (usedIdCursor) {
            realPage = pageValue;
        } else {
            if (pageValue < startPage)
                pageValue = startPage;
            realPage = pageValue + (pageValue - startPage) * (pageStep - 1L);
        }
        String pageStrVal = matchResult.get("pageStr");
        String pageReplacement = (!usedIdCursor && realPage == startPage || pageStrVal == null)
                ? "" : Matcher.quoteReplacement(pageStrVal);
        String keywordReplacement = (keyword != null) ? Matcher.quoteReplacement(keyword) : "";
        String idCodeReplacement = (idCode != null) ? Matcher.quoteReplacement(idCode) : "";
        result = URL_REPLACE_PAGE_STR.matcher(result).replaceAll(pageReplacement);
        result = URL_REPLACE_PAGE.matcher(result).replaceAll(String.valueOf(realPage));
        result = URL_REPLACE_KEYWORD.matcher(result).replaceAll(keywordReplacement);
        result = URL_REPLACE_ID_CODE.matcher(result).replaceAll(idCodeReplacement);
        if (matchResult.containsKey("date")) {
            String dateStr = matchResult.get("date");
            if (dateStr != null) {
                int index = dateStr.lastIndexOf(':');
                Calendar calendar = Calendar.getInstance();
                SimpleDateFormat dateFormat = null;
                try {
                    if (index > 0) {
                        String firstParam = dateStr.substring(0, index);
                        String lastParam = dateStr.substring(index + 1);
                        int offset = Integer.parseInt(lastParam);
                        calendar.add(Calendar.DAY_OF_MONTH, offset);
                        dateFormat = new SimpleDateFormat(firstParam, Locale.US);
                    } else {
                        dateFormat = new SimpleDateFormat(dateStr, Locale.US);
                    }
                } catch (Exception e) {
                    try {
                        dateFormat = new SimpleDateFormat(dateStr, Locale.US);
                    } catch (Exception ignored) {
                    }
                }
                if (dateFormat != null) {
                    String currDate = dateFormat.format(calendar.getTime());
                    result = URL_REPLACE_DATE.matcher(result).replaceAll(Matcher.quoteReplacement(currDate));
                }
            }
        }
        if (matchResult.containsKey("time")) {
            String timeStr = matchResult.get("time");
            if (timeStr != null) {
                int index = timeStr.lastIndexOf(':');
                Calendar calendar = Calendar.getInstance();
                SimpleDateFormat dateFormat = null;
                try {
                    if (index > 0) {
                        String firstParam = timeStr.substring(0, index);
                        String lastParam = timeStr.substring(index + 1);
                        int offset = Integer.parseInt(lastParam);
                        dateFormat = new SimpleDateFormat(firstParam, Locale.US);
                        calendar.add(Calendar.SECOND, offset);
                    } else {
                        dateFormat = new SimpleDateFormat(timeStr, Locale.US);
                    }
                } catch (Exception e) {
                    try {
                        dateFormat = new SimpleDateFormat(timeStr, Locale.US);
                    } catch (Exception ignored) {
                    }
                }
                if (dateFormat != null) {
                    String currTime = dateFormat.format(calendar.getTime());
                    result = URL_REPLACE_TIME.matcher(result).replaceAll(Matcher.quoteReplacement(currTime));
                }
            }
        }
        return result;
    }

    public static boolean isJson(String string) {
        if (string == null)
            return false;
        int len = string.length();
        for (int i = 0; i < len; i++) {
            char c = string.charAt(i);
            if (!Character.isWhitespace(c)) {
                return c == '{' || c == '[';
            }
        }
        return false;
    }

    public static JsonArray getJsonArray(ReadContext ctx, String jsonPaths) {
        JsonArray items = new JsonArray();
        if (ctx == null || TextUtils.isEmpty(jsonPaths))
            return items;
        String[] paths = jsonPaths.split(",");
        for (int i = 0; i < paths.length; i++) {
            JsonElement element;
            try {
                element = ctx.read(compileJsonPath(paths[i]), JsonElement.class);
            } catch (Exception e) {
                try {
                    if (paths.length > i + 1) {
                        element = ctx.read(compileJsonPath(paths[i] + "," + paths[i + 1]), JsonElement.class);
                        i++;
                    } else {
                        AppLog.append("rule", "getJsonArray path[" + i + "]=" + paths[i]
                                + " failed " + e.getClass().getSimpleName()
                                + ": " + e.getMessage());
                        continue;
                    }
                } catch (Exception e1) {
                    AppLog.append("rule", "getJsonArray path[" + i + "]=" + paths[i]
                            + " failed " + e1.getClass().getSimpleName()
                            + ": " + e1.getMessage());
                    continue;
                }
            }
            if (element == null || element.isJsonNull())
                continue;
            if (element instanceof JsonArray) {
                items.addAll(element.getAsJsonArray());
            } else {
                items.add(element);
            }
        }
        return items;
    }

    public static List<Collection> getCollections(List<Collection> collections, String text, Rule rule, String sourceUrl) {
        return getCollections(collections, text, rule, sourceUrl, false, 0);
    }

    public static List<Collection> getCollections(List<Collection> collections, String text, Rule rule, String sourceUrl, boolean noRegex) {
        return getCollections(collections, text, rule, sourceUrl, noRegex, 0);
    }

    private static List<Collection> getCollections(List<Collection> collections, String text, Rule rule, String sourceUrl, boolean noRegex, int depth) {
        if (collections == null || TextUtils.isEmpty(text) || rule == null || rule.item == null || depth > MAX_RECURSION_DEPTH) {
            if (depth == 0) {
                logEmptyResult("collections", text, sourceUrl,
                        "reason=guard collectionsNull=" + (collections == null)
                                + " ruleNull=" + (rule == null)
                                + " itemNull=" + (rule == null || rule.item == null));
            }
            return collections;
        }
        final int initialSize = collections.size();
        try {
            Iterable items;
            Pattern itemPattern = (!noRegex && rule.item.regex != null) ? compilePattern(rule.item.regex, 0) : null;
            if (!isJson(text)) {
                if (TextUtils.isEmpty(rule.item.selector)) {
                    if (depth == 0)
                        logEmptyResult("collections", text, sourceUrl, "reason=emptyItemSelector");
                    return collections;
                }
                Document doc = Jsoup.parse(text);
                items = doc.select(rule.item.selector);
                for (Object item : items) {
                    String itemStr;
                    if (item instanceof Element) {
                        itemStr = extractElementValue((Element) item, rule.item);
                    } else
                        continue;
                    if (itemPattern != null) {
                        Matcher matcher = itemPattern.matcher(itemStr);
                        if (!matcher.find()) {
                            continue;
                        } else if (matcher.groupCount() >= 1) {
                            if (rule.item.replacement != null) {
                                itemStr = applyReplacement(rule.item.replacement, matcher);
                            } else {
                                itemStr = matcher.group(1);
                            }
                        }
                    }
                    if (rule.item.path != null && isJson(itemStr)) {
                        collections = getCollections(collections, itemStr, rule, sourceUrl, true, depth + 1);
                    } else {
                        Collection collection = new Collection(collections.size() + 1);
                        collection = getCollectionDetail(collection, item, rule, sourceUrl);
                        collections.add(collection);
                    }
                }
            } else {
                if (TextUtils.isEmpty(rule.item.path)) {
                    if (depth == 0)
                        logEmptyResult("collections", text, sourceUrl, "reason=emptyItemPath");
                    return collections;
                }
                ReadContext ctx = JsonPath.parse(text);
                items = getJsonArray(ctx, rule.item.path);
                for (Object item : items) {
                    String itemStr;
                    if (item instanceof JsonElement)
                        itemStr = item.toString();
                    else
                        continue;
                    if (itemPattern != null) {
                        Matcher matcher = itemPattern.matcher(itemStr);
                        if (!matcher.find()) {
                            continue;
                        } else if (matcher.groupCount() >= 1) {
                            if (rule.item.replacement != null) {
                                itemStr = applyReplacement(rule.item.replacement, matcher);
                            } else {
                                itemStr = matcher.group(1);
                            }
                        }
                    }
                    if (rule.item.selector != null && !isJson(itemStr)) {
                        collections = getCollections(collections, itemStr, rule, sourceUrl, true, depth + 1);
                    } else {
                        Collection collection = new Collection(collections.size() + 1);
                        collection = getCollectionDetail(collection, item, rule, sourceUrl);
                        collections.add(collection);
                    }
                }
            }
        } catch (Exception e) {
            logParseFailure("getCollections", sourceUrl, e);
        }
        if (depth == 0) {
            int added = collections.size() - initialSize;
            if (added <= 0) {
                logEmptyResult("collections", text, sourceUrl,
                        "selector=" + rule.item.selector + " path=" + rule.item.path);
            } else {
                AppLog.append("rule", "collections ok count=" + added
                        + " url=" + AppLog.safeUrl(sourceUrl)
                        + " len=" + (text != null ? text.length() : 0));
            }
        }
        return collections;
    }

    public static Collection getCollectionDetail(Collection collection, String text, Rule rule, String sourceUrl) {
        if (collection == null || rule == null || TextUtils.isEmpty(text))
            return collection;
        try {
            if (rule.item != null && rule.pictureRule != null && rule.pictureRule.item != null) {
                List<Collection> collections = getCollections(new ArrayList<>(), text, rule, sourceUrl);
                if (!collections.isEmpty()) {
                    collection.replace(collections.get(0));
                }
            } else {
                if (!isJson(text)) {
                    Document element = Jsoup.parse(text);
                    collection = getCollectionDetail(collection, element, rule, sourceUrl);
                } else {
                    JsonElement elemet = JsonParser.parseString(text);
                    collection = getCollectionDetail(collection, elemet, rule, sourceUrl);
                }
                if (collection != null && TextUtils.isEmpty(collection.title)
                        && (collection.pictures == null || collection.pictures.isEmpty())
                        && (collection.videos == null || collection.videos.isEmpty())) {
                    logEmptyResult("collectionDetail", text, sourceUrl, "noTitleNoPicturesNoVideos");
                }
            }
        } catch (Exception e) {
            logParseFailure("getCollectionDetail", sourceUrl, e);
        }
        return collection;
    }

    public static Collection getCollectionDetail(Collection collection, Object source, Rule rule, String sourceUrl) throws Exception {
        if (collection == null || source == null || rule == null)
            return collection;

        String idCode = parseSingleProperty(source, rule.idCode, sourceUrl, false);

        String title = parseSingleProperty(source, rule.title, sourceUrl, false);

        String uploader = parseSingleProperty(source, rule.uploader, sourceUrl, false);

        String cover = parseSingleProperty(source, rule.cover, sourceUrl, true);

        String category = parseSingleProperty(source, rule.category, sourceUrl, false);

        String datetime = parseSingleProperty(source, rule.datetime, sourceUrl, false);

        String description = parseSingleProperty(source, rule.description, sourceUrl, false);

        if (source instanceof Element && !TextUtils.isEmpty(description)) {
            try {
                Element element = Jsoup.parse(description);
                element.select("iframe").remove();
                element.select("script").remove();
                description = element.select("body").html();
            } catch (Exception e) {
                logParseFailure("getCollectionDetail.description", sourceUrl, e);
            }
        }

        String ratingStr = parseSingleProperty(source, rule.rating, sourceUrl, false);

        float rating = 0;

        if (!TextUtils.isEmpty(ratingStr)) {
            if (RATING_DECIMAL_PATTERN.matcher(ratingStr).matches()) {
                rating = Float.parseFloat(ratingStr);
            } else if (StringUtil.isNumeric(ratingStr)) {
                rating = Float.parseFloat(ratingStr);
            } else {
                String result = MathUtil.computeString(ratingStr);
                try {
                    rating = (TextUtils.isEmpty(result) || result.contains("NaN")) ? 0 : Float.parseFloat(result);
                } catch (NumberFormatException e) {
                    rating = Math.min(ratingStr.replace(" ", "").length(), 5);
                }
            }
        }

        Iterable temp;

        List<Tag> tags = new ArrayList<>();
        if (rule.tagRule != null && rule.tagRule.item != null) {
            temp = parseItemMatchAll(source, rule.tagRule.item, sourceUrl);
            for (Object element : temp) {
                String tagTitle = parseSingleProperty(element, rule.tagRule.title, sourceUrl, false);
                String tagUrl = parseSingleProperty(element, rule.tagRule.url, sourceUrl, true);
                if (TextUtils.isEmpty(tagUrl))
                    tagUrl = null;
                tags.add(new Tag(tags.size() + 1, tagTitle, tagUrl));
            }
        } else if (rule.tags != null) {
            List<String> tagStrs = parseSinglePropertyMatchAll(source, rule.tags, sourceUrl, false);
            for (String tagStr : tagStrs) {
                if (!TextUtils.isEmpty(tagStr))
                    tags.add(new Tag(tags.size() + 1, tagStr));
            }
        }

        List<Picture> pictures = new ArrayList<>();

        Selector pictureId = null, pictureItem = null, pictureThumbnail = null, pictureUrl = null, pictureHighRes = null;
        if (rule.pictureRule != null && rule.pictureRule.url != null && rule.pictureRule.thumbnail != null) {
            pictureId = rule.pictureRule.id;
            pictureItem = rule.pictureRule.item;
            pictureThumbnail = rule.pictureRule.thumbnail;
            pictureUrl = rule.pictureRule.url;
            pictureHighRes = rule.pictureRule.highRes;
        } else if (rule.pictureUrl != null && rule.pictureThumbnail != null) {
            pictureId = rule.pictureId;
            pictureItem = rule.item;
            pictureThumbnail = rule.pictureThumbnail;
            pictureUrl = rule.pictureUrl;
            pictureHighRes = rule.pictureHighRes;
        }

        if (pictureUrl != null && pictureThumbnail != null) {
            if (pictureItem != null) {
                temp = parseItemMatchAll(source, pictureItem, sourceUrl);
                for (Object element : temp) {
                    String pId = parseSingleProperty(element, pictureId, sourceUrl, false);
                    int pid;
                    try {
                        pid = Integer.parseInt(pId);
                    } catch (Exception e) {
                        pid = 0;
                    }
                    pid = (pid != 0) ? pid : (pictures.size() > 0) ? pictures.get(pictures.size() - 1).pid + 1 : pictures.size() + 1;
                    String pUrl = parseSingleProperty(element, pictureUrl, sourceUrl, true);
                    String PHighRes = parseSingleProperty(element, pictureHighRes, sourceUrl, true);
                    String pThumbnail = parseSingleProperty(element, pictureThumbnail, sourceUrl, true);
                    // Ad/nav boxes injected into galleries link back to the
                    // gallery page itself; a "picture" whose url and
                    // thumbnail are both the source page can never render.
                    if (pUrl != null && pUrl.equals(sourceUrl)
                            && pThumbnail != null && pThumbnail.equals(sourceUrl)) {
                        continue;
                    }
                    pictures.add(new Picture(pid, pUrl, pThumbnail, PHighRes, sourceUrl));
                }
            } else {
                List<String> pids = parseSinglePropertyMatchAll(source, pictureId, sourceUrl, false);
                List<String> urls = parseSinglePropertyMatchAll(source, pictureUrl, sourceUrl, true);
                List<String> thumbnails = parseSinglePropertyMatchAll(source, pictureThumbnail, sourceUrl, true);
                List<String> highReses = parseSinglePropertyMatchAll(source, pictureHighRes, sourceUrl, true);
                for (int i = 0; i < urls.size(); i++) {
                    String pId = (i < pids.size()) ? pids.get(i) : "";
                    int pid;
                    try {
                        pid = Integer.parseInt(pId);
                    } catch (Exception e) {
                        pid = 0;
                    }
                    pid = (pid != 0) ? pid : (pictures.size() > 0) ? pictures.get(pictures.size() - 1).pid + 1 : pictures.size() + 1;
                    String url = urls.get(i);
                    String thumbnail = (i < thumbnails.size()) ? thumbnails.get(i) : "";
                    String highRes = (i < highReses.size()) ? highReses.get(i) : "";
                    if (url != null && url.equals(sourceUrl)
                            && thumbnail != null && thumbnail.equals(sourceUrl)) {
                        continue;
                    }
                    pictures.add(new Picture(pid, url, thumbnail, highRes, sourceUrl));
                }
            }
        }


        List<Video> videos = new ArrayList<>();
        if (rule.videoRule != null && rule.videoRule.item != null) {
            temp = parseItemMatchAll(source, rule.videoRule.item, sourceUrl);
            for (Object element : temp) {
                String vId = parseSingleProperty(element, rule.videoRule.id, sourceUrl, false);
                int vid;
                try {
                    vid = Integer.parseInt(vId);
                } catch (Exception e) {
                    vid = 0;
                }
                vid = (vid != 0) ? vid : (videos.size() > 0) ? videos.get(videos.size() - 1).vid + 1 : videos.size() + 1;
                String vThumbnail = parseSingleProperty(element, rule.videoRule.thumbnail, sourceUrl, true);
                if (TextUtils.isEmpty(vThumbnail))
                    vThumbnail = (TextUtils.isEmpty(cover)) ? collection.cover : cover;
                String vContent = parseSingleProperty(element, rule.videoRule.content, sourceUrl, true);
                String vTitle = parseSingleProperty(element, rule.videoRule.title, sourceUrl, false);
                if (TextUtils.isEmpty(vContent)) {
                    // Empty content would open the player only to finish with a
                    // data-error toast; drop it and leave a diagnosable trace.
                    AppLog.append("rule", "video parsed empty content, skipped"
                            + " url=" + AppLog.safeUrl(sourceUrl));
                    continue;
                }
                videos.add(new Video(vid, vThumbnail, vContent, vTitle));
            }
        }

        Selector commentItem = null, commentAvatar = null, commentAuthor = null, commentDatetime = null, commentContent = null;
        List<Comment> comments = new ArrayList<>();
        if (rule.commentRule != null && rule.commentRule.item != null && rule.commentRule.content != null) {
            commentItem = rule.commentRule.item;
            commentAvatar = rule.commentRule.avatar;
            commentAuthor = rule.commentRule.author;
            commentDatetime = rule.commentRule.datetime;
            commentContent = rule.commentRule.content;
        } else if (rule.commentItem != null && rule.commentContent != null) {
            commentItem = rule.commentItem;
            commentAvatar = rule.commentAvatar;
            commentAuthor = rule.commentAuthor;
            commentDatetime = rule.commentDatetime;
            commentContent = rule.commentContent;
        }
        if (commentItem != null && commentContent != null) {
            temp = parseItemMatchAll(source, commentItem, sourceUrl);
            for (Object element : temp) {
                String cAvatar = parseSingleProperty(element, commentAvatar, sourceUrl, false);
                String cAuthor = parseSingleProperty(element, commentAuthor, sourceUrl, false);
                String cDatetime = parseSingleProperty(element, commentDatetime, sourceUrl, false);
                String cContent = parseSingleProperty(element, commentContent, sourceUrl, false);
                comments.add(new Comment(comments.size() + 1, cAvatar, cAuthor, cDatetime, cContent, sourceUrl));
            }
        }

        // Sites whose index page has no cover selector (e.g. yande.re pools)
        // can still show a cover once the gallery is parsed: use the first
        // picture's thumbnail, falling back to its full URL.
        if (TextUtils.isEmpty(cover) && pictures != null && !pictures.isEmpty()) {
            Picture first = pictures.get(0);
            cover = !TextUtils.isEmpty(first.thumbnail) ? first.thumbnail : first.url;
        }

        if (!TextUtils.isEmpty(idCode))
            collection.idCode = idCode;
        if (!TextUtils.isEmpty(title))
            collection.title = title;
        if (!TextUtils.isEmpty(uploader))
            collection.uploader = uploader;
        if (!TextUtils.isEmpty(cover))
            collection.cover = cover;
        if (!TextUtils.isEmpty(category))
            collection.category = category;
        if (!TextUtils.isEmpty(datetime))
            collection.datetime = datetime;
        if (!TextUtils.isEmpty(description))
            collection.description = description;
        if (rating > 0)
            collection.rating = rating;
        if (!TextUtils.isEmpty(sourceUrl))
            collection.referer = sourceUrl;
        if (tags != null && tags.size() > 0)
            collection.tags = tags;
        if (pictures != null && pictures.size() > 0)
            collection.pictures = pictures;
        if (videos != null && videos.size() > 0)
            collection.videos = videos;
        if (comments != null && comments.size() > 0)
            collection.comments = comments;
        return collection;
    }

    public static List<Object> parseItemMatchAll(Object source, Selector selector, String sourceUrl) throws Exception {
        List<Object> items = new ArrayList<>();

        if (selector != null) {
            String prop;
            Pattern regexPattern = compilePattern(selector.regex, 0);
            if (source instanceof Element) {
                if (TextUtils.isEmpty(selector.selector))
                    return items;
                Elements temp = ("this".equals(selector.selector)) ? new Elements((Element) source) : ((Element) source).select(selector.selector);
                if (temp != null) {
                    boolean doJsonParse = !TextUtils.isEmpty(selector.path);
                    for (Element elem : temp) {
                        if (doJsonParse) {
                            prop = extractElementValue(elem, selector);
                            List<String> props = getPropertyAfterRegex(new ArrayList<>(), prop, selector, sourceUrl, false);
                            for(String string : props){
                                ReadContext ctx = JsonPath.parse(string);
                                JsonArray jsonArray = getJsonArray(ctx, selector.path);
                                for(JsonElement jsonElem : jsonArray){
                                    items.add(jsonElem);
                                }
                            }
                        } else {
                            if (regexPattern != null) {
                                Matcher matcher = regexPattern.matcher(elem.toString());
                                if (!matcher.find()) {
                                    continue;
                                }
                            }
                            items.add(elem);
                        }
                    }
                }
            } else {
                ReadContext ctx = toReadContext(source);
                if (ctx != null && !TextUtils.isEmpty(selector.path)) {
                    JsonArray temp = getJsonArray(ctx, selector.path);
                    if (temp != null) {
                        boolean doDocument = !TextUtils.isEmpty(selector.selector);
                        for (JsonElement item : temp) {
                            if (doDocument) {
                                try {
                                    if (item instanceof JsonPrimitive)
                                        prop = item.getAsString();
                                    else
                                        continue;
                                    Elements elements = ("this".equals(selector.selector)) ? new Elements(Jsoup.parse(prop)) : Jsoup.parse(prop).select(selector.selector);
                                    items.addAll(elements);
                                } catch (Exception e) {
                                    logParseFailure("parseItemMatchAll", sourceUrl, e);
                                }
                            } else {
                                if (regexPattern != null) {
                                    Matcher matcher = regexPattern.matcher(item.toString());
                                    if (!matcher.find()) {
                                        continue;
                                    }
                                }
                                items.add(item);
                            }
                        }
                    }
                }
            }
        }
        return items;
    }

    private static String extractElementValue(Element elem, Selector selector) {
        if (elem == null) return "";
        String fun = selector != null ? selector.fun : null;
        if ("attr".equals(fun)) {
            return (selector.param != null) ? elem.attr(selector.param) : "";
        } else if ("html".equals(fun)) {
            return elem.html();
        } else if ("text".equals(fun)) {
            return elem.text();
        } else if ("ownText".equals(fun)) {
            return elem.ownText();
        } else if ("data".equals(fun)) {
            return elem.data();
        } else {
            return elem.toString();
        }
    }

    private static String extractElementsValue(Elements elements, Selector selector) {
        if (elements == null || elements.isEmpty()) return "";
        String fun = selector != null ? selector.fun : null;
        if ("attr".equals(fun)) {
            return (selector.param != null) ? elements.attr(selector.param) : "";
        } else if ("html".equals(fun)) {
            return elements.html();
        } else if ("text".equals(fun)) {
            return elements.text();
        } else if ("ownText".equals(fun)) {
            Element first = elements.first();
            return first != null ? first.ownText() : "";
        } else if ("data".equals(fun)) {
            Element first = elements.first();
            return first != null ? first.data() : "";
        } else {
            return elements.toString();
        }
    }

    /**
     * Generic pipe-chained selector value transforms:
     * trim | lower | upper | reverse | base64Decode | base64UrlDecode | base64Encode |
     * urlDecode | urlEncode | htmlUnescape | jsonUnescape | md5 |
     * prepend:<str> | append:<str> | replace:<old>=><new> | split:<delim>:<idx>
     */
    public static String applyTransform(String value, String transformSpec) {
        if (value == null || TextUtils.isEmpty(transformSpec)) return value;
        String current = value;
        for (String rawOp : transformSpec.split("\\|")) {
            String op = rawOp.trim();
            if (op.isEmpty()) continue;
            try {
                if ("trim".equalsIgnoreCase(op)) {
                    current = current.trim();
                } else if ("lower".equalsIgnoreCase(op)) {
                    current = current.toLowerCase(Locale.ROOT);
                } else if ("upper".equalsIgnoreCase(op)) {
                    current = current.toUpperCase(Locale.ROOT);
                } else if ("reverse".equalsIgnoreCase(op)) {
                    current = new StringBuilder(current).reverse().toString();
                } else if ("base64Decode".equalsIgnoreCase(op)) {
                    byte[] decoded = Base64.decode(current.trim(), Base64.DEFAULT);
                    current = new String(decoded, StandardCharsets.UTF_8);
                } else if ("base64UrlDecode".equalsIgnoreCase(op)) {
                    byte[] decoded = Base64.decode(current.trim(), Base64.URL_SAFE | Base64.NO_PADDING);
                    current = new String(decoded, StandardCharsets.UTF_8);
                } else if ("base64Encode".equalsIgnoreCase(op)) {
                    current = Base64.encodeToString(current.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
                } else if ("urlDecode".equalsIgnoreCase(op)) {
                    current = URLDecoder.decode(current, "UTF-8");
                } else if ("urlEncode".equalsIgnoreCase(op)) {
                    current = URLEncoder.encode(current, "UTF-8");
                } else if ("htmlUnescape".equalsIgnoreCase(op)) {
                    current = StringEscapeUtils.unescapeHtml(current);
                } else if ("jsonUnescape".equalsIgnoreCase(op)) {
                    current = unescapeJsonString(current);
                } else if ("md5".equalsIgnoreCase(op)) {
                    MessageDigest md = MessageDigest.getInstance("MD5");
                    byte[] digest = md.digest(current.getBytes(StandardCharsets.UTF_8));
                    StringBuilder hex = new StringBuilder(digest.length * 2);
                    for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b));
                    current = hex.toString();
                } else if (op.startsWith("prepend:")) {
                    current = op.substring("prepend:".length()) + current;
                } else if (op.startsWith("append:")) {
                    current = current + op.substring("append:".length());
                } else if (op.startsWith("replace:")) {
                    String args = op.substring("replace:".length());
                    int sep = args.indexOf("=>");
                    if (sep > 0) {
                        current = current.replace(args.substring(0, sep), args.substring(sep + 2));
                    }
                } else if (op.startsWith("split:")) {
                    String args = op.substring("split:".length());
                    int lastColon = args.lastIndexOf(':');
                    if (lastColon > 0 && lastColon + 1 < args.length()) {
                        String delim = args.substring(0, lastColon);
                        int idx = Integer.parseInt(args.substring(lastColon + 1).trim());
                        String[] parts = current.split(Pattern.quote(delim), -1);
                        if (idx < 0) idx = parts.length + idx;
                        if (idx >= 0 && idx < parts.length) {
                            current = parts[idx];
                        }
                    }
                }
            } catch (Exception e) {
                AppLog.append("rule", "transform '" + op + "' failed: "
                        + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
        return current;
    }

    private static String unescapeJsonString(String input) {
        if (input == null || input.indexOf('\\') < 0) return input;
        StringBuilder sb = new StringBuilder(input.length());
        int len = input.length();
        for (int i = 0; i < len; i++) {
            char c = input.charAt(i);
            if (c == '\\' && i + 1 < len) {
                char next = input.charAt(i + 1);
                if (next == 'u' && i + 5 < len) {
                    try {
                        sb.append((char) Integer.parseInt(input.substring(i + 2, i + 6), 16));
                        i += 5;
                        continue;
                    } catch (NumberFormatException ignored) {}
                } else if (next == '/') { sb.append('/'); i++; continue; }
                else if (next == '"') { sb.append('"'); i++; continue; }
                else if (next == '\\') { sb.append('\\'); i++; continue; }
                else if (next == 'n') { sb.append('\n'); i++; continue; }
                else if (next == 'r') { sb.append('\r'); i++; continue; }
                else if (next == 't') { sb.append('\t'); i++; continue; }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    public static String parseSingleProperty(Object source, Selector selector, String sourceUrl, boolean isUrl) throws Exception {
        List<String> props = parseSinglePropertyMatchAll(source, selector, sourceUrl, isUrl);
        return (props.size() > 0) ? props.get(0) : "";
    }

    public static List<String> parseSinglePropertyMatchAll(Object source, Selector selector, String sourceUrl, boolean isUrl) throws Exception {
        List<String> props = new ArrayList<>();

        if (selector != null) {
            String prop;
            if (source instanceof Element) {
                if (TextUtils.isEmpty(selector.selector))
                    return props;
                Elements temp = ("this".equals(selector.selector)) ? new Elements((Element) source) : ((Element) source).select(selector.selector);
                if (temp != null) {
                    boolean doJsonParse = !TextUtils.isEmpty(selector.path);
                    for (Element elem : temp) {
                        prop = extractElementValue(elem, selector);
                        if (doJsonParse)
                            props = getPropertyAfterRegex(props, prop, selector, sourceUrl, false, false);
                        else
                            props = getPropertyAfterRegex(props, prop, selector, sourceUrl, isUrl, true);
                    }
                    if (doJsonParse) {
                        List<String> jsonProps = new ArrayList<>();
                        for (int i = 0; i < props.size(); i++) {
                            prop = props.get(i);
                            if (TextUtils.isEmpty(prop)) continue;
                            try {
                                ReadContext ctx = JsonPath.parse(prop);
                                JsonArray tempArray = getJsonArray(ctx, selector.path);
                                if (tempArray.size() > 0) {
                                    JsonElement tempItem = tempArray.get(0);
                                    if (tempItem instanceof JsonPrimitive)
                                        prop = tempItem.getAsString();
                                    else
                                        prop = tempItem.toString();
                                    if (!TextUtils.isEmpty(selector.transform)) {
                                        prop = applyTransform(prop, selector.transform);
                                    }
                                    if (!TextUtils.isEmpty(prop)) {
                                        prop = prop.trim();
                                        if (isUrl && !TextUtils.isEmpty(prop))
                                            prop = RegexValidateUtil.getAbsoluteUrlFromRelative(prop, sourceUrl);
                                        if (!TextUtils.isEmpty(prop)) {
                                            jsonProps.add(StringEscapeUtils.unescapeHtml(prop.trim()));
                                        }
                                    }
                                }
                            } catch (Exception e) {
                                logParseFailure("parseSinglePropertyMatchAll.jsonPath", sourceUrl, e);
                            }
                        }
                        props = jsonProps;
                    }
                }
            } else {
                ReadContext ctx = toReadContext(source);
                if (ctx != null && !TextUtils.isEmpty(selector.path)) {
                    JsonArray temp = getJsonArray(ctx, selector.path);
                    if (temp != null) {
                        boolean doDocument = !TextUtils.isEmpty(selector.selector);
                        for (JsonElement item : temp) {
                            if (item instanceof JsonPrimitive)
                                prop = item.getAsString();
                            else
                                prop = item.toString();
                            if (doDocument) {
                                try {
                                    Elements element = ("this".equals(selector.selector)) ? new Elements(Jsoup.parse(prop)) : Jsoup.parse(prop).select(selector.selector);
                                    prop = extractElementsValue(element, selector);
                                    if (!TextUtils.isEmpty(prop))
                                        props = getPropertyAfterRegex(props, prop, selector, sourceUrl, isUrl, true);
                                } catch (Exception e) {
                                    logParseFailure("parseSinglePropertyMatchAll.document", sourceUrl, e);
                                }
                            } else if (!TextUtils.isEmpty(prop) && !"null".equals(prop.trim())) {
                                props = getPropertyAfterRegex(props, prop, selector, sourceUrl, isUrl, true);
                            }
                        }
                    }
                }
            }
        }
        return props;
    }

    public static List<String> getPropertyAfterRegex(List<String> props, String prop, Selector selector, String sourceUrl, boolean isUrl) {
        boolean runTransform = selector != null
                && (TextUtils.isEmpty(selector.path) || TextUtils.isEmpty(selector.selector));
        return getPropertyAfterRegex(props, prop, selector, sourceUrl, isUrl, runTransform);
    }

    private static List<String> getPropertyAfterRegex(List<String> props, String prop, Selector selector, String sourceUrl, boolean isUrl, boolean runTransform) {
        if (prop == null)
            prop = "";
        boolean applyInlineTransform = runTransform && selector != null && !TextUtils.isEmpty(selector.transform);
        if (selector.regex != null) {
            Pattern pattern = compilePattern(selector.regex, DOTALL);
            Matcher matcher = pattern.matcher(prop);
            while (matcher.find() && matcher.groupCount() >= 1) {
                String matched;
                if (selector.replacement != null) {
                    matched = applyReplacement(selector.replacement, matcher);
                } else {
                    matched = matcher.group(1);
                }
                if (matched == null)
                    matched = "";
                if (applyInlineTransform) {
                    matched = applyTransform(matched, selector.transform);
                }
                if (isUrl) {
                    matched = matched.trim();
                    if (TextUtils.isEmpty(matched))
                        continue;
                    matched = RegexValidateUtil.getAbsoluteUrlFromRelative(matched, sourceUrl);
                }
                if (matched != null) {
                    props.add(StringEscapeUtils.unescapeHtml(matched.trim()));
                }
            }
        } else {
            if (applyInlineTransform) {
                prop = applyTransform(prop, selector.transform);
            }
            if (isUrl) {
                prop = prop.trim();
                if (!TextUtils.isEmpty(prop)) {
                    prop = RegexValidateUtil.getAbsoluteUrlFromRelative(prop, sourceUrl);
                }
            }
            if (prop != null) {
                props.add(StringEscapeUtils.unescapeHtml(prop.trim()));
            }
        }
        return props;
    }

    public static String getPictureUrl(String text, Selector selector, String sourceUrl) {
        if (TextUtils.isEmpty(text) || selector == null)
            return "";
        try {
            String result;
            if (!isJson(text)) {
                Document doc = Jsoup.parse(text);
                result = parseSingleProperty(doc, selector, sourceUrl, true);
            } else {
                JsonElement element = JsonParser.parseString(text);
                result = parseSingleProperty(element, selector, sourceUrl, true);
            }
            if (TextUtils.isEmpty(result)) {
                logEmptyResult("pictureUrl", text, sourceUrl,
                        "selector=" + selector.selector + " path=" + selector.path);
            }
            return result;
        } catch (Exception e) {
            logParseFailure("getPictureUrl", sourceUrl, e);
            return "";
        }
    }

    public static String getNextPageUrl(String text, Rule rule, String sourceUrl) {
        if (TextUtils.isEmpty(text) || rule == null || rule.nextPage == null) {
            return "";
        }
        try {
            if (!isJson(text)) {
                Document doc = Jsoup.parse(text);
                return parseSingleProperty(doc, rule.nextPage, sourceUrl, true);
            } else {
                JsonElement element = JsonParser.parseString(text);
                return parseSingleProperty(element, rule.nextPage, sourceUrl, true);
            }
        } catch (Exception e) {
            logParseFailure("getNextPageUrl", sourceUrl, e);
            return "";
        }
    }

    public static List<Category> getCategories(String text, CategoryRule rule, String sourceUrl) {
        List<Category> categories = new ArrayList<>();
        if (TextUtils.isEmpty(text) || rule == null || rule.item == null) {
            return categories;
        }
        try {
            Object root = !isJson(text) ? Jsoup.parse(text) : JsonParser.parseString(text);
            List<Object> items = parseItemMatchAll(root, rule.item, sourceUrl);
            java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
            for (Object item : items) {
                String cTitle = parseSingleProperty(item, rule.title, sourceUrl, false);
                String cUrl = parseSingleProperty(item, rule.url, sourceUrl, true);
                if (TextUtils.isEmpty(cTitle) || TextUtils.isEmpty(cUrl)) continue;
                String key = cTitle + "|" + cUrl;
                if (seen.add(key)) {
                    categories.add(new Category(categories.size() + 1, cTitle, cUrl));
                }
            }
        } catch (Exception e) {
            logParseFailure("getCategories", sourceUrl, e);
        }
        if (categories.isEmpty()) {
            logEmptyResult("categories", text, sourceUrl,
                    "selector=" + rule.item.selector + " path=" + rule.item.path);
        }
        return categories;
    }

    public static List<String> getVideoUrl(String html, String sourceUrl) {
        List<String> videoUrls = new ArrayList<>();
        if (TextUtils.isEmpty(html))
            return videoUrls;
        try {
            java.util.LinkedHashSet<String> dedup = new java.util.LinkedHashSet<>();
            Matcher matcher = VIDEO_URL_PATTERN.matcher(html);
            while (matcher.find()) {
                String videoUrl = matcher.group();
                if (TextUtils.isEmpty(videoUrl))
                    continue;
                videoUrl = RegexValidateUtil.getAbsoluteUrlFromRelative(videoUrl, sourceUrl);
                if (!TextUtils.isEmpty(videoUrl))
                    dedup.add(videoUrl);
            }
            Matcher escaped = VIDEO_URL_ESCAPED_PATTERN.matcher(html);
            while (escaped.find()) {
                String raw = escaped.group();
                if (TextUtils.isEmpty(raw))
                    continue;
                String unescaped = raw.replace("\\/", "/");
                unescaped = RegexValidateUtil.getAbsoluteUrlFromRelative(unescaped, sourceUrl);
                if (!TextUtils.isEmpty(unescaped))
                    dedup.add(unescaped);
            }
            videoUrls.addAll(dedup);
        } catch (Exception e) {
            logParseFailure("getVideoUrl", sourceUrl, e);
        }
        if (videoUrls.isEmpty()) {
            logEmptyResult("videoUrl", html, sourceUrl, null);
        }
        return videoUrls;
    }

}
