package ml.puredark.hviewer.ui.activities;

import com.journeyapps.barcodescanner.CaptureActivity;

/**
 * Fallback QR scanner (ZXing) used only when the Google Code Scanner
 * module is unavailable / cannot be downloaded via Play services.
 * Camera permission is requested by CaptureActivity itself; requesting
 * it again here raced with the library's own request.
 */
public class MyCaptureActivity extends CaptureActivity {
}
