package ml.puredark.hviewer.beans;


/**
 * Created by PureDark on 2016/9/21.
 */

public class SiteGroup {
    public int gid, index;
    public String title;

    public SiteGroup(int gid, String title) {
        this.gid = gid;
        this.title = title;
    }

    public int getId() {
        return gid;
    }
}
