package ml.puredark.hviewer.core;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.umeng.analytics.MobclickAgent;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.helpers.AppLog;
import ml.puredark.hviewer.helpers.Logger;
import ml.puredark.hviewer.utils.EmailUtil;
import ml.puredark.hviewer.utils.SharedPreferencesUtil;
import ml.puredark.hviewer.utils.SimpleFileUtil;

/**
 * @author Stay
 *         在Application中统一捕获异常，保存到文件中下次再打开时上传
 */
public class CrashHandler implements Thread.UncaughtExceptionHandler {
    private static final int MAX_CRASH_LOG_FILES = 10;
    /**
     * CrashHandler实例
     */
    private static CrashHandler INSTANCE;
    /**
     * 系统默认的UncaughtException处理类
     */
    private Thread.UncaughtExceptionHandler mDefaultHandler;
    /**
     * 程序的Context对象
     */
    private Context mContext;

    private final Map<String, String> infos = Collections.synchronizedMap(new HashMap<>());


    /**
     * 保证只有一个CrashHandler实例
     */
    private CrashHandler() {
    }


    /**
     * 获取CrashHandler实例 ,单例模式
     */
    public static synchronized CrashHandler getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new CrashHandler();
        }
        return INSTANCE;
    }

    /**
     * 初始化,注册Context对象,
     * 获取系统默认的UncaughtException处理器,
     * 设置该CrashHandler为程序的默认处理器
     *
     * @param ctx
     */
    public void init(Context ctx) {
        mContext = ctx.getApplicationContext();
        mDefaultHandler = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(this);
        boolean unuploadedLog = (boolean) SharedPreferencesUtil.getData(mContext, "unupload_log", false);
        final String filePath = (String) SharedPreferencesUtil.getData(mContext, "unupload_log_file_path", "");
        if (unuploadedLog) {
            final File file = new File(filePath);
            if (file.exists()) {
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        if (!HViewerApplication.DEBUG) {
                            String content = SimpleFileUtil.readString(filePath, "utf-8");
                            if (content != null) {
                                EmailUtil.sendEmail(EmailUtil.fromEmail, "v" + HViewerApplication.getVersionName() + " " + file.getName(), content);
                            }
                        } else
                            SharedPreferencesUtil.saveData(mContext, "unupload_log", false);
                    }
                }).start();
            } else {
                SharedPreferencesUtil.saveData(mContext, "unupload_log", false);
            }
        }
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

    /**
     * 当UncaughtException发生时会转入该函数来处理
     */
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
                // URLs with tokens; the file is later uploaded/exported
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
            ml.puredark.hviewer.helpers.AppLog.append("crash", thread.getName() + " " + ex);
            ml.puredark.hviewer.helpers.AppLog.flushSync();
        } catch (Throwable ignored) {}
        // 后台线程异常 (WARP/下载/网络等) 只记录不杀进程:
        // 以前任何后台线程未捕获异常都会把整个 App 带走, 启动期表现为白屏后退出。
        if (thread != Looper.getMainLooper().getThread()) {
            try {
                android.util.Log.e("CrashHandler", "background thread " + thread.getName() + " died", ex);
                if (mContext != null) MobclickAgent.reportError(mContext, ex);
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
                } catch (InterruptedException e) {
                }
                try {
                    ml.puredark.hviewer.helpers.AppLog.flushSync();
                } catch (Throwable ignored) {}
                if (!HViewerApplication.DEBUG) {
                    MobclickAgent.onKillProcess(mContext);
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(10);
                } else if (mDefaultHandler != null) {
                    mDefaultHandler.uncaughtException(thread, ex);
                }
            }
        }
    }

    /**
     * 自定义错误处理,收集错误信息
     * 发送错误报告等操作均在此完成.
     * 开发者可以根据自己的情况来自定义异常处理逻辑
     *
     * @return true代表处理该异常，不再向上抛异常，
     * false代表不处理该异常(可以将该log信息存储起来)然后交给上层(这里就到了系统的异常处理)去处理，
     * 简单来说就是true不会弹出那个错误提示框，false就会弹出
     */
    private boolean handleException(final Throwable ex) {
        if (ex == null) {
            return false;
        }
        if (ex instanceof OutOfMemoryError) {
            // OOM一般是解码Bitmap造成的，不影响程序继续运行
            return true;
        }
        //使用Toast来显示异常信息
        new Thread() {
            @Override
            public void run() {
                Looper.prepare();
                Looper looper = Looper.myLooper();
                try {
                    Toast.makeText(mContext, "程序出错，即将退出，报告已发送", Toast.LENGTH_LONG).show();
                    //添加信息发送或本地保存
                    getMobileInfo();//获取手机信息
                    getVersionInfo();//获取版本信息
                    getErrorInfo(ex);//获取错误信息
                    saveInfo2File();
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
        MobclickAgent.reportError(mContext, ex);
        return true;
    }

    /**
     * 获取异常信息
     *
     * @param e
     * @return 异常信息
     */
    private void getErrorInfo(Throwable e) {
        try (Writer writer = new StringWriter();
             PrintWriter pw = new PrintWriter(writer)) {
            e.printStackTrace(pw);
            pw.flush();
            infos.put("error information", writer.toString());
        } catch (IOException e1) {
            AppLog.error("CrashHandler", "getErrorInfo", e1);
        }
    }

    /**
     * 获取设备信息
     *
     * @return
     */
    private String getMobileInfo() {
        StringBuilder sb = new StringBuilder();
        //通过反射获取设备信息
        try {
            Field[] fields = Build.class.getDeclaredFields();
            for (Field field : fields) {
                field.setAccessible(true);
                Object val = field.get(null);
                infos.put(field.getName(), String.valueOf(val));
            }
        } catch (IllegalArgumentException e) {
            AppLog.error("CrashHandler", "getMobileInfo", e);
            Log.e("UncaughtHandler", "has IllegalArgument error at method 'getMobileInfo()'");
        } catch (IllegalAccessException e) {
            AppLog.error("CrashHandler", "getMobileInfo", e);
            Log.e("UncaughtHandler", "has IllegalAccess error at method 'getMobileInfo()'");
        }
        return sb.toString();
    }

    /**
     * 获取手机
     *
     * @return
     */
    private void getVersionInfo() {
        try {
            PackageManager pm = mContext.getPackageManager();
            PackageInfo pi = pm.getPackageInfo(mContext.getPackageName(), PackageManager.GET_ACTIVITIES);
            if (pi != null) {
                String versionName = pi.versionName == null ? "null" : pi.versionName;
                String versionCode = pi.versionCode + "";
                infos.put("versionName", versionName);
                infos.put("versionCode", versionCode);
            }
        } catch (Exception e) {
            AppLog.error("CrashHandler", "getVersionInfo", e);
            Log.e("UncaughtHandler", "has error at method 'getVersionInfo()'");
        }
    }

    private void saveInfo2File() {
        StringBuilder buffer = new StringBuilder();
        synchronized (infos) {
            for (Map.Entry<String, String> entry : infos.entrySet()) {
                buffer.append(entry.getKey()).append(" = ").append(entry.getValue()).append("\n");
            }
        }

        String time = new SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(new Date(System.currentTimeMillis()));
        if (mContext != null && mContext.getCacheDir() != null) {
            String path = mContext.getCacheDir().getAbsolutePath();
            String name = "crash-" + time + ".log";
            String filePath = path + File.separator + name;
            SimpleFileUtil.createIfNotExist(filePath);
            try {
                // sanitized: this file is emailed/uploaded on next launch
                SimpleFileUtil.writeString(filePath, AppLog.sanitize(buffer.toString()), "utf-8");
                SharedPreferencesUtil.saveDataSync(mContext, "unupload_log", true);
                SharedPreferencesUtil.saveDataSync(mContext, "unupload_log_file_path", filePath);
                Logger.d("CrashHandler", "get");
            } catch (Exception e) {
                Logger.e("UncaughtHandler", "an error occured while writing file...", e);
            }
        }

    }

}