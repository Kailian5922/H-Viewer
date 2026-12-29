package ml.puredark.hviewer.utils;

import android.app.Service;
import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;


public class VibratorUtil {

    /**
     * 按一定模式震动
     *
     * @param context      上下文
     * @param milliseconds 震动时长，单位是毫秒
     */
    public static void Vibrate(Context context, long milliseconds) {
        if (context == null || milliseconds <= 0) return;
        Vibrator vib = (Vibrator) context.getSystemService(Service.VIBRATOR_SERVICE);
        if (vib == null || !vib.hasVibrator()) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE));
        } else {
            vib.vibrate(milliseconds);
        }
    }


    /**
     * 按一定模式震动
     *
     * @param context  上下文
     * @param pattern  自定义震动模式，数组含义：[静止时长，震动时长，静止时长，震动时长……] 单位是毫秒
     * @param isRepeat 是否重复震动
     */
    public static void Vibrate(Context context, long[] pattern, boolean isRepeat) {
        if (context == null || pattern == null || pattern.length == 0) return;
        Vibrator vib = (Vibrator) context.getSystemService(Service.VIBRATOR_SERVICE);
        if (vib == null || !vib.hasVibrator()) return;
        int repeat = isRepeat ? 1 : -1;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createWaveform(pattern, repeat));
        } else {
            vib.vibrate(pattern, repeat);
        }
    }

}
