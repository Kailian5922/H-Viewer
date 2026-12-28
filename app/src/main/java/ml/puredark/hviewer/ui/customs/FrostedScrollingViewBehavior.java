package ml.puredark.hviewer.ui.customs;

import android.content.Context;
import android.os.Build;
import com.google.android.material.appbar.AppBarLayout;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.view.ViewCompat;
import android.util.AttributeSet;
import android.view.View;
import android.view.WindowInsets;

import java.util.List;

import ml.puredark.hviewer.helpers.MDStatusBarCompat;

/**
 * Custom CoordinatorLayout behavior for MainActivity's scrolling content container.
 *
 * Positions the scrolling container so that:
 * - When AppBarLayout is expanded, top = appBar.bottom - collapsedHeight (combined with
 *   RecyclerView's top padding of collapsedHeight + 8dp, cards start cleanly right below the hero).
 * - As AppBarLayout collapses, the container moves 1:1 with the banner until top == 0,
 *   allowing gallery cards to scroll directly behind the translucent frosted-glass top bar.
 */
public class FrostedScrollingViewBehavior extends CoordinatorLayout.Behavior<View> {

    public FrostedScrollingViewBehavior() {
        super();
    }

    public FrostedScrollingViewBehavior(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean layoutDependsOn(CoordinatorLayout parent, View child, View dependency) {
        return dependency instanceof AppBarLayout;
    }

    @Override
    public boolean onMeasureChild(CoordinatorLayout parent, View child,
                                  int parentWidthMeasureSpec, int widthUsed,
                                  int parentHeightMeasureSpec, int heightUsed) {
        int availableHeight = View.MeasureSpec.getSize(parentHeightMeasureSpec);
        if (availableHeight == 0) {
            availableHeight = parent.getHeight();
        }
        // CoordinatorLayout(fitsSystemWindows=true) subtracts topInset + bottomInset from
        // parentHeightMeasureSpec for non-fitsSystemWindows children. Since this container lays
        // out starting at y=0 (behind the frosted status bar) when collapsed, add back topInset
        // so the bottom edge reaches the bottom of the viewport with no blank gap.
        int topInset = 0;
        if (ViewCompat.getFitsSystemWindows(parent) && !ViewCompat.getFitsSystemWindows(child)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                WindowInsets insets = parent.getRootWindowInsets();
                if (insets != null) {
                    topInset = insets.getSystemWindowInsetTop();
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                topInset = MDStatusBarCompat.getStatusBarHeight(parent.getContext());
            }
        }
        int targetHeight = availableHeight + topInset;
        int parentHeight = parent.getHeight();
        if (parentHeight > 0 && targetHeight > parentHeight) {
            targetHeight = parentHeight;
        }
        int heightSpec = View.MeasureSpec.makeMeasureSpec(targetHeight, View.MeasureSpec.EXACTLY);
        parent.onMeasureChild(child, parentWidthMeasureSpec, widthUsed, heightSpec, heightUsed);
        return true;
    }

    @Override
    public boolean onLayoutChild(CoordinatorLayout parent, View child, int layoutDirection) {
        child.layout(0, 0, child.getMeasuredWidth(), child.getMeasuredHeight());
        AppBarLayout appBar = findAppBar(parent.getDependencies(child));
        if (appBar != null) {
            offsetToMatchAppBar(child, appBar);
        }
        return true;
    }

    @Override
    public boolean onDependentViewChanged(CoordinatorLayout parent, View child, View dependency) {
        if (dependency instanceof AppBarLayout) {
            offsetToMatchAppBar(child, (AppBarLayout) dependency);
        }
        return false;
    }

    private void offsetToMatchAppBar(View child, AppBarLayout appBar) {
        int collapsedHeight = computeCollapsedHeight(appBar);
        int targetTop = Math.max(0, appBar.getBottom() - collapsedHeight);
        int dy = targetTop - child.getTop();
        if (dy != 0) {
            ViewCompat.offsetTopAndBottom(child, dy);
        }
    }

    public static int computeCollapsedHeight(AppBarLayout appBar) {
        if (appBar != null) {
            int measured = appBar.getMeasuredHeight();
            int range = appBar.getTotalScrollRange();
            if (measured > 0 && range >= 0 && measured > range) {
                return measured - range;
            }
            Context ctx = appBar.getContext();
            return MDStatusBarCompat.getStatusBarHeight(ctx)
                    + (int) (50 * ctx.getResources().getDisplayMetrics().density);
        }
        return 0;
    }

    private AppBarLayout findAppBar(List<View> dependencies) {
        for (int i = 0; i < dependencies.size(); i++) {
            View v = dependencies.get(i);
            if (v instanceof AppBarLayout) {
                return (AppBarLayout) v;
            }
        }
        return null;
    }
}
