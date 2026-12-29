package ml.puredark.hviewer.beans;


/**
 * Created by PureDark on 2016/9/21.
 */

public class CollectionGroup {
    public int gid, index;
    public String title;

    public CollectionGroup(int gid, String title) {
        this.gid = gid;
        this.title = title;
    }

    public int getId() {
        return gid;
    }

    @Override
    public String toString(){
        return "gid="+gid+" title="+title;
    }
}
