package ml.puredark.hviewer.beans;

import java.lang.reflect.Field;
import ml.puredark.hviewer.helpers.AppLog;

/**
 * Optional dynamic category extraction rule for Site.
 * Allows rules to fetch navigation categories from the site page instead of
 * hardcoding static category URLs.
 */
public class CategoryRule extends SubRule {
    public Selector item, title, url;

    public boolean isEmpty() {
        boolean notEmpty = false;
        Field[] fs = getClass().getDeclaredFields();
        try {
            for (Field f : fs) {
                f.setAccessible(true);
                Object value = f.get(this);
                notEmpty |= (value != null);
            }
        } catch (IllegalAccessException e) {
            AppLog.error("CategoryRule", "isEmpty", e);
        }
        return !notEmpty;
    }
}
