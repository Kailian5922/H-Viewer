package ml.puredark.hviewer.helpers;

import android.graphics.Bitmap;
import android.net.Uri;
import androidx.documentfile.provider.DocumentFile;
import android.text.TextUtils;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import ml.puredark.hviewer.HViewerApplication;
import ml.puredark.hviewer.utils.DocumentUtil;


/**
 * Created by PureDark on 2016/9/24.
 */

public class FileHelper {

    public static boolean isFileExist(String fileName, String rootPath, String... subDirs) {
        return DocumentUtil.isFileExist(HViewerApplication.mContext, fileName, rootPath, subDirs);
    }

    public static DocumentFile getDirDocument(String rootPath, String... subDirs) {
        return DocumentUtil.getDirDocument(HViewerApplication.mContext, rootPath, subDirs);
    }

    public static DocumentFile getDocumentFile(String filename, String rootPath, String... subDirs) {
        return DocumentUtil.getDocumentFile(HViewerApplication.mContext, filename, rootPath, subDirs);
    }

    public static DocumentFile createFileIfNotExist(String fileName, String path, String... subDirs) {
        if (path == null) return null;
        Logger.d("FileHelper", "fileName:" + fileName);
        Logger.d("FileHelper", "path:" + path);
        Logger.d("FileHelper", subDirs != null ? Uri.decode(TextUtils.join("/", subDirs)) : "");
        if (!path.startsWith("content://"))
            path = "file://" + Uri.decode(path);
        return DocumentUtil.createFileIfNotExist(HViewerApplication.mContext, fileName, path, subDirs);
    }

    public static DocumentFile createDirIfNotExist(String path, String... subDirs) {
        if (path == null) return null;
        if (!path.startsWith("content://"))
            path = "file://" + Uri.decode(path);
        return DocumentUtil.createDirIfNotExist(HViewerApplication.mContext, path, subDirs);
    }

    public static boolean deleteFile(String fileName, String rootPath, String... subDirs) {
        if (rootPath == null) return false;
        if (!rootPath.startsWith("content://"))
            rootPath = "file://" + Uri.decode(rootPath);
        return DocumentUtil.deleteFile(HViewerApplication.mContext, fileName, rootPath, subDirs);
    }

    public static boolean writeString(String string, DocumentFile file) {
        if (string == null || file == null) return false;
        return DocumentUtil.writeBytes(HViewerApplication.mContext, string.getBytes(StandardCharsets.UTF_8), file);
    }

    public static boolean writeString(String string, String fileName, String rootPath, String... subDirs) {
        if (string == null || rootPath == null) return false;
        if (!rootPath.startsWith("content://"))
            rootPath = "file://" + Uri.decode(rootPath);
        return DocumentUtil.writeBytes(HViewerApplication.mContext, string.getBytes(StandardCharsets.UTF_8), fileName, rootPath, subDirs);
    }

    public static String readString(String fileName, String rootPath, String... subDirs) {
        byte[] data = DocumentUtil.readBytes(HViewerApplication.mContext, fileName, rootPath, subDirs);
        if (data == null) return null;
        return new String(data, StandardCharsets.UTF_8);
    }

    public static String readString(DocumentFile file) {
        byte[] data = DocumentUtil.readBytes(HViewerApplication.mContext, file);
        if (data == null) return null;
        return new String(data, StandardCharsets.UTF_8);
    }

    public static boolean writeBytes(byte[] data, String fileName, String rootPath, String... subDirs) {
        if (data == null || rootPath == null) return false;
        if (!rootPath.startsWith("content://"))
            rootPath = "file://" + Uri.decode(rootPath);
        return DocumentUtil.writeBytes(HViewerApplication.mContext, data, fileName, rootPath, subDirs);
    }

    public static boolean writeBytes(byte[] data, DocumentFile file) {
        if (data == null || file == null)
            return false;
        return DocumentUtil.writeBytes(HViewerApplication.mContext, data, file);
    }

    public static boolean writeFromFile(File fromFile, DocumentFile file) {
        if (fromFile == null || file == null)
            return false;
        try (FileInputStream fis = new FileInputStream(fromFile)) {
            return DocumentUtil.writeFromInputStream(HViewerApplication.mContext, fis, file);
        } catch (IOException e) {
            AppLog.error("FileHelper", "writeFromFile", e);
            return false;
        }
    }

    public static boolean writeFromInputStream(InputStream inStream, DocumentFile file) {
        if (inStream == null || file == null)
            return false;
        return DocumentUtil.writeFromInputStream(HViewerApplication.mContext, inStream, file);
    }

    public static void saveBitmapToFile(Bitmap bitmap, DocumentFile file) throws IOException {
        if (bitmap == null || file == null) return;
        saveBitmapToFile(bitmap, file.getUri());
    }

    public static void saveBitmapToFile(Bitmap bitmap, Uri fileUri) throws IOException {
        if (bitmap == null || fileUri == null) return;
        try (OutputStream out = HViewerApplication.mContext.getContentResolver().openOutputStream(fileUri)) {
            if (out == null) throw new IOException("openOutputStream returned null");
            bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out);
            out.flush();
        }
    }

    public static OutputStream getFileOutputSteam(String fileName, String rootPath, String... subDirs) {
        if (rootPath == null) return null;
        if (!rootPath.startsWith("content://"))
            rootPath = "file://" + Uri.decode(rootPath);
        return DocumentUtil.getFileOutputSteam(HViewerApplication.mContext, fileName, rootPath, subDirs);
    }

    public static InputStream getFileInputSteam(String fileName, String rootPath, String... subDirs) {
        if (rootPath == null) return null;
        if (!rootPath.startsWith("content://"))
            rootPath = "file://" + Uri.decode(rootPath);
        return DocumentUtil.getFileInputSteam(HViewerApplication.mContext, fileName, rootPath, subDirs);
    }

    public static String filenameFilter(String str) {
        return DocumentUtil.filenameFilter(str);
    }

    public static byte[] getBytes(File file) {
        if (file == null) return null;
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192];
            int n;
            while ((n = fis.read(b)) != -1) {
                bos.write(b, 0, n);
            }
            return bos.toByteArray();
        } catch (FileNotFoundException e) {
            AppLog.error("FileHelper", "getBytes", e);
        } catch (IOException e) {
            AppLog.error("FileHelper", "getBytes", e);
        }
        return null;
    }

}
