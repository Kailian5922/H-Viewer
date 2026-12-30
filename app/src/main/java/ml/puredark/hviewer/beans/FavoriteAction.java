package ml.puredark.hviewer.beans;

/**
 * Optional remote favourite sync declared by a site rule.
 *
 * When present, favouriting / unfavouriting a collection in the app also
 * fires a background GET to the declared URL so the action can be mirrored
 * on the source site (directly, or through a relay the rule points at).
 * URLs support the same placeholders as galleryUrl, e.g. {idCode:}.
 * Sites that do not declare this behave exactly as before (local only).
 */
public class FavoriteAction {
    public String addUrl = "";
    public String removeUrl = "";
}
