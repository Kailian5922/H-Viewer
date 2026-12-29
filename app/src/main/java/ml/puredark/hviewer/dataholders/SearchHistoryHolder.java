package ml.puredark.hviewer.dataholders;

import android.content.Context;

import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.beans.Tag;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * Created by PureDark on 2016/8/12.
 */

public class SearchHistoryHolder extends AbstractTagHolder {
    private static final Object LOCK = new Object();
    private static final Type LIST_TYPE = new TypeToken<ArrayList<String>>() {}.getType();
    private static List<String> searchHistories;
    private final Context mContext;

    public SearchHistoryHolder(Context context) {
        this.mContext = context.getApplicationContext();
        String searchHistoryStr = (String) SharedPreferencesUtil.getData(this.mContext, "SearchHistory", "[]");
        synchronized (LOCK) {
            try {
                searchHistories = HViewerApplication.getGson().fromJson(searchHistoryStr, LIST_TYPE);
            } catch (Exception e) {
                searchHistories = null;
            }
            if (searchHistories == null) {
                searchHistories = new ArrayList<>();
            }
            removeDuplicateLocked();
        }
    }

    private void removeDuplicateLocked() {
        if (searchHistories == null) {
            searchHistories = new ArrayList<>();
            return;
        }
        LinkedHashSet<String> deduped = new LinkedHashSet<>();
        for (String item : searchHistories) {
            if (item != null) deduped.add(item);
        }
        searchHistories = new ArrayList<>(deduped);
    }

    public void removeDuplicate() {
        synchronized (LOCK) {
            removeDuplicateLocked();
        }
    }

    public void clear() {
        synchronized (LOCK) {
            searchHistories = new ArrayList<>();
            saveSearchHistoryLocked();
        }
    }

    private void saveSearchHistoryLocked() {
        removeDuplicateLocked();
        SharedPreferencesUtil.saveData(mContext, "SearchHistory", HViewerApplication.getGson().toJson(searchHistories));
    }

    public void saveSearchHistory() {
        synchronized (LOCK) {
            saveSearchHistoryLocked();
        }
    }

    private void deleteSearchHistoryLocked(String item) {
        if (item == null || searchHistories == null) return;
        for (int i = 0, size = searchHistories.size(); i < size; i++) {
            if (item.equals(searchHistories.get(i))) {
                searchHistories.remove(i);
                size--;
                i--;
            }
        }
    }

    public void addSearchHistory(String item) {
        if (item == null) return;
        synchronized (LOCK) {
            if (searchHistories == null) searchHistories = new ArrayList<>();
            deleteSearchHistoryLocked(item);
            searchHistories.add(0, item);
            trimSearchHistoryLocked();
            saveSearchHistoryLocked();
        }
    }

    public void deleteSearchHistory(String item) {
        if (item == null) return;
        synchronized (LOCK) {
            deleteSearchHistoryLocked(item);
            saveSearchHistoryLocked();
        }
    }

    private void trimSearchHistoryLocked() {
        if (searchHistories == null) return;
        while (searchHistories.size() > 50)
            searchHistories.remove(50);
    }

    public void trimSearchHistory() {
        synchronized (LOCK) {
            trimSearchHistoryLocked();
        }
    }

    public List<String> getSearchHistory() {
        synchronized (LOCK) {
            if (searchHistories == null)
                return new ArrayList<>();
            return new ArrayList<>(searchHistories);
        }
    }

    public List<Tag> getSearchHistoryAsTag() {
        synchronized (LOCK) {
            if (searchHistories == null)
                return new ArrayList<>();
            List<Tag> tags = new ArrayList<>(searchHistories.size());
            for (String keyword : searchHistories) {
                tags.add(new Tag(tags.size() + 1, keyword));
            }
            return tags;
        }
    }

    public List<String> getSearchHistory(String query) {
        List<String> keywords = new ArrayList<>();
        if (query == null) return keywords;
        synchronized (LOCK) {
            if (searchHistories != null) {
                for (String keyword : searchHistories) {
                    if (keyword != null && keyword.startsWith(query))
                        keywords.add(keyword);
                }
            }
        }
        return keywords;
    }

    public boolean searchHistoryExist(String item) {
        if (item == null) return false;
        synchronized (LOCK) {
            if (searchHistories == null) return false;
            for (String searchHistory : searchHistories) {
                if (item.equals(searchHistory))
                    return true;
            }
        }
        return false;
    }

    @Override
    public void addTag(int sid, Tag item) {
    }

    @Override
    public void clear(int sid) {
        clear();
    }

    @Override
    public void deleteTag(int sid, Tag item) {
        if (item != null) deleteSearchHistory(item.title);
    }

    @Override
    public List<Tag> getTags(int sid) {
        return getSearchHistoryAsTag();
    }

    @Override
    public boolean tagExist(int sid, Tag item) {
        return item != null && searchHistoryExist(item.title);
    }
}
