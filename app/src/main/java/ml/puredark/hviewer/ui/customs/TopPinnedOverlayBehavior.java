package ml.puredark.hviewer.ui.customs;

import android.content.Context;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import android.util.AttributeSet;
import android.view.View;

/**
 * Pins an overlay view strictly at (0, 0) inside a fitsSystemWindows=true CoordinatorLayout,
 * so the frosted-glass top bar covers the status bar and toolbar continuously without being
 * pushed down by the status bar inset.
 */
public class TopPinnedOverlayBehavior extends CoordinatorLayout.Behavior<View> {

    public TopPinnedOverlayBehavior() {
        super();
    }

    public TopPinnedOverlayBehavior(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean onLayoutChild(CoordinatorLayout parent, View child, int layoutDirection) {
        child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
        return true;
    }
}
