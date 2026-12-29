package ml.puredark.hviewer.dataholders;

import android.content.Context;

import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;


/**
 * Created by PureDark on 2016/8/12.
 */

public class SearchSuggestionHolder {
    private static final Object LOCK = new Object();
    private static final Type LIST_TYPE = new TypeToken<ArrayList<String>>() {}.getType();
    private static List<String> searchSuggestions;
    private final Context mContext;

    public SearchSuggestionHolder(Context context) {
        this.mContext = context.getApplicationContext();
        String searchSuggestionStr = (String) SharedPreferencesUtil.getData(this.mContext, "SearchSuggestion", "[]");
        synchronized (LOCK) {
            try {
                searchSuggestions = HViewerApplication.getGson().fromJson(searchSuggestionStr, LIST_TYPE);
            } catch (Exception e) {
                searchSuggestions = null;
            }
            if (searchSuggestions == null)
                searchSuggestions = new ArrayList<>();
            removeDuplicateLocked();
            trimSearchSuggestionLocked();
        }
    }

    private void removeDuplicateLocked() {
        if (searchSuggestions == null) {
            searchSuggestions = new ArrayList<>();
            return;
        }
        LinkedHashSet<String> deduped = new LinkedHashSet<>();
        for (String item : searchSuggestions) {
            if (item != null) deduped.add(item);
        }
        searchSuggestions = new ArrayList<>(deduped);
    }

    public void removeDuplicate() {
        synchronized (LOCK) {
            removeDuplicateLocked();
        }
    }

    public void saveSearchSuggestion() {
        synchronized (LOCK) {
            SharedPreferencesUtil.saveData(mContext, "SearchSuggestion", HViewerApplication.getGson().toJson(searchSuggestions));
        }
    }

    public void addSearchSuggestion(String item) {
        if (item == null) return;
        String trimmed = item.trim();
        if (trimmed.isEmpty()) return;
        synchronized (LOCK) {
            if (searchSuggestions == null) searchSuggestions = new ArrayList<>();
            if (!searchSuggestions.contains(trimmed)) {
                searchSuggestions.add(0, trimmed);
                trimSearchSuggestionLocked();
            }
        }
    }

    public void deleteSearchSuggestion(String item) {
        if (item == null) return;
        String trimmed = item.trim();
        synchronized (LOCK) {
            if (searchSuggestions == null) return;
            for (int i = 0, size = searchSuggestions.size(); i < size; i++) {
                if (trimmed.equals(searchSuggestions.get(i))) {
                    searchSuggestions.remove(i);
                    size--;
                    i--;
                }
            }
        }
    }

    private void trimSearchSuggestionLocked() {
        if (searchSuggestions == null) return;
        try {
            while (searchSuggestions.size() > 500)
                searchSuggestions.remove(searchSuggestions.size() - 1);
        } catch (IndexOutOfBoundsException e) {
            e.printStackTrace();
        }
    }

    public void trimSearchSuggestion() {
        synchronized (LOCK) {
            trimSearchSuggestionLocked();
        }
    }

    public List<String> getSearchSuggestion() {
        synchronized (LOCK) {
            if (searchSuggestions == null)
                return new ArrayList<>();
            return new ArrayList<>(searchSuggestions);
        }
    }

    public List<String> getSearchSuggestion(String query) {
        List<String> keywords = new ArrayList<>();
        if (query == null) return keywords;
        synchronized (LOCK) {
            if (searchSuggestions != null) {
                for (String keyword : searchSuggestions) {
                    if (keyword != null && keyword.startsWith(query))
                        keywords.add(keyword);
                }
            }
        }
        return keywords;
    }

}
