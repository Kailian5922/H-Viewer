package ml.puredark.hviewer.helpers;

import android.content.Context;
import android.text.TextUtils;

import androidx.core.util.Pair;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ml.puredark.hviewer.beans.Collection;
import ml.puredark.hviewer.beans.CollectionGroup;
import ml.puredark.hviewer.beans.LocalCollection;
import ml.puredark.hviewer.beans.Site;
import ml.puredark.hviewer.beans.SiteGroup;
import ml.puredark.hviewer.core.RuleParser;
import ml.puredark.hviewer.dataholders.FavouriteHolder;
import ml.puredark.hviewer.dataholders.SiteHolder;
import ml.puredark.hviewer.http.HViewerHttpClient;

/**
 * Mirrors local favourite / unfavourite actions to the source site when the
 * site rule declares a favoriteAction. Fire-and-forget: failures never block
 * or roll back the local favourite, they are only logged.
 *
 * The reverse direction (favoriteAction.listUrl) pulls the account's cloud
 * favourites into the local favourites when the favourites page opens.
 */
public final class FavoriteSync {

    private static final int MAX_PAGES = 50;
    private static final int MAX_ITEMS = 2000;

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
                String body = result instanceof String ? (String) result : "";
                boolean suspect = body.contains("\"favorite\":false") && "add".equals(action)
                        || body.contains("\"favorite\":true") && "remove".equals(action)
                        || body.toLowerCase().contains("\"error\"");
                AppLog.append("favsync", action + (suspect ? " suspect" : " ok")
                        + " site=" + siteTitle + " id=" + idCode + " bodyLen=" + body.length());
            }

            @Override
            public void onFailure(HViewerHttpClient.HttpError error) {
                AppLog.append("favsync", action + " failed site=" + siteTitle + " id=" + idCode
                        + " error=" + (error != null ? error.getErrorCode() : -1));
            }
        });
    }

    /**
     * Pull cloud favourites for every installed site that declares
     * favoriteAction.listUrl and merge them into the local favourites.
     * Synchronous network + DB work: call from a background thread.
     *
     * Merge rules: dedupe by site title + idCode; items already local are
     * left untouched (including a group the user moved them to); new items
     * join the site-category favourite group while auto-classify is on, or
     * "未分类" while it is off; cloud deletions never delete local items.
     * Failures are logged and skipped. Returns how many items were added.
     */
    public static int pullCloudFavourites(Context context, FavouriteHolder holder) {
        return pullCloudFavourites(context, holder, null);
    }

    public static int pullCloudFavourites(Context context, FavouriteHolder holder,
                                          java.util.concurrent.atomic.AtomicBoolean cancelled) {
        if (context == null || holder == null) return 0;
        List<Site> sites = cloudSites(context);
        if (sites.isEmpty()) {
            AppLog.append("favsync", "pull skipped: no installed site declares favoriteAction.listUrl"
                    + " (site rule may be outdated, update it from its market source)");
            return 0;
        }
        AppLog.append("favsync", "pull start sites=" + sites.size());

        // Existing local keys (site title + idCode) and next index per group.
        Set<String> existing = new HashSet<>();
        Map<Integer, Integer> nextIndexByGid = new HashMap<>();
        for (Pair<CollectionGroup, List<LocalCollection>> pair : holder.getFavourites()) {
            if (pair == null || pair.first == null || pair.second == null) continue;
            nextIndexByGid.put(pair.first.gid, pair.second.size() + 1);
            for (LocalCollection item : pair.second) {
                if (item != null && item.site != null && !TextUtils.isEmpty(item.idCode)) {
                    existing.add(key(item.site.title, item.idCode));
                }
            }
        }

        boolean autoClassify = FavouriteHolder.isAutoClassifyEnabled(context);
        int added = 0;
        for (Site site : sites) {
            if (cancelled != null && cancelled.get()) break;
            try {
                added += pullSite(context, holder, site, existing, nextIndexByGid, autoClassify, cancelled);
            } catch (Exception e) {
                AppLog.append("favsync", "pull failed site=" + site.title + " error=" + e);
            }
        }
        if (added > 0) {
            AppLog.append("favsync", "pull merged added=" + added);
        }
        return added;
    }

    private static List<Site> cloudSites(Context context) {
        List<Site> result = new ArrayList<>();
        Set<String> seenTitles = new HashSet<>();
        SiteHolder siteHolder = new SiteHolder(context);
        try {
            for (Pair<SiteGroup, List<Site>> pair : siteHolder.getSites()) {
                if (pair == null || pair.second == null) continue;
                for (Site site : pair.second) {
                    if (site == null || site.favoriteAction == null) continue;
                    if (TextUtils.isEmpty(site.favoriteAction.listUrl)) continue;
                    if (site.indexRule == null || TextUtils.isEmpty(site.title)) continue;
                    if (!seenTitles.add(site.title)) continue;
                    result.add(site);
                }
            }
        } finally {
            siteHolder.onDestroy();
        }
        return result;
    }

    private static int parseStartPage(String template) {
        try {
            Map<String, String> matchResult = RuleParser.parseUrl(template);
            String pageStr = matchResult.get("page");
            if (pageStr != null && !pageStr.isEmpty()) {
                String[] parts = pageStr.split(":");
                if (parts.length >= 1 && !parts[0].isEmpty()) {
                    return Integer.parseInt(parts[0]);
                }
            }
        } catch (Exception ignored) {}
        return 1;
    }

    private static int pullSite(Context context, FavouriteHolder holder, Site site,
                                Set<String> existing, Map<Integer, Integer> nextIndexByGid,
                                boolean autoClassify,
                                java.util.concurrent.atomic.AtomicBoolean cancelled) {
        String template = site.favoriteAction.listUrl;
        boolean paged = template.contains("{page");
        int startPage = paged ? parseStartPage(template) : 1;
        CollectionGroup target = null;
        Set<String> seenThisPull = new HashSet<>();
        int added = 0;
        int fetched = 0;

        for (int pageOffset = 0; pageOffset < MAX_PAGES && fetched < MAX_ITEMS; pageOffset++) {
            if (cancelled != null && cancelled.get()) break;
            int page = startPage + pageOffset;
            String url = RuleParser.parseUrl(template, page, "", "", null);
            if (TextUtils.isEmpty(url) || !url.startsWith("http")) break;
            Object result = HViewerHttpClient.get(url, site.getHeaders());
            if (cancelled != null && cancelled.get()) break;
            if (!(result instanceof String) || TextUtils.isEmpty((String) result)) {
                AppLog.append("favsync", "pull empty site=" + site.title + " page=" + page);
                break;
            }
            List<Collection> items = RuleParser.getCollections(
                    new ArrayList<>(), (String) result, site.indexRule, url);
            if (items == null || items.isEmpty()) {
                AppLog.append("favsync", "pull parsed 0 items site=" + site.title
                        + " page=" + page + " bodyLen=" + ((String) result).length()
                        + (pageOffset == 0 ? " (empty list or indexRule mismatch)" : " (end of list)"));
                break;
            }

            int freshOnPage = 0;
            List<LocalCollection> toInsert = new ArrayList<>();
            for (Collection item : items) {
                if (item == null || TextUtils.isEmpty(item.idCode)) continue;
                fetched++;
                if (!seenThisPull.add(item.idCode)) continue;
                freshOnPage++;
                if (existing.contains(key(site.title, item.idCode))) continue;
                toInsert.add(new LocalCollection(item, site));
            }
            if (!toInsert.isEmpty()) {
                if (target == null) {
                    target = holder.getOrCreateGroupByTitle(autoClassify
                            ? FavouriteHolder.siteCategoryTitle(context, site)
                            : "未分类");
                    if (target == null) return added;
                }
                holder.beginTransaction();
                try {
                    for (LocalCollection local : toInsert) {
                        local.gid = target.gid;
                        int next = nextIndexByGid.containsKey(target.gid)
                                ? nextIndexByGid.get(target.gid) : 1;
                        local.index = next;
                        if (holder.addFavourite(local) >= 0) {
                            nextIndexByGid.put(target.gid, next + 1);
                            existing.add(key(site.title, local.idCode));
                            added++;
                        }
                    }
                    holder.setTransactionSuccessful();
                } finally {
                    holder.endTransaction();
                }
            }
            // A page with no new ids means the list is exhausted (or the
            // endpoint ignores paging and repeats page one).
            if (!paged || freshOnPage == 0) break;
        }
        AppLog.append("favsync", "pull ok site=" + site.title
                + " fetched=" + fetched + " added=" + added);
        return added;
    }

    private static String key(String siteTitle, String idCode) {
        return (siteTitle == null ? "" : siteTitle) + "\n" + idCode;
    }
}
