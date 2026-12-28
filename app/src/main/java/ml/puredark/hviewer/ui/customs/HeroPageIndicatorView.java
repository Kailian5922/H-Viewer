package ml.puredark.hviewer.ui.customs;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.support.v4.content.ContextCompat;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;

import ml.puredark.hviewer.R;

/**
 * Two-dot page indicator for the settings hero card (WARP / VLESS).
 *
 * Self-drawn with a single fractional {@code position} (0 = WARP,
 * 1 = VLESS) instead of two child Views whose LayoutParams widths were
 * rewritten every frame. That old approach truncated widths to whole
 * pixels (visible jitter), hard-switched the colour at 50% (visible
 * pop), stretched an OVAL drawable into an ellipse instead of a capsule,
 * and relaid out the row on every drag frame.
 *
 * Here both dots morph continuously from the same position value:
 * width (7dp dot <-> 16dp pill, smoothstep-eased), colour (lerped
 * between the inactive and selected colours, never thresholded) and
 * alpha all follow the finger during a drag and the animator during a
 * settle/switch. The outer edges and the 7dp gap stay fixed, so the
 * row never shifts. Position may overshoot slightly past 0/1 under an
 * OvershootInterpolator; the geometry extrapolates (pill stretches a
 * touch past full length, then relaxes) while colour/alpha clamp.
 */
public class HeroPageIndicatorView extends View {

    private static final float DOT_DP = 7f;
    private static final float PILL_DP = 16f;
    private static final float GAP_DP = 7f;
    private static final float HEIGHT_DP = 7f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArgbEvaluator colorEvaluator = new ArgbEvaluator();
    private final float density;
    private final int inactiveColor;
    private final int selectedColor;

    private float position = 0f;
    private float targetPosition = 0f;
    private ValueAnimator animator;

    public HeroPageIndicatorView(Context context) {
        this(context, null);
    }

    public HeroPageIndicatorView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public HeroPageIndicatorView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = context.getResources().getDisplayMetrics().density;
        inactiveColor = ContextCompat.getColor(context, R.color.m3e_on_surface_variant);
        selectedColor = ContextCompat.getColor(context, R.color.oi_selected_text);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = Math.round((PILL_DP + GAP_DP + DOT_DP) * density);
        int height = Math.round(HEIGHT_DP * density);
        setMeasuredDimension(
                resolveSize(width, widthMeasureSpec),
                resolveSize(height, heightMeasureSpec));
    }

    public float getPosition() {
        return position;
    }

    public float getTargetPosition() {
        return targetPosition;
    }

    public boolean isAnimating() {
        return animator != null && animator.isRunning();
    }

    /** Jump straight to a position (drag follow, first layout). */
    public void setPosition(float position) {
        cancelAnimation();
        this.position = position;
        this.targetPosition = position;
        invalidate();
    }

    /** Animate from wherever the dots currently are to {@code target}. */
    public void animateTo(float target, long duration, Interpolator interpolator) {
        cancelAnimation();
        targetPosition = target;
        if (Math.abs(position - target) < 0.001f) {
            position = target;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(position, target);
        animator.setDuration(duration);
        animator.setInterpolator(interpolator != null
                ? interpolator : new DecelerateInterpolator(1.6f));
        animator.addUpdateListener(anim -> {
            position = (Float) anim.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    public void cancelAnimation() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float height = HEIGHT_DP * density;
        float top = (getHeight() - height) / 2f;
        // Centre the fixed 30dp geometry if the view was measured wider.
        float totalWidth = (PILL_DP + GAP_DP + DOT_DP) * density;
        float x = (getWidth() - totalWidth) / 2f;
        for (int i = 0; i < 2; i++) {
            float currentness = i == 0 ? 1f - position : position;
            float eased = smoothstep(currentness);
            float width = Math.max(4f * density,
                    (DOT_DP + (PILL_DP - DOT_DP) * eased) * density);
            float clamped = Math.max(0f, Math.min(1f, eased));
            paint.setColor((Integer) colorEvaluator.evaluate(
                    clamped, inactiveColor, selectedColor));
            paint.setAlpha(Math.round((0.35f + 0.65f * clamped) * 255f));
            drawCapsule(canvas, x, top, width, height);
            x += width + GAP_DP * density;
        }
    }

    /** Capsule via rect + end circles (drawRoundRect needs API 21). */
    private void drawCapsule(Canvas canvas, float left, float top,
                             float width, float height) {
        float radius = height / 2f;
        float centerY = top + radius;
        canvas.drawRect(left + radius, top, left + width - radius, top + height, paint);
        canvas.drawCircle(left + radius, centerY, radius, paint);
        canvas.drawCircle(left + width - radius, centerY, radius, paint);
    }

    private static float smoothstep(float t) {
        return t * t * (3f - 2f * t);
    }
}
