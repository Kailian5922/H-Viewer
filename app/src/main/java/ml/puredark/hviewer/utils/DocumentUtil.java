package ml.puredark.hviewer.utils;

import android.content.Context;
import android.net.Uri;
import androidx.documentfile.provider.DocumentFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.regex.Pattern;
import ml.puredark.hviewer.helpers.AppLog;

/**
 * Created by PureDark on 2016/9/24.
 */

public class DocumentUtil {

    private static Pattern FilePattern = Pattern.compile("[\\\\/:*?\"<>|]");

    public static boolean isFileExist(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || rootPath == null) return false;
        Uri rootUri;
        if (rootPath.startsWith("content"))
            rootUri = Uri.parse(rootPath);
        else
            rootUri = Uri.parse(Uri.decode(rootPath));
        return isFileExist(context, fileName, rootUri, subDirs);
    }

    public static boolean isFileExist(Context context, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || rootUri == null) return false;
        DocumentFile root;
        if ("content".equals(rootUri.getScheme()))
            root = DocumentFile.fromTreeUri(context, rootUri);
        else if (rootUri.getPath() != null)
            root = DocumentFile.fromFile(new File(rootUri.getPath()));
        else
            return false;
        return isFileExist(fileName, root, subDirs);
    }

    public static boolean isFileExist(String fileName, DocumentFile root, String... subDirs) {
        if (fileName == null || root == null) return false;
        DocumentFile parent = getDirDocument(root, subDirs);
        if (parent == null)
            return false;
        fileName = filenameFilter(Uri.decode(fileName));
        DocumentFile file = parent.findFile(fileName);
        return file != null && file.exists();
    }

    public static DocumentFile createDirIfNotExist(Context context, String rootPath, String... subDirs) {
        if (context == null || rootPath == null) return null;
        Uri rootUri;
        if (rootPath.startsWith("content"))
            rootUri = Uri.parse(rootPath);
        else
            rootUri = Uri.parse(Uri.decode(rootPath));
        return createDirIfNotExist(context, rootUri, subDirs);
    }

    public static DocumentFile createDirIfNotExist(Context context, Uri rootUri, String... subDirs) {
        if (context == null || rootUri == null) return null;
        DocumentFile root;
        if ("content".equals(rootUri.getScheme()))
            root = DocumentFile.fromTreeUri(context, rootUri);
        else if (rootUri.getPath() != null)
            root = DocumentFile.fromFile(new File(rootUri.getPath()));
        else
            return null;
        return createDirIfNotExist(root, subDirs);
    }

    public static DocumentFile createDirIfNotExist(DocumentFile root, String... subDirs) {
        if (root == null) return null;
        DocumentFile parent = root;
        try {
            if (subDirs != null) {
                for (String subDir1 : subDirs) {
                    if (subDir1 == null) continue;
                    String subDirName = filenameFilter(Uri.decode(subDir1));
                    DocumentFile subDir = parent.findFile(subDirName);
                    if (subDir == null) {
                        subDir = parent.createDirectory(subDirName);
                    }
                    if (subDir == null) return null;
                    parent = subDir;
                }
            }
        } catch (Exception e) {
            AppLog.error("DocumentUtil", "createDirIfNotExist", e);
            return null;
        }
        return parent;
    }

    public static DocumentFile createFileIfNotExist(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || rootPath == null) return null;
        Uri rootUri;
        if (rootPath.startsWith("content"))
            rootUri = Uri.parse(rootPath);
        else
            rootUri = Uri.parse(Uri.decode(rootPath));
        return createFileIfNotExist(context, "", fileName, rootUri, subDirs);
    }

    public static DocumentFile createFileIfNotExist(Context context, String fileName, Uri rootUri, String... subDirs) {
        return createFileIfNotExist(context, "", fileName, rootUri, subDirs);
    }

    public static DocumentFile createFileIfNotExist(Context context, String mimeType, String fileName, String rootPath, String... subDirs) {
        if (context == null || rootPath == null) return null;
        Uri rootUri;
        if (rootPath.startsWith("content"))
            rootUri = Uri.parse(rootPath);
        else
            rootUri = Uri.parse(Uri.decode(rootPath));
        return createFileIfNotExist(context, mimeType, fileName, rootUri, subDirs);
    }

    public static DocumentFile createFileIfNotExist(Context context, String mimeType, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || fileName == null || rootUri == null) return null;
        DocumentFile parent = createDirIfNotExist(context, rootUri, subDirs);
        if (parent == null)
            return null;
        fileName = filenameFilter(Uri.decode(fileName));
        DocumentFile file = parent.findFile(fileName);
        if (file == null) {
            file = parent.createFile(mimeType, fileName);
        }
        return file;
    }

    public static boolean deleteFile(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || rootPath == null) return false;
        Uri rootUri;
        if (rootPath.startsWith("content"))
            rootUri = Uri.parse(rootPath);
        else
            rootUri = Uri.parse(Uri.decode(rootPath));
        return deleteFile(context, fileName, rootUri, subDirs);
    }

    public static boolean deleteFile(Context context, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || rootUri == null) return false;
        DocumentFile root;
        if ("content".equals(rootUri.getScheme()))
            root = DocumentFile.fromTreeUri(context, rootUri);
        else if (rootUri.getPath() != null)
            root = DocumentFile.fromFile(new File(rootUri.getPath()));
        else
            return false;
        return deleteFile(fileName, root, subDirs);
    }

    public static boolean deleteFile(String fileName, DocumentFile root, String... subDirs) {
        if (fileName == null || root == null) return false;
        DocumentFile parent = getDirDocument(root, subDirs);
        if (parent == null)
            return false;
        fileName = filenameFilter(Uri.decode(fileName));
        DocumentFile file = parent.findFile(fileName);
        return file != null && file.exists() && file.delete();
    }

    public static boolean writeBytes(Context context, byte[] data, String fileName, String rootPath, String... subDirs) {
        DocumentFile file = createFileIfNotExist(context, fileName, rootPath, subDirs);
        if (file == null)
            return false;
        return writeBytes(context, data, file.getUri());
    }

    public static boolean writeBytes(Context context, byte[] data, String fileName, Uri rootUri, String... subDirs) {
        DocumentFile file = createFileIfNotExist(context, fileName, rootUri, subDirs);
        if (file == null)
            return false;
        return writeBytes(context, data, file.getUri());
    }

    public static boolean writeBytes(Context context, byte[] data, String fileName, DocumentFile root, String... subDirs) {
        if (root == null) return false;
        DocumentFile file = createFileIfNotExist(context, fileName, root.getUri(), subDirs);
        if (file == null)
            return false;
        return writeBytes(context, data, file.getUri());
    }

    public static boolean writeBytes(Context context, byte[] data, DocumentFile file) {
        if (file == null) return false;
        return writeBytes(context, data, file.getUri());
    }

    private static OutputStream openTruncatedOutputStream(Context context, Uri fileUri) throws Exception {
        try {
            OutputStream out = context.getContentResolver().openOutputStream(fileUri, "wt");
            if (out != null) return out;
        } catch (Exception ignored) {
        }
        return context.getContentResolver().openOutputStream(fileUri);
    }

    public static boolean writeBytes(Context context, byte[] data, Uri fileUri) {
        if (context == null || data == null || fileUri == null) return false;
        try (OutputStream out = openTruncatedOutputStream(context, fileUri)) {
            if (out == null) return false;
            out.write(data);
            out.flush();
            return true;
        } catch (Exception e) {
            AppLog.error("DocumentUtil", "writeBytes", e);
        }
        return false;
    }

    public static boolean writeFromInputStream(Context context, InputStream inStream, DocumentFile file) {
        if (file == null) return false;
        return writeFromInputStream(context, inStream, file.getUri());
    }

    public static boolean writeFromInputStream(Context context, InputStream inStream, Uri fileUri) {
        if (context == null || inStream == null || fileUri == null) return false;
        try (InputStream in = inStream;
             OutputStream out = openTruncatedOutputStream(context, fileUri)) {
            if (out == null) return false;
            int byteread;
            byte[] buffer = new byte[8192];
            while ((byteread = in.read(buffer)) > 0) {
                out.write(buffer, 0, byteread);
            }
            out.flush();
            return true;
        } catch (Exception e) {
            AppLog.error("DocumentUtil", "writeFromInputStream", e);
        }
        return false;
    }

    public static byte[] readBytes(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || fileName == null || rootPath == null) return null;
        DocumentFile parent = getDirDocument(context, rootPath, subDirs);
        if (parent == null)
            return null;
        DocumentFile file = parent.findFile(fileName);
        if (file == null) {
            file = parent.findFile(filenameFilter(Uri.decode(fileName)));
        }
        if (file == null)
            return null;
        return readBytes(context, file.getUri());
    }

    public static byte[] readBytes(Context context, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || fileName == null || rootUri == null) return null;
        DocumentFile parent = getDirDocument(context, rootUri, subDirs);
        if (parent == null)
            return null;
        fileName = filenameFilter(Uri.decode(fileName));
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return readBytes(context, file.getUri());
    }

    public static byte[] readBytes(Context context, String fileName, DocumentFile root, String... subDirs) {
        if (context == null || fileName == null || root == null) return null;
        DocumentFile parent = getDirDocument(root, subDirs);
        if (parent == null)
            return null;
        fileName = filenameFilter(Uri.decode(fileName));
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return readBytes(context, file.getUri());
    }

    public static byte[] readBytes(Context context, DocumentFile file) {
        if (context == null || file == null)
            return null;
        return readBytes(context, file.getUri());
    }

    public static byte[] readBytes(Context context, Uri fileUri) {
        if (context == null || fileUri == null) return null;
        try (InputStream fis = context.getContentResolver().openInputStream(fileUri)) {
            if (fis == null) return null;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) != -1) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        } catch (Exception e) {
            AppLog.error("DocumentUtil", "readBytes", e);
        }
        return null;
    }

    public static DocumentFile getDocumentFile(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || fileName == null || rootPath == null) return null;
        DocumentFile parent = getDirDocument(context, rootPath, subDirs);
        DocumentFile file = null;
        if (parent != null)
            file = parent.findFile(fileName);
        return file;
    }

    public static DocumentFile getDocumentFile(Context context, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || fileName == null || rootUri == null) return null;
        DocumentFile parent = getDirDocument(context, rootUri, subDirs);
        DocumentFile file = null;
        if (parent != null)
            file = parent.findFile(fileName);
        return file;
    }

    public static DocumentFile getDocumentFile(String fileName, DocumentFile root, String... subDirs) {
        if (fileName == null || root == null) return null;
        DocumentFile parent = getDirDocument(root, subDirs);
        DocumentFile file = null;
        if (parent != null)
            file = parent.findFile(fileName);
        return file;
    }

    public static DocumentFile getDirDocument(Context context, String rootPath, String... subDirs) {
        if (context == null || rootPath == null) return null;
        Uri rootUri;
        if (rootPath.startsWith("content"))
            rootUri = Uri.parse(rootPath);
        else
            rootUri = Uri.parse(Uri.decode(rootPath));
        return getDirDocument(context, rootUri, subDirs);
    }

    public static DocumentFile getDirDocument(Context context, Uri rootUri, String... subDirs) {
        if (context == null || rootUri == null) return null;
        DocumentFile root;
        if ("content".equals(rootUri.getScheme()))
            root = DocumentFile.fromTreeUri(context, rootUri);
        else if (rootUri.getPath() != null)
            root = DocumentFile.fromFile(new File(rootUri.getPath()));
        else
            return null;
        return getDirDocument(root, subDirs);
    }

    public static DocumentFile getDirDocument(DocumentFile root, String... subDirs) {
        if (root == null) return null;
        DocumentFile parent = root;
        if (subDirs != null) {
            for (String subDir1 : subDirs) {
                if (subDir1 == null) continue;
                String subDirName = Uri.decode(subDir1);
                DocumentFile subDir = parent.findFile(subDirName);
                if (subDir != null)
                    parent = subDir;
                else
                    return null;
            }
        }
        return parent;
    }

    public static OutputStream getFileOutputSteam(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || fileName == null || rootPath == null) return null;
        DocumentFile parent = getDirDocument(context, rootPath, subDirs);
        if (parent == null)
            return null;
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return getFileOutputSteam(context, file.getUri());
    }

    public static OutputStream getFileOutputSteam(Context context, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || fileName == null || rootUri == null) return null;
        DocumentFile parent = getDirDocument(context, rootUri, subDirs);
        if (parent == null)
            return null;
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return getFileOutputSteam(context, file.getUri());
    }

    public static OutputStream getFileOutputSteam(Context context, String fileName, DocumentFile root, String... subDirs) {
        if (context == null || fileName == null || root == null) return null;
        DocumentFile parent = getDirDocument(root, subDirs);
        DocumentFile file = null;
        if (parent != null)
            file = parent.findFile(fileName);
        if (file == null)
            return null;
        return getFileOutputSteam(context, file.getUri());
    }

    public static OutputStream getFileOutputSteam(Context context, DocumentFile file) {
        if (context == null || file == null) return null;
        return getFileOutputSteam(context, file.getUri());
    }

    public static OutputStream getFileOutputSteam(Context context, Uri fileUri) {
        if (context == null || fileUri == null) return null;
        try {
            return context.getContentResolver().openOutputStream(fileUri);
        } catch (Exception e) {
            AppLog.error("DocumentUtil", "getFileOutputSteam", e);
        }
        return null;
    }

    public static InputStream getFileInputSteam(Context context, String fileName, String rootPath, String... subDirs) {
        if (context == null || fileName == null || rootPath == null) return null;
        DocumentFile parent = getDirDocument(context, rootPath, subDirs);
        if (parent == null)
            return null;
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return getFileInputSteam(context, file.getUri());
    }

    public static InputStream getFileInputSteam(Context context, String fileName, Uri rootUri, String... subDirs) {
        if (context == null || fileName == null || rootUri == null) return null;
        DocumentFile parent = getDirDocument(context, rootUri, subDirs);
        if (parent == null)
            return null;
        fileName = filenameFilter(Uri.decode(fileName));
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return getFileInputSteam(context, file.getUri());
    }

    public static InputStream getFileInputSteam(Context context, String fileName, DocumentFile root, String... subDirs) {
        if (context == null || fileName == null || root == null) return null;
        DocumentFile parent = getDirDocument(root, subDirs);
        if (parent == null)
            return null;
        DocumentFile file = parent.findFile(fileName);
        if (file == null)
            return null;
        return getFileInputSteam(context, file.getUri());
    }

    public static InputStream getFileInputSteam(Context context, DocumentFile file) {
        if (context == null || file == null) return null;
        return getFileInputSteam(context, file.getUri());
    }

    public static InputStream getFileInputSteam(Context context, Uri fileUri) {
        if (context == null || fileUri == null) return null;
        try {
            return context.getContentResolver().openInputStream(fileUri);
        } catch (Exception e) {
            AppLog.error("DocumentUtil", "getFileInputSteam", e);
        }
        return null;
    }

    public static String filenameFilter(String str) {
        return str == null ? null : FilePattern.matcher(str).replaceAll("_");
    }

}
