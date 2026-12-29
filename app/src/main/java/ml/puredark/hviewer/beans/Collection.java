package ml.puredark.hviewer.beans;

import java.lang.reflect.Field;
import java.util.List;

import ml.puredark.hviewer.libraries.advrecyclerview.common.data.AbstractExpandableDataProvider;

public class Collection extends AbstractExpandableDataProvider.ChildData {
    public int cid;
    public String idCode = "";
    public String title = "", uploader = "", cover = "", category = "", datetime = "";
    public String description;
    public float rating;
    public String referer;
    public List<Tag> tags;
    public List<Picture> pictures;
    public List<Video> videos;
    public List<Comment> comments;
    public boolean preloaded = false;

    public Collection(int cid) {
        this.cid = cid;
    }

    public Collection(int cid, String idCode, String title, String uploader, String cover, String category,
                      String datetime, String description, float rating, String referer, List<Tag> tags,
                      List<Picture> pictures, List<Video> videos, List<Comment> comments, boolean preloaded) {
        this.cid = cid;
        this.idCode = idCode;
        this.title = title;
        this.uploader = uploader;
        this.cover = cover;
        this.category = category;
        this.datetime = datetime;
        this.description = description;
        this.rating = rating;
        this.referer = referer;
        this.tags = tags;
        this.pictures = pictures;
        this.videos = videos;
        this.comments = comments;
        this.preloaded = preloaded;
    }


    @Override
    public int getId() {
        return cid;
    }

    public void fillEmpty(Collection collection) {
        Field[] fs = Collection.class.getDeclaredFields();
        try {
            for (Field f : fs) {
                f.setAccessible(true);
                Object v1 = f.get(this);
                Object v2 = f.get(collection);
                if (v1 == null || "".equals(v1))
                    f.set(this, v2);
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
    }

    public void replace(Collection collection) {
        Field[] fs = Collection.class.getDeclaredFields();
        try {
            for (Field f : fs) {
                f.setAccessible(true);
                Object v1 = f.get(this);
                Object v2 = f.get(collection);
                if (v2 != null && !"".equals(v2))
                    f.set(this, v2);
            }
        } catch (IllegalAccessException e) {
            e.printStackTrace();
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if ((obj instanceof Collection)) {
            Collection item = (Collection) obj;
            return Float.floatToIntBits(rating) == Float.floatToIntBits(item.rating)
                    && preloaded == item.preloaded
                    && equals(idCode, item.idCode)
                    && equals(title, item.title)
                    && equals(uploader, item.uploader)
                    && equals(category, item.category)
                    && equals(datetime, item.datetime)
                    && equals(description, item.description)
                    && equals(videos, item.videos)
                    && equals(comments, item.comments);
        }
        return false;
    }

    public boolean equals(Object obj1, Object obj2) {
        if (obj1 == obj2) {
            return true;
        }
        if (obj1 == null || obj2 == null) {
            return false;
        }
        return obj1.equals(obj2);
    }

    @Override
    public long getChildId() {
        return cid;
    }

    @Override
    public String getText() {
        return title;
    }
}
