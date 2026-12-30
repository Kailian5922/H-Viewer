package ml.puredark.hviewer.beans;

/**
 * Optional remote favourite sync declared by a site rule.
 *
 * When present, favouriting / unfavouriting a collection in the app also
 * fires a background GET to the declared URL so the action can be mirrored
 * on the source site (directly, or through a relay the rule points at).
 * URLs support the same placeholders as galleryUrl, e.g. {idCode:}.
 * Sites that do not declare this behave exactly as before (local only).
 *
 * listUrl is the reverse direction: when declared, opening the favourites
 * page pulls the account's cloud favourites from that URL (paged with the
 * usual {page:1} placeholder, parsed with the site indexRule) and merges
 * them into the local favourites.
 */
public class FavoriteAction {
    public String addUrl = "";
    public String removeUrl = "";
    public String listUrl = "";
}
