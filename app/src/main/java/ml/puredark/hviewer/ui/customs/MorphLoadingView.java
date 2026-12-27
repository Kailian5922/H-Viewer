package ml.puredark.hviewer.ui.customs;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.support.v4.content.ContextCompat;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;

import ml.puredark.hviewer.R;

/**
 * Material 3 loading indicator 形变动画的自绘实现 (老工程无 Material3 库):
 * 圆 -> 圆角方形 -> 菱形 -> 四瓣花 -> 圆, 循环形变并缓慢旋转, 青绿填充。
 *
 * 继承 ProgressBar 而非 View: 列表底部 footer 来自 pullloadmorerecyclerview 库,
 * 库内按 ProgressBar 取 R.id.loadMoreProgressBar 并控制其显隐, 继承可兼容强转与显隐逻辑。
 * 本类不调用 super.onDraw, 也不使用 indeterminate drawable。
 */
public class MorphLoadingView extends ProgressBar {

    /** 一个完整循环 (4 次形变) 的时长, 每次形变约 650ms, 接近 M3 节奏 */
    private static final long CYCLE_DURATION_MS = 2600L;
    /** 每个循环整体旋转角度 */
    private static final float ROTATION_PER_CYCLE = 180f;
    private static final int SHAPE_COUNT = 4;
    private static final int SAMPLE_COUNT = 120;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private ValueAnimator animator;
    /** 0..1 的循环进度 */
    private float progress = 0f;

    public MorphLoadingView(Context context) {
        super(context);
        init(context);
    }

    public MorphLoadingView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public MorphLoadingView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        // 构造期绝不能抛: 本 View 在列表 footer 里随主界面一起 inflate,
        // 任何异常都会变成启动白屏崩溃。全部降级处理。
        try {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(ContextCompat.getColor(context, R.color.colorPrimary));
            // 不用系统转圈: 关 indeterminate 即可, 不把 drawable 置 null
            // (部分 ROM 的 ProgressBar 对 null drawable 不友好)
            setIndeterminate(false);
        } catch (Throwable ignored) {
            paint.setColor(0xFF1ABC9C);
        }
    }

    /** 设置填充色 (默认 colorPrimary #1ABC9C) */
    public void setFillColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int desired = (int) (40 * getResources().getDisplayMetrics().density + 0.5f);
        int width = resolveSize(desired, widthMeasureSpec);
        int height = resolveSize(desired, heightMeasureSpec);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        startAnimationIfVisible();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimation();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) {
            startAnimationIfVisible();
        } else {
            stopAnimation();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) {
            startAnimationIfVisible();
        } else {
            stopAnimation();
        }
    }

    private void startAnimationIfVisible() {
        try {
            if (getVisibility() != VISIBLE || getWindowVisibility() != VISIBLE) {
                return;
            }
            if (animator != null && animator.isStarted()) {
                return;
            }
            if (animator == null) {
                animator = ValueAnimator.ofFloat(0f, 1f);
                animator.setDuration(CYCLE_DURATION_MS);
                animator.setInterpolator(new LinearInterpolator());
                animator.setRepeatCount(ValueAnimator.INFINITE);
                animator.setRepeatMode(ValueAnimator.RESTART);
                animator.addUpdateListener(animation -> {
                    progress = (float) animation.getAnimatedValue();
                    invalidate();
                });
            }
            animator.start();
        } catch (Throwable ignored) {
            // 动画起不来就静态显示, 不崩
        }
    }

    private void stopAnimation() {
        try {
            if (animator != null) {
                animator.cancel();
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
      try {
        int width = getWidth() - getPaddingLeft() - getPaddingRight();
        int height = getHeight() - getPaddingTop() - getPaddingBottom();
        if (width <= 0 || height <= 0) {
            return;
        }
        float centerX = getPaddingLeft() + width / 2f;
        float centerY = getPaddingTop() + height / 2f;
        float baseRadius = Math.min(width, height) / 2f * 0.96f;

        float segmentFloat = progress * SHAPE_COUNT;
        int segment = (int) segmentFloat % SHAPE_COUNT;
        float fraction = easeInOut(segmentFloat - (int) segmentFloat);

        canvas.save();
        canvas.rotate(progress * ROTATION_PER_CYCLE, centerX, centerY);
        path.reset();
        for (int i = 0; i <= SAMPLE_COUNT; i++) {
            double theta = 2 * Math.PI * i / SAMPLE_COUNT;
            float rFrom = shapeRadius(segment, theta);
            float rTo = shapeRadius((segment + 1) % SHAPE_COUNT, theta);
            float r = (rFrom + (rTo - rFrom) * fraction) * baseRadius;
            float x = centerX + (float) (r * Math.cos(theta));
            float y = centerY + (float) (r * Math.sin(theta));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        canvas.drawPath(path, paint);
        canvas.restore();
      } catch (Throwable ignored) {
        // 自绘失败不崩列表
      }
    }

    /**
     * 各形状在角度 theta 处的归一化半径 (最大约 1)。
     * 0 圆 / 1 圆角方形 (超椭圆 n=4) / 2 菱形 (超椭圆 n=6 旋转 45°) / 3 四瓣花 (余弦调制)
     */
    private float shapeRadius(int shape, double theta) {
        switch (shape) {
            case 1:
                return superellipseRadius(theta, 4.0) * 0.92f;
            case 2:
                return superellipseRadius(theta - Math.PI / 4, 6.0) * 0.95f;
            case 3:
                return 0.84f + 0.16f * (float) Math.cos(4 * theta);
            case 0:
            default:
                return 0.94f;
        }
    }

    /** 超椭圆极坐标半径: (|cos|^n + |sin|^n)^(-1/n), n 越大越方 */
    private float superellipseRadius(double theta, double n) {
        double c = Math.abs(Math.cos(theta));
        double s = Math.abs(Math.sin(theta));
        return (float) Math.pow(Math.pow(c, n) + Math.pow(s, n), -1.0 / n);
    }

    private float easeInOut(float t) {
        // cubic ease-in-out, 让形变起止柔和、中间利落
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }
}
