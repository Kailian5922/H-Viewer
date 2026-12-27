package ml.puredark.hviewer.ui.customs;

import android.content.Context;
import android.graphics.Bitmap;

import eightbitlab.com.blurview.BlurAlgorithm;
import eightbitlab.com.blurview.RenderScriptBlur;
import ml.puredark.hviewer.helpers.FastBlur;

/**
 * Crash-safe BlurAlgorithm for BlurView 1.3.3.
 * Tries platform RenderScriptBlur first; if unavailable or throwing on newer Android versions
 * (e.g. Android 15-17 without RS support libs), seamlessly falls back to pure-Java FastBlur
 * (which operates on BlurView's 8x downscaled bitmap in < 1ms).
 */
public class SafeBlurAlgorithm implements BlurAlgorithm {

    private BlurAlgorithm delegate;
    private boolean useFallback = false;

    public SafeBlurAlgorithm(Context context) {
        try {
            delegate = new RenderScriptBlur(context.getApplicationContext());
        } catch (Throwable t) {
            delegate = null;
            useFallback = true;
        }
    }

    @Override
    public Bitmap blur(Bitmap bitmap, float blurRadius) {
        if (bitmap == null || bitmap.isRecycled()
                || bitmap.getWidth() < 2 || bitmap.getHeight() < 2) {
            return bitmap;
        }
        if (!useFallback && delegate != null) {
            try {
                return delegate.blur(bitmap, blurRadius);
            } catch (Throwable t) {
                useFallback = true;
                try {
                    delegate.destroy();
                } catch (Throwable ignored) {
                }
                delegate = null;
            }
        }
        try {
            int radius = Math.max(1, Math.min(25, Math.round(blurRadius)));
            Bitmap blurred = FastBlur.doBlur(bitmap, radius, true);
            return blurred != null ? blurred : bitmap;
        } catch (Throwable t) {
            return bitmap;
        }
    }

    @Override
    public void destroy() {
        if (delegate != null) {
            try {
                delegate.destroy();
            } catch (Throwable ignored) {
            }
            delegate = null;
        }
    }

    @Override
    public boolean canModifyBitmap() {
        return true;
    }

    @Override
    public Bitmap.Config getSupportedBitmapConfig() {
        return Bitmap.Config.ARGB_8888;
    }
}
