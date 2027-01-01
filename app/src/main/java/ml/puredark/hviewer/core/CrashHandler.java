package ml.puredark.hviewer.core;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;

/**
 * 在 Application 中统一捕获未处理异常，仅保存脱敏后的本地崩溃日志供用户自行查看/导出。
 */
public class CrashHandler implements Thread.UncaughtExceptionHandler {
    private static final int MAX_CRASH_LOG_FILES = 10;
    private static CrashHandler INSTANCE;
    private Thread.UncaughtExceptionHandler mDefaultHandler;
    private Context mContext;

    private CrashHandler() {
    }

    public static synchronized CrashHandler getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new CrashHandler();
        }
        return INSTANCE;
    }

    public void init(Context ctx) {
        mContext = ctx.getApplicationContext();
        mDefaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(this);
        // Clean up any legacy pending auto-email flags from older versions.
        SharedPreferencesUtil.saveData(mContext, "unupload_log", false);
    }

    private static void pruneOldCrashLogs(File dir, int maxKeep) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles((d, name) -> name != null && name.endsWith(".log"));
        if (files == null || files.length <= maxKeep) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
        for (int i = maxKeep; i < files.length; i++) {
            //noinspection ResultOfMethodCallIgnored
            files[i].delete();
        }
    }

    /** Synchronous crash log to Android/data/<pkg>/files/crash/ (user-exportable). */
    private void writeCrashLogSync(Thread thread, Throwable ex) {
        try {
            if (mContext == null || ex == null) return;
            File dir = mContext.getExternalFilesDir("crash");
            if (dir == null) dir = new File(mContext.getCacheDir(), "crash");
            if (!dir.exists()) dir.mkdirs();
            String time = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(new Date());
            File f = new File(dir, "crash-" + time + ".log");
            StringWriter sw = new StringWriter();
            try (PrintWriter pw = new PrintWriter(sw)) {
                pw.println("thread=" + thread.getName() + " time=" + time);
                ex.printStackTrace(pw);
                pw.flush();
            }
            try (FileOutputStream fos = new FileOutputStream(f)) {
                // sanitize before it hits disk: exception messages can carry
                // URLs with tokens; the file is later exported on demand
                fos.write(AppLog.sanitize(sw.toString()).getBytes(StandardCharsets.UTF_8));
                fos.flush();
            }
            pruneOldCrashLogs(dir, MAX_CRASH_LOG_FILES);
            SharedPreferencesUtil.saveDataSync(mContext, "last_crash_log_path", f.getAbsolutePath());
        } catch (Throwable ignored) {}
    }

    @Override
    public void uncaughtException(Thread thread, Throwable ex) {
        writeCrashLogSync(thread, ex);
        try {
            AppLog.append("crash", thread.getName() + " " + ex);
            AppLog.flushSync();
        } catch (Throwable ignored) {}
        // 后台线程异常 (WARP/下载/网络等) 只记录不杀进程:
        // 以前任何后台线程未捕获异常都会把整个 App 带走, 启动期表现为白屏后退出。
        if (thread != Looper.getMainLooper().getThread()) {
            try {
                android.util.Log.e("CrashHandler", "background thread " + thread.getName() + " died", ex);
            } catch (Throwable ignored) {
            }
            return;
        }
        if (!handleException(ex) && mDefaultHandler != null) {
            //如果用户没有处理则让系统默认的异常处理器来处理
            mDefaultHandler.uncaughtException(thread, ex);
        } else {  //如果自己处理了异常，则不会弹出错误对话框，则需要手动退出app
            if (!(ex instanceof OutOfMemoryError)) {
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException ignored) {
                }
                try {
                    AppLog.flushSync();
                } catch (Throwable ignored) {}
                if (!HViewerApplication.DEBUG) {
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(10);
                } else if (mDefaultHandler != null) {
                    mDefaultHandler.uncaughtException(thread, ex);
                }
            }
        }
    }

    private boolean handleException(final Throwable ex) {
        if (ex == null) {
            return false;
        }
        if (ex instanceof OutOfMemoryError) {
            // OOM一般是解码Bitmap造成的，不影响程序继续运行
            return true;
        }
        new Thread() {
            @Override
            public void run() {
                Looper.prepare();
                Looper looper = Looper.myLooper();
                try {
                    Toast.makeText(mContext, "程序出错，即将退出，崩溃日志已保存至本地", Toast.LENGTH_LONG).show();
                } catch (Throwable ignored) {
                }
                if (looper != null) {
                    new Handler(looper).postDelayed(looper::quitSafely, 2800);
                }
                Looper.loop();
            }
        }.start();
        AppLog.error("CrashHandler", "handleException", ex);
        Logger.d("CrashHandler", "catched");
        return true;
    }
}