package ml.puredark.hviewer.beans;

import java.lang.reflect.Field;
import ml.puredark.hviewer.helpers.AppLog;

/**
 * Created by PureDark on 2016/10/11.
 */

public class PictureRule extends SubRule {
    public Selector id, item, thumbnail, url, highRes;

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
            AppLog.error("PictureRule", "isEmpty", e);
        }
        return !notEmpty;
    }
}
